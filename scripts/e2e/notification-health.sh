#!/bin/bash
# PayU Notification Health E2E
set -e
# shellcheck source=env.sh
. "$(dirname "$0")/env.sh"
TMPFILE=/tmp/r.json; FAILED=0
POD=$(oc get pod -n "$PAYU_ENV" -l app.kubernetes.io/name=gateway-service -o jsonpath='{.items[0].metadata.name}')
NOTIFY="http://notification-service.$PAYU_ENV.svc.cluster.local:8080"
CS=$(tr -d '[:space:]' < $E2E_SECRET_FILE)
get_jwt() {
  curl -skS -X POST "https://$SSO_HOST/realms/payu/protocol/openid-connect/token" \
    -H "Content-Type: application/x-www-form-urlencoded" \
    --data-urlencode "client_id=payu-backend" --data-urlencode "client_secret=$CS" \
    --data-urlencode "grant_type=password" --data-urlencode "username=$1" \
    --data-urlencode "password=${E2E_CUSTOMER_PASSWORD}" 2>/dev/null | python3 -c "import json,sys; print(json.load(sys.stdin).get('access_token',''))" 2>/dev/null
}
JWT=$(payu_e2e_user_token customer1)
[ ${#JWT} -lt 20 ] && { echo "FATAL"; exit 1; }
AJWT=$(payu_e2e_user_token admin)
[ ${#AJWT} -lt 20 ] && { echo "FATAL: no admin JWT"; exit 1; }
ok(){ [ "$3" = "$2" ] && echo "  ✅ $1 HTTP=$3" || { echo "  ❌ $1 exp=$2 got=$3"; FAILED=1; }; true; }
t(){ local l="$1"; shift; sleep 0.3; local c=$(oc exec -n "$PAYU_ENV" "$POD" -- curl -skS -o /tmp/r.json -w "%{http_code}" "$@" 2>/dev/null); oc exec -n "$PAYU_ENV" "$POD" -- cat /tmp/r.json > "$TMPFILE" 2>/dev/null; printf "\n%s HTTP=%s\n" "$l" "$c" >&2; printf "%s" "$c"; }

echo "=== Notification ==="
T1=$(t "T1: Health" "$NOTIFY/q/health"); ok "T1" "200" "$T1"
# T2: listAll is admin-only (SEC-NOTIF-002) — customer1 gets 403 by design
T2=$(t "T2: API (admin)" "$NOTIFY/api/v1/notifications" -H "Authorization: Bearer $AJWT"); ok "T2" "200" "$T2"
T2b=$(t "T2b: API (customer1 → 403)" "$NOTIFY/api/v1/notifications" -H "Authorization: Bearer $JWT"); ok "T2b" "403" "$T2b"
T3=$(t "T3: No JWT" "$NOTIFY/api/v1/notifications"); ok "T3" "401" "$T3"

[ "$FAILED" -eq 0 ] && echo "ALL 4 PASSED" || { echo "FAILED"; exit 1; }
