#!/usr/bin/env bash
# Bootstrap the sandbox 3scale APIManager: CNPG system DB, runtime secrets
# (no Vault/ESO), Redis + CephFS overlay, then wait for APIManager Available.
# Production must replace runtime secrets with Vault-managed ones and use
# externally managed HA MySQL/PostgreSQL/Redis.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
NS="${THREESCALE_NAMESPACE:-payu-api-management}"
OVERLAY="$ROOT/infrastructure/platform/api-management/3scale-sandbox"
TMPDIR="$(mktemp -d)"
trap 'rm -rf "$TMPDIR"' EXIT

rand_hex() { openssl rand -hex "${1:-24}"; }

oc apply -f "$OVERLAY/cnpg-cluster.yaml"
oc wait --for=condition=Ready cluster.postgresql.cnpg.io/payu-3scale-system-db \
  -n "$NS" --timeout=300s
# 3scale's Rails db tasks connect to the maintenance "postgres" database.
oc exec -n "$NS" payu-3scale-system-db-1 -c postgres -- \
  psql -U postgres -d postgres -c 'GRANT CONNECT ON DATABASE postgres TO system;' >/dev/null

DB_HOST="${DB_HOST:-payu-3scale-system-db-rw.$NS.svc.cluster.local}"
DB_USER="$(oc get secret payu-3scale-system-db-app -n "$NS" -o jsonpath='{.data.username}' | base64 -d)"
DB_PASS="$(oc get secret payu-3scale-system-db-app -n "$NS" -o jsonpath='{.data.password}' | base64 -d)"
DB_NAME="$(oc get secret payu-3scale-system-db-app -n "$NS" -o jsonpath='{.data.dbname}' | base64 -d)"

secret_exists() { oc get secret "$1" -n "$NS" >/dev/null 2>&1; }

create_secret() {
  local name="$1"
  shift
  secret_exists "$name" && return 0
  local manifest="$TMPDIR/$name.yaml"
  {
    echo "apiVersion: v1"
    echo "kind: Secret"
    echo "metadata:"
    echo "  name: $name"
    echo "  namespace: $NS"
    echo "type: Opaque"
    echo "stringData:"
    for kv in "$@"; do
      local k="${kv%%=*}" v="${kv#*=}"
      printf '  %s: %s\n' "$k" "$(printf '%s' "$v" | python3 -c 'import json,sys; print(json.dumps(sys.stdin.read()))')"
    done
  } > "$manifest"
  chmod 600 "$manifest"
  oc apply -f "$manifest" >/dev/null
}

REDIS_PASS="$(rand_hex 24)"
REDIS_HOST="redis-3scale.$NS.svc.cluster.local"

create_secret redis-3scale-credentials "REDIS_PASSWORD=$REDIS_PASS"
create_secret apicast-payu-env "HTTP_CLIENT_TIMEOUT=10"
create_secret system-database "URL=postgresql://${DB_USER}:${DB_PASS}@${DB_HOST}:5432/${DB_NAME}?sslmode=require"
create_secret system-redis "URL=redis://:${REDIS_PASS}@${REDIS_HOST}:6379/0"
create_secret backend-redis "REDIS_STORAGE_URL=redis://:${REDIS_PASS}@${REDIS_HOST}:6379/0" "REDIS_QUEUES_URL=redis://:${REDIS_PASS}@${REDIS_HOST}:6379/1"
create_secret system-seed \
  "MASTER_DOMAIN=master" \
  "MASTER_USER=admin" \
  "MASTER_PASSWORD=$(rand_hex 16)" \
  "MASTER_ACCESS_TOKEN=$(rand_hex 20)" \
  "ADMIN_ACCESS_TOKEN=$(rand_hex 20)" \
  "TENANT_NAME=payu"
create_secret system-events-hook \
  "URL=http://system-provider.$NS.svc.cluster.local:3000/admin/api/webhooks" \
  "PASSWORD=$(rand_hex 16)"

oc apply -k "$OVERLAY"
oc rollout status deployment/redis-3scale -n "$NS" --timeout=180s
oc wait --for=condition=Available apimanager/payu-apimanager -n "$NS" --timeout=900s
oc get apimanager payu-apimanager -n "$NS"
