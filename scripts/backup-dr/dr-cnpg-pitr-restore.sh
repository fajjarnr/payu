#!/usr/bin/env bash
# Non-destructive CNPG PITR restore drill using the live barman-cloud ObjectStore.
# Restores into a throwaway namespace with no WAL archiving so the source
# archive is never mutated; deletes the namespace on exit unless --keep.
set -euo pipefail

usage() {
  cat <<'EOF'
Usage: dr-cnpg-pitr-restore.sh --env <dev|sit|uat|preprod|prod> --target-time <RFC3339> [--keep]

Examples:
  dr-cnpg-pitr-restore.sh --env dev --target-time 2026-12-27T00:06:00Z
  dr-cnpg-pitr-restore.sh --env preprod --target-time 2026-12-27T01:00:00Z --keep
EOF
}

ENV=""
TARGET_TIME=""
KEEP=0
while [ $# -gt 0 ]; do
  case "$1" in
    --env) ENV="${2:-}"; shift 2 ;;
    --target-time) TARGET_TIME="${2:-}"; shift 2 ;;
    --keep) KEEP=1; shift ;;
    -h|--help) usage; exit 0 ;;
    *) echo "Unknown argument: $1" >&2; usage >&2; exit 2 ;;
  esac
done
[ -n "$ENV" ] && [ -n "$TARGET_TIME" ] || { usage >&2; exit 2; }

case "$ENV" in
  dev|sit|uat|preprod) SRC_NS="payu-$ENV" ;;
  prod) SRC_NS="payu" ;;
  *) echo "Unsupported --env: $ENV" >&2; exit 2 ;;
esac
[[ "$TARGET_TIME" =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(Z|[+-][0-9]{2}:[0-9]{2})$ ]] \
  || { echo "Invalid --target-time (expected RFC3339): $TARGET_TIME" >&2; exit 2; }
command -v oc >/dev/null || { echo "oc is required" >&2; exit 1; }

oc get cluster.postgresql.cnpg.io payu-database -n "$SRC_NS" >/dev/null \
  || { echo "Source CNPG cluster payu-database not found in $SRC_NS" >&2; exit 1; }
oc get secret payu-backup-s3 -n "$SRC_NS" >/dev/null \
  || { echo "Secret payu-backup-s3 not found in $SRC_NS" >&2; exit 1; }
DEST=$(oc get objectstores.barmancloud.cnpg.io payu-database-backup -n "$SRC_NS" -o jsonpath='{.spec.configuration.destinationPath}')
ENDPOINT=$(oc get objectstores.barmancloud.cnpg.io payu-database-backup -n "$SRC_NS" -o jsonpath='{.spec.configuration.endpointURL}')
IMAGE=$(oc get cluster.postgresql.cnpg.io payu-database -n "$SRC_NS" -o jsonpath='{.spec.imageName}')
[ -n "$DEST" ] && [ -n "$ENDPOINT" ] || { echo "ObjectStore payu-database-backup incomplete in $SRC_NS" >&2; exit 1; }
[ -n "$IMAGE" ] || IMAGE="ghcr.io/cloudnative-pg/postgresql:16.10"

NS="payu-pitr-drill-${ENV}-$(date -u +%Y%m%d%H%M%S)"
CLUSTER="pitr-drill"
POD=""
cleanup() {
  local rc=$?
  if [ "$rc" -ne 0 ]; then
    if [ -n "$POD" ]; then
      echo "--- bootstrap-instance logs ---" >&2
      oc logs -n "$NS" "$POD" -c bootstrap-instance --tail=40 >&2 2>/dev/null || true
    fi
    echo "--- recent events in $NS ---" >&2
    oc get events -n "$NS" --sort-by=.lastTimestamp 2>/dev/null | tail -10 >&2 || true
  fi
  if [ "$KEEP" -eq 1 ]; then
    echo "Keeping drill namespace $NS (--keep)"
  else
    oc delete namespace "$NS" --wait=false >/dev/null 2>&1 || true
  fi
  exit "$rc"
}
trap cleanup EXIT

echo "[PITR] Creating isolated drill namespace $NS (source $SRC_NS, target $TARGET_TIME)"
oc get namespace "$SRC_NS" -o json \
  | jq --arg ns "$NS" '{apiVersion:"v1",kind:"Namespace",metadata:{name:$ns,labels:((.metadata.labels // {}) | del(."kubernetes.io/metadata.name") + {"payu.io/managed-by":"platform-team"})}}' \
  | oc apply -f - >/dev/null
cat <<EOF | oc apply -f - >/dev/null
apiVersion: networking.k8s.io/v1
kind: NetworkPolicy
metadata:
  name: allow-all
  namespace: $NS
spec:
  podSelector: {}
  policyTypes: [Ingress, Egress]
  ingress: [{}]
  egress: [{}]
EOF
oc get secret payu-backup-s3 -n "$SRC_NS" -o json \
  | jq --arg ns "$NS" '{apiVersion:.apiVersion,kind:.kind,metadata:{name:"payu-backup-s3",namespace:$ns},type:.type,data:.data}' \
  | oc apply -f - >/dev/null
cat <<EOF | oc apply -f - >/dev/null
apiVersion: barmancloud.cnpg.io/v1
kind: ObjectStore
metadata:
  name: payu-database-backup
  namespace: $NS
spec:
  configuration:
    destinationPath: $DEST
    endpointURL: $ENDPOINT
    s3Credentials:
      accessKeyId:
        name: payu-backup-s3
        key: aws_access_key_id
      secretAccessKey:
        name: payu-backup-s3
        key: aws_secret_access_key
    wal:
      compression: gzip
      maxParallel: 8
    data:
      compression: gzip
      jobs: 2
---
apiVersion: postgresql.cnpg.io/v1
kind: Cluster
metadata:
  name: $CLUSTER
  namespace: $NS
  labels:
    app.kubernetes.io/part-of: payu
    app.kubernetes.io/component: pitr-drill
spec:
  instances: 1
  imageName: $IMAGE
  imagePullPolicy: IfNotPresent
  storage:
    size: 5Gi
    storageClass: gp3-csi
  bootstrap:
    recovery:
      source: payu-database
      recoveryTarget:
        targetTime: "$TARGET_TIME"
  externalClusters:
    - name: payu-database
      plugin:
        name: barman-cloud.cloudnative-pg.io
        parameters:
          barmanObjectName: payu-database-backup
          serverName: payu-database
EOF

PHASE=""
for _ in $(seq 1 60); do
  PHASE=$(oc get cluster.postgresql.cnpg.io "$CLUSTER" -n "$NS" -o jsonpath='{.status.phase}' 2>/dev/null || true)
  case "$PHASE" in
    "Cluster in healthy state"*) break ;;
    "Cluster is unrecoverable"*|"Unable to create required cluster objects"*|"Cluster cannot proceed"*)
      echo "[PITR] Restore failed: $PHASE" >&2; exit 1 ;;
  esac
  sleep 3
done
[ "${PHASE#Cluster in healthy state}" != "$PHASE" ] || { echo "[PITR] Restore did not become healthy (last phase: $PHASE)" >&2; exit 1; }

POD=$(oc get pods -n "$NS" -l "cnpg.io/cluster=$CLUSTER" -o jsonpath='{.items[0].metadata.name}')
[ -n "$POD" ] || { echo "[PITR] Restore pod not found" >&2; exit 1; }
DBS=$(oc exec -n "$NS" "$POD" -c postgres -- psql -U postgres -d postgres -Atc "SELECT count(*) FROM pg_database WHERE datname NOT IN ('template0','template1');")
IN_RECOVERY=$(oc exec -n "$NS" "$POD" -c postgres -- psql -U postgres -d postgres -Atc "SELECT pg_is_in_recovery();")
HAS_WALLET=$(oc exec -n "$NS" "$POD" -c postgres -- psql -U postgres -d postgres -Atc "SELECT 1 FROM pg_database WHERE datname='payu_wallet';")
echo "[PITR] Restored databases=$DBS in_recovery=$IN_RECOVERY payu_wallet=${HAS_WALLET:-0}"
[ "$IN_RECOVERY" = "f" ] || { echo "[PITR] Restored cluster is still in recovery" >&2; exit 1; }
[ "$DBS" -gt 0 ] || { echo "[PITR] No databases restored" >&2; exit 1; }
if [ "$ENV" != "prod" ]; then
  [ "$HAS_WALLET" = "1" ] || { echo "[PITR] Expected payu_wallet database missing" >&2; exit 1; }
fi
echo "[PITR] PASS: restored to target $TARGET_TIME in isolated namespace $NS"
echo "PITR: PASS"
