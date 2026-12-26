# PayU E2E env shim — sourced by scripts/e2e/*.sh (PROMO-2026-08).
# Usage: PAYU_ENV=payu-uat bash scripts/e2e/wallet-balance.sh
# Host defaults follow live sandbox2214 routes (OCP 4.22.25).
PAYU_ENV="${PAYU_ENV:-payu-dev}"
E2E_CUSTOMER_PASSWORD="${E2E_CUSTOMER_PASSWORD:?set E2E_CUSTOMER_PASSWORD from approved secret}"
case "$PAYU_ENV" in
  payu-dev)    SSO_HOST="sso-dev.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com"; APP_HOST="payu-dev.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com" ;;
  payu-sit)    SSO_HOST="sso-sit.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com"; APP_HOST="app-sit.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com" ;;
  payu-uat)    SSO_HOST="sso-uat.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com"; APP_HOST="app-uat.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com" ;;
  payu-preprod) SSO_HOST="sso-preprod.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com"; APP_HOST="app-preprod.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com" ;;
  *) echo "ERROR: unknown PAYU_ENV=$PAYU_ENV (want payu-dev|payu-sit|payu-uat|payu-preprod)" >&2; exit 1 ;;
esac
if [ "$PAYU_ENV" = "payu-dev" ]; then
  E2E_SECRET_FILE="${E2E_SECRET_FILE:-/tmp/client-secret.txt}"
else
  E2E_SECRET_FILE="${E2E_SECRET_FILE:-/tmp/client-secret-${PAYU_ENV}.txt}"
fi

# Obtain a real browser-flow user token (authorization code + PKCE through the
# payu-web-app client) so role-protected endpoints are exercised with the same
# realm_access.roles a real browser session carries. payu-backend password
# grants intentionally omit realm roles (AUTH-REALM-ROLES-002).
payu_e2e_user_token() {
  local username="${1:-customer1}"
  local password="${2:-${E2E_CUSTOMER_PASSWORD}}"
  local web_secret redirect_uri tmpdir verifier challenge state auth_url
  local action location code token
  web_secret="$(oc get secret payu-keycloak-client-secrets -n "$PAYU_ENV" -o jsonpath='{.data.payu-web-client-secret}' 2>/dev/null | base64 -d 2>/dev/null || true)"
  if [ -z "$web_secret" ]; then
    echo "ERROR: payu-web-client-secret not found in namespace $PAYU_ENV" >&2
    return 1
  fi
  redirect_uri="${E2E_REDIRECT_URI:-https://${APP_HOST}/api/auth/callback}"
  tmpdir="$(mktemp -d)"
  verifier="$(openssl rand -base64 48 | tr '+/' '-_' | tr -d '=\n')"
  challenge="$(printf '%s' "$verifier" | openssl dgst -sha256 -binary | openssl base64 -A | tr '+/' '-_' | tr -d '=')"
  state="$(openssl rand -hex 8)"
  auth_url="https://${SSO_HOST}/realms/payu/protocol/openid-connect/auth?client_id=payu-web-app&response_type=code&scope=openid%20profile%20email&redirect_uri=$(python3 -c 'import urllib.parse,sys; print(urllib.parse.quote(sys.argv[1], safe=""))' "$redirect_uri")&state=${state}&code_challenge=${challenge}&code_challenge_method=S256"
  if ! curl -skS -c "$tmpdir/cookies" -b "$tmpdir/cookies" -o "$tmpdir/login.html" "$auth_url"; then
    echo "ERROR: Keycloak authorize request failed for $username" >&2
    rm -rf "$tmpdir"
    return 1
  fi
  action="$(python3 -c 'import re,html,sys; s=open(sys.argv[1]).read(); m=re.search(r"action=\"([^\"]+)\"",s); print(html.unescape(m.group(1)) if m else "")' "$tmpdir/login.html")"
  if [ -z "$action" ]; then
    echo "ERROR: Keycloak login form not found for $username" >&2
    rm -rf "$tmpdir"
    return 1
  fi
  curl -skS -c "$tmpdir/cookies" -b "$tmpdir/cookies" -D "$tmpdir/post.headers" -o "$tmpdir/post.body" \
    -X POST "$action" -H 'Content-Type: application/x-www-form-urlencoded' \
    --data-urlencode "username=$username" --data-urlencode "password=$password" --data-urlencode 'credentialId=' || true
  location="$(awk 'BEGIN{IGNORECASE=1} /^location:/{sub(/^[^:]*: */,""); sub(/\r$/,""); print; exit}' "$tmpdir/post.headers")"
  code="$(python3 -c 'import urllib.parse,sys; print(urllib.parse.parse_qs(urllib.parse.urlparse(sys.argv[1]).query).get("code",[""])[0])' "$location" 2>/dev/null || true)"
  if [ -z "$code" ]; then
    echo "ERROR: login failed for $username (no authorization code)" >&2
    rm -rf "$tmpdir"
    return 1
  fi
  curl -skS -o "$tmpdir/token.json" -X POST "https://${SSO_HOST}/realms/payu/protocol/openid-connect/token" \
    -H 'Content-Type: application/x-www-form-urlencoded' \
    --data-urlencode 'grant_type=authorization_code' \
    --data-urlencode 'client_id=payu-web-app' \
    --data-urlencode "client_secret=$web_secret" \
    --data-urlencode "code=$code" \
    --data-urlencode "redirect_uri=$redirect_uri" \
    --data-urlencode "code_verifier=$verifier" || true
  token="$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1])).get("access_token",""))' "$tmpdir/token.json" 2>/dev/null || true)"
  rm -rf "$tmpdir"
  if [ -z "$token" ]; then
    echo "ERROR: token exchange failed for $username" >&2
    return 1
  fi
  printf '%s\n' "$token"
}

# Service-client password-grant token (payu-backend). Carries the
# account:verify scope but intentionally no realm roles; use only for
# endpoints that require that scope rather than user RBAC.
payu_e2e_backend_token() {
  local username="${1:-customer1}"
  local password="${2:-${E2E_CUSTOMER_PASSWORD}}"
  local secret
  secret="$(tr -d '[:space:]' < "$E2E_SECRET_FILE" 2>/dev/null || true)"
  if [ -z "$secret" ]; then
    echo "ERROR: backend client secret file not found: $E2E_SECRET_FILE" >&2
    return 1
  fi
  curl -skS -X POST "https://${SSO_HOST}/realms/payu/protocol/openid-connect/token" \
    -H 'Content-Type: application/x-www-form-urlencoded' \
    --data-urlencode 'grant_type=password' \
    --data-urlencode 'client_id=payu-backend' \
    --data-urlencode "client_secret=$secret" \
    --data-urlencode "username=$username" \
    --data-urlencode "password=$password" 2>/dev/null \
    | python3 -c 'import json,sys; print(json.load(sys.stdin).get("access_token",""))' 2>/dev/null
}
