#!/bin/bash
# PayU Transaction E2E Test
# Read-only transaction queries + transfer attempt through
#   3scale APIcast -> gateway-service -> transaction-service
#
# Pre-reqs:
#   1. Same as cards-crud.sh (JWT, user_key, customer1)
#   2. wallet-service has wallet for accountId=750e8400-... with
#      balance from wallet-bootstrap.sql
#   3. For T5 (transfer POST): a second test account must exist
#      with a known account number as recipient.
#      - If recipient not set, T5 expects 422 (business rule)
#      - Set RECIPIENT_ACCT env var to run a real transfer

set -e
# shellcheck source=env.sh
. "$(dirname "$0")/env.sh"

USERKEY="${USERKEY:-9a3f2bf49ca8d9c1eb3a7d1e4a4c55ed}"
HOST="${HOST:-https://payu-product-payu-apicast-production.apps.payu.ocp.fajjjar.my.id}"
ACCT="${ACCT:-750e8400-e29b-41d4-a716-446655440001}"
RECIPIENT_ACCT="${RECIPIENT_ACCT:-}"
TMPFILE=/tmp/r.json
FAILED=0

GATEWAY_POD=$(oc get pod -n "$PAYU_ENV" -l app.kubernetes.io/name=gateway-service -o jsonpath='{.items[0].metadata.name}')
# Generate fresh JWT via Keycloak (ran from host, not pod)
refresh_jwt() {
    local client_secret
    client_secret=$(cat $E2E_SECRET_FILE 2>/dev/null || echo "")
    if [ -z "$client_secret" ]; then
        echo "ERROR: $E2E_SECRET_FILE not found — generate first with:" >&2
        echo "  ADMIN_TOKEN=\$(cat /tmp/admin-master-jwt.txt)" >&2
        echo "  curl -skS .../clients/PAYU_BACKEND_ID/client-secret -H 'Authorization: Bearer \$ADMIN_TOKEN' | ..." >&2
        exit 1
    fi
    local result
    result=$(curl -skS -X POST \
        "https://$SSO_HOST/realms/payu/protocol/openid-connect/token" \
        -H "Content-Type: application/x-www-form-urlencoded" \
        -d "client_id=payu-backend" \
        -d "client_secret=${client_secret}" \
        -d "grant_type=password" \
        -d "username=customer1" \
        -d "password=${E2E_CUSTOMER_PASSWORD}" 2>/dev/null)
    local token
    token=$(echo "$result" | python3 -c "import json,sys; print(json.load(sys.stdin).get('access_token',''))" 2>/dev/null)
    if [ -z "$token" ]; then
        echo "ERROR: JWT generation failed: $result" >&2
        exit 1
    fi
    echo "$token" > /tmp/cust1-jwt-$PAYU_ENV.txt
    echo "$token"
}

JWT=$(refresh_jwt)


assert_http() {
    local label="$1" expected="$2" actual="$3"
    if [ "$actual" = "$expected" ]; then
        printf "  ✅ %s HTTP=%s\n" "$label" "$actual"
    else
        printf "  ❌ %s expected HTTP=%s got HTTP=%s\n" "$label" "$expected" "$actual"
        FAILED=1
    fi
}

assert_json() {
    local label="$1" field="$2" expected="$3"
    local actual
    actual=$(python3 -c "
import json
d = json.load(open('$TMPFILE'))
parts = '$field'.split('.')
for p in parts:
    if isinstance(d, dict):
        d = d.get(p, {})
    elif isinstance(d, list) and p.isdigit():
        d = d[int(p)] if int(p) < len(d) else None
    else:
        d = d[0].get(p, {}) if isinstance(d, list) and len(d) > 0 else None
try:
    print(d)
except:
    print('__PARSE_ERROR__')
" 2>/dev/null)
    if [ "$actual" = "$expected" ]; then
        printf "  ✅ %s = %s\n" "$label" "$actual"
    else
        printf "  ❌ %s expected='%s' got='%s'\n" "$label" "$expected" "$actual"
        FAILED=1
    fi
}

assert_json_exists() {
    local label="$1" field="$2"
    local actual
    actual=$(python3 -c "
import json
d = json.load(open('$TMPFILE'))
parts = '$field'.split('.')
for p in parts:
    if isinstance(d, dict):
        d = d.get(p)
    elif isinstance(d, list) and p.isdigit():
        d = d[int(p)] if int(p) < len(d) else None
    elif isinstance(d, list):
        d = d[0].get(p, {})
try:
    print('OK' if d is not None and d != {} else 'MISSING')
except:
    print('MISSING')
" 2>/dev/null)
    if [ "$actual" = "OK" ]; then
        printf "  ✅ %s exists\n" "$label"
    else
        printf "  ❌ %s missing\n" "$label"
        FAILED=1
    fi
}

run_test() {
    local label="$1"; shift
    sleep 0.5
    local code
    if [ "$GATEWAY_MODE" = "apicast" ]; then
        code=$(curl -skS -o "$TMPFILE" -w "%{http_code}" "$@" 2>/dev/null)
    else
        code=$(oc exec -n "$PAYU_ENV" "$GATEWAY_POD" -- \
            curl -skS -o /tmp/r.json -w "%{http_code}" "$@" 2>/dev/null)
        oc exec -n "$PAYU_ENV" "$GATEWAY_POD" -- cat /tmp/r.json > "$TMPFILE" 2>/dev/null
    fi
    local body
    body=$(head -c 500 "$TMPFILE" 2>/dev/null)
    printf "\n=== %s ===\n" "$label" >&2
    printf "HTTP=%s\nBODY: %s\n" "$code" "$body" >&2
    echo "$code"
}

if [ "$GATEWAY_MODE" = "apicast" ]; then
    BASE="$HOST"
else
    BASE="http://localhost:8080"
fi

echo
echo "========== PHASE 1: Transaction History (Read-only) =========="

T1=$(run_test "T1: List transactions for account (GET /api/v1/transactions?accountId=...)" \
    "${BASE}/api/v1/transactions?accountId=${ACCT}&user_key=$USERKEY" \
    -H "Authorization: Bearer $JWT")
assert_http "T1 list" "200" "$T1"
assert_json "T1 success" "success" "True"

T2=$(run_test "T2: List with pagination (GET /api/v1/transactions?page=0&size=5)" \
    "${BASE}/api/v1/transactions?accountId=${ACCT}&page=0&size=5&user_key=$USERKEY" \
    -H "Authorization: Bearer $JWT")
assert_http "T2 paginated" "200" "$T2"

T3=$(run_test "T3: List with status filter (GET /api/v1/transactions?status=SUCCESS)" \
    "${BASE}/api/v1/transactions?accountId=${ACCT}&status=SUCCESS&user_key=$USERKEY" \
    -H "Authorization: Bearer $JWT")
assert_http "T3 status filter" "200" "$T3"

T4=$(run_test "T4: List with date range (GET /api/v1/transactions?startDate=...&endDate=...)" \
    "${BASE}/api/v1/transactions?accountId=${ACCT}&startDate=2026-01-01&endDate=2026-12-31&user_key=$USERKEY" \
    -H "Authorization: Bearer $JWT")
assert_http "T4 date range" "200" "$T4"

echo
echo "========== PHASE 2: Transfer Initiation =========="

if [ -n "$RECIPIENT_ACCT" ]; then
    T5=$(run_test "T5: Initiate transfer (POST /api/v1/transactions/transfer)" \
        -X POST "${BASE}/api/v1/transactions/transfer?user_key=$USERKEY" \
        -H "Authorization: Bearer $JWT" \
        -H "Content-Type: application/json" \
        -H "X-Idempotency-Key: $(uuidgen)" \
        -d "{
            \"senderAccountId\":\"$ACCT\",
            \"recipientAccountNumber\":\"$RECIPIENT_ACCT\",
            \"amount\":1000,
            \"currency\":\"IDR\",
            \"description\":\"E2E test transfer\",
            \"type\":\"INTERNAL_TRANSFER\"
        }")
    assert_http "T5 transfer" "201" "$T5"
    assert_json "T5 success" "success" "True"

    TX_ID=$(python3 -c "
import json
d = json.load(open('$TMPFILE'))
print((d.get('data') or {}).get('id', d.get('data', {}).get('transactionId', 'NO_ID')))
" 2>/dev/null)
    echo "TX_ID=$TX_ID"
    echo "$TX_ID" > /tmp/tx_id.txt

    if [ -n "$TX_ID" ] && [ "$TX_ID" != "NO_ID" ]; then
        sleep 1
        T6=$(run_test "T6: Get transaction by ID (GET /api/v1/transactions/{id})" \
            "${BASE}/api/v1/transactions/${TX_ID}?user_key=$USERKEY" \
            -H "Authorization: Bearer $JWT")
        assert_http "T6 get tx" "200" "$T6"
    fi
else
    echo
    echo "=== SKIPPED transfer POST: set RECIPIENT_ACCT env var to run ==="
    echo "    RECIPIENT_ACCT should be a valid 10-20 digit account number from a second test user"
fi

echo
echo "========== PHASE 3: Error Flows =========="

T7=$(run_test "T7: Get nonexistent transaction (GET /api/v1/transactions/{uuid})" \
    "${BASE}/api/v1/transactions/00000000-0000-0000-0000-000000000000?user_key=$USERKEY" \
    -H "Authorization: Bearer $JWT")
assert_http "T7 not found" "404" "$T7"

T8=$(run_test "T8: List transactions without JWT (401)" \
    "${BASE}/api/v1/transactions?accountId=${ACCT}&user_key=$USERKEY")
assert_http "T8 no JWT" "401" "$T8"

T9=$(run_test "T9: Invalid JWT (401)" \
    "${BASE}/api/v1/transactions?accountId=${ACCT}&user_key=$USERKEY" \
    -H "Authorization: Bearer dead.token.here")
assert_http "T9 invalid JWT" "401" "$T9"

T10=$(run_test "T10: Transfer with missing required fields (400)" \
    -X POST "${BASE}/api/v1/transactions/transfer?user_key=$USERKEY" \
    -H "Authorization: Bearer $JWT" \
    -H "Content-Type: application/json" \
    -d '{"amount":1000}')
assert_http "T10 validation" "400" "$T10"

T11=$(run_test "T11: Transfer without idempotency key (400)" \
    -X POST "${BASE}/api/v1/transactions/transfer?user_key=$USERKEY" \
    -H "Authorization: Bearer $JWT" \
    -H "Content-Type: application/json" \
    -d "{
        \"senderAccountId\":\"$ACCT\",
        \"recipientAccountNumber\":\"0000000000\",
        \"amount\":1000,
        \"currency\":\"IDR\",
        \"description\":\"no idempotency\",
        \"type\":\"INTERNAL_TRANSFER\"
    }")
assert_http "T11 no idempotency" "400" "$T11"

echo
if [ "$FAILED" -eq 0 ]; then
    echo "=== ALL TESTS PASSED ==="
else
    echo "=== SOME TESTS FAILED ==="
    exit 1
fi
