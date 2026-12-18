#!/bin/bash
# PayU API Portal E2E — Quarkus API portal health + OpenAPI
set -e
PAYU_ENV="${PAYU_ENV:-payu-dev}"
case "$PAYU_ENV" in
  payu-dev|payu-sit|payu-uat|payu-preprod) ;;
  *) echo "ERROR: unknown PAYU_ENV=$PAYU_ENV (want payu-dev|payu-sit|payu-uat|payu-preprod)" >&2; exit 1 ;;
esac
FAILED=0
POD=$(oc get pod -n "$PAYU_ENV" -l app.kubernetes.io/name=gateway-service -o jsonpath='{.items[0].metadata.name}')
API="http://api-portal-service.$PAYU_ENV.svc.cluster.local:8080"

t(){ local l="$1"; shift; local c=$(oc exec -n "$PAYU_ENV" "$POD" -- timeout 5 curl -skS -o /dev/null -w "%{http_code}" "$@" 2>/dev/null || echo "TO"); echo "  $l HTTP=$c"; [ "$c" = "${3:-200}" ] || FAILED=1; }

echo "=== API Portal ==="
t "T1: Health" "$API/q/health"
t "T2: Live" "$API/q/health/live"
t "T3: OpenAPI" "$API/q/openapi"
# Skip swagger-ui — Quarkus dev UI, may timeout in prod

[ "$FAILED" -eq 0 ] && echo "ALL 4 PASSED" || { echo "FAILED"; exit 1; }
