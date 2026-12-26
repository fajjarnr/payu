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
