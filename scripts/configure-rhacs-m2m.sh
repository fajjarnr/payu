#!/usr/bin/env bash
# Ensure Tekton's rhacs-ci ServiceAccount can exchange a projected Kubernetes
# token for a RHACS short-lived access token.
#
# Central already has an imperative KUBE_SERVICE_ACCOUNT M2M config for
# stackrox/config-controller (issuer https://kubernetes.default.svc, audience
# central.stackrox.io). The DB enforces one config per issuer, so the rhacs-ci
# mapping must be added to that config instead of using a declarative config
# secret (a second secret causes uni_auth_machine_to_machine_configs_issuer
# conflict and UNHEALTHY declarative-config health).
set -euo pipefail

NS="${RHACS_NAMESPACE:-stackrox}"
CENTRAL="${RHACS_CENTRAL:-payu-central}"
SA_NS="${RHACS_CI_NAMESPACE:-payu-cicd}"
SA_NAME="${RHACS_CI_SA:-rhacs-ci}"
ISSUER="https://kubernetes.default.svc"
AUDIENCE="central.stackrox.io"
ROLE="Continuous Integration"
SUB="system:serviceaccount:${SA_NS}:${SA_NAME}"
LOCAL_PORT="${RHACS_CENTRAL_PORT:-18443}"

TMPDIR="$(mktemp -d)"
PF_PID=""
cleanup() {
  [ -n "$PF_PID" ] && kill "$PF_PID" 2>/dev/null || true
  rm -rf "$TMPDIR"
}
trap cleanup EXIT

oc get secret payu-central-ca-secret -n "$NS" -o jsonpath='{.data.tls\.crt}' | base64 -d > "$TMPDIR/ca.crt"
[ -s "$TMPDIR/ca.crt" ] || { echo "Central CA secret not issued in $NS" >&2; exit 1; }

oc port-forward -n "$NS" svc/central "${LOCAL_PORT}:443" >/dev/null 2>&1 &
PF_PID=$!
for _ in $(seq 1 15); do
  curl -fsS --connect-timeout 1 --cacert "$TMPDIR/ca.crt" \
    --resolve "central.stackrox.svc:${LOCAL_PORT}:127.0.0.1" \
    -o /dev/null "https://central.stackrox.svc:${LOCAL_PORT}/v1/ping" 2>/dev/null && break
  sleep 1
done

ADMIN_PASSWORD="$(oc get secret central-htpasswd -n "$NS" -o jsonpath='{.data.password}' | base64 -d)"
CURL=(curl -fsS --cacert "$TMPDIR/ca.crt"
  --resolve "central.stackrox.svc:${LOCAL_PORT}:127.0.0.1"
  -u "admin:${ADMIN_PASSWORD}" -H 'Content-Type: application/json')
BASE="https://central.stackrox.svc:${LOCAL_PORT}/v1/auth/m2m"

"${CURL[@]}" "$BASE" > "$TMPDIR/current.json"
SUB="$SUB" ROLE="$ROLE" ISSUER="$ISSUER" AUDIENCE="$AUDIENCE" \
  python3 - "$TMPDIR/current.json" "$TMPDIR/request.json" <<'PY'
import json, os, sys

current = json.load(open(sys.argv[1]))
sub, role, issuer, audience = (os.environ[k] for k in ("SUB", "ROLE", "ISSUER", "AUDIENCE"))
configs = current.get("configs") or []
cfg = next((c for c in configs if c.get("issuer") == issuer), None)
mapping = {"key": "sub", "valueExpression": sub, "role": role}
if cfg is None:
    cfg = {
        "type": "KUBE_SERVICE_ACCOUNT",
        "issuer": issuer,
        "audience": audience,
        "tokenExpirationDuration": "1h",
        "mappings": [mapping],
    }
    method = "POST"
    target = "/v1/auth/m2m"
else:
    if any(m.get("key") == "sub" and sub in (m.get("valueExpression"), m.get("value")) for m in cfg.get("mappings", [])):
        print("NOOP")
        sys.exit(0)
    cfg = dict(cfg)
    cfg["mappings"] = list(cfg.get("mappings", [])) + [mapping]
    method = "PUT"
    target = f"/v1/auth/m2m/{cfg['id']}"
body = {"config": {k: cfg[k] for k in ("type", "tokenExpirationDuration", "mappings", "issuer", "audience") if k in cfg}}
json.dump({"method": method, "target": target, "body": body}, open(sys.argv[2], "w"))
PY

if [ -f "$TMPDIR/request.json" ]; then
  METHOD="$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["method"])' "$TMPDIR/request.json")"
  TARGET="$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["target"])' "$TMPDIR/request.json")"
  python3 -c 'import json,sys; json.dump(json.load(open(sys.argv[1]))["body"], open(sys.argv[2],"w"))' "$TMPDIR/request.json" "$TMPDIR/body.json"
  "${CURL[@]}" -X "$METHOD" --data @"$TMPDIR/body.json" "${BASE%/*}${TARGET#/v1/auth}" >/dev/null
  echo "rhacs-ci mapping added to Central M2M config ($ISSUER)"
else
  echo "rhacs-ci mapping already present in Central M2M config ($ISSUER)"
fi

"${CURL[@]}" "$BASE" | SUB="$SUB" python3 -c '
import json, os, sys
sub = os.environ["SUB"]
configs = json.load(sys.stdin).get("configs", [])
if not any(any(m.get("key") == "sub" and sub in (m.get("valueExpression"), m.get("value")) for m in c.get("mappings", [])) for c in configs):
    sys.exit("rhacs-ci mapping verification failed")
'
