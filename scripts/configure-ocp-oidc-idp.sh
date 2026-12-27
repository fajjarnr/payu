#!/usr/bin/env bash
# Configure the OpenShift OAuth cluster to authenticate only via Keycloak OIDC.
# Idempotent: creates/updates the Keycloak client, syncs the client secret and
# router CA into openshift-config, and patches the OAuth cluster.
set -euo pipefail

OCP_OAUTH_HOST="${OCP_OAUTH_HOST:?set OCP_OAUTH_HOST, e.g. oauth-openshift.apps.<cluster-domain>}"
KEYCLOAK_URL="${KEYCLOAK_URL:-https://sso-dev.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com}"
KEYCLOAK_REALM="${KEYCLOAK_REALM:-payu}"
KEYCLOAK_ADMIN_NS="${KEYCLOAK_ADMIN_NS:-payu-sso}"
KEYCLOAK_ADMIN_SECRET="${KEYCLOAK_ADMIN_SECRET:-payu-keycloak-admin}"
CLIENT_ID="${OIDC_CLIENT_ID:-openshift}"
SECRET_NAME="${OIDC_SECRET_NAME:-keycloak-client-secret}"
CA_CONFIGMAP="${OIDC_CA_CONFIGMAP:-keycloak-ca}"
IDP_NAME="${OIDC_IDP_NAME:-keycloak}"
TIMEOUT="${OIDC_INACTIVITY_TIMEOUT:-10m0s}"

TMPDIR="$(mktemp -d)"
trap 'rm -rf "$TMPDIR"' EXIT
chmod 700 "$TMPDIR"

command -v oc >/dev/null || { echo "oc required" >&2; exit 1; }
command -v jq >/dev/null || { echo "jq required" >&2; exit 1; }
command -v curl >/dev/null || { echo "curl required" >&2; exit 1; }

KC_USER="$(oc get secret "$KEYCLOAK_ADMIN_SECRET" -n "$KEYCLOAK_ADMIN_NS" -o jsonpath='{.data.username}' | base64 -d)"
KC_PASS="$(oc get secret "$KEYCLOAK_ADMIN_SECRET" -n "$KEYCLOAK_ADMIN_NS" -o jsonpath='{.data.password}' | base64 -d)"

kc_token() {
  curl -ksS --max-time 20 \
    -d "client_id=admin-cli" \
    --data-urlencode "username=$KC_USER" \
    --data-urlencode "password=$KC_PASS" \
    -d "grant_type=password" \
    "$KEYCLOAK_URL/realms/master/protocol/openid-connect/token" |
    jq -r '.access_token // empty'
}

TOKEN="$(kc_token)"
[ -n "$TOKEN" ] || { echo "Keycloak admin token failed" >&2; exit 1; }
AUTH=(-H "Authorization: Bearer $TOKEN")

CLIENT_JSON="$(curl -ksS --max-time 20 "${AUTH[@]}" \
  "$KEYCLOAK_URL/admin/realms/$KEYCLOAK_REALM/clients?clientId=$CLIENT_ID")"
CLIENT_UUID="$(jq -r '.[0].id // empty' <<<"$CLIENT_JSON")"

if [ -z "$CLIENT_UUID" ]; then
  CLIENT_SECRET="$(openssl rand -hex 32)"
  jq -n --arg client "$CLIENT_ID" --arg secret "$CLIENT_SECRET" \
    --arg redirect "https://$OCP_OAUTH_HOST/oauth2callback/$IDP_NAME" \
    '{
      clientId: $client, name: "OpenShift OAuth", enabled: true,
      protocol: "openid-connect", publicClient: false,
      standardFlowEnabled: true, directAccessGrantsEnabled: false,
      fullScopeAllowed: true, redirectUris: [$redirect], webOrigins: ["+"],
      attributes: {}
    }' >"$TMPDIR/client.json"
  curl -ksS --max-time 20 "${AUTH[@]}" -H 'Content-Type: application/json' \
    -d @"$TMPDIR/client.json" \
    "$KEYCLOAK_URL/admin/realms/$KEYCLOAK_REALM/clients" >/dev/null
  CLIENT_JSON="$(curl -ksS --max-time 20 "${AUTH[@]}" \
    "$KEYCLOAK_URL/admin/realms/$KEYCLOAK_REALM/clients?clientId=$CLIENT_ID")"
  CLIENT_UUID="$(jq -r '.[0].id' <<<"$CLIENT_JSON")"
else
  REDIRECT="https://$OCP_OAUTH_HOST/oauth2callback/$IDP_NAME"
  jq --arg redirect "$REDIRECT" '
    .[0]
    | .redirectUris = ((.redirectUris // []) + [$redirect] | unique)
    | .standardFlowEnabled = true
    | .publicClient = false
    | .attributes = ((.attributes // {}) + {"pkce.code.challenge.method": ""})
  ' <<<"$CLIENT_JSON" >"$TMPDIR/client.json"
  curl -ksS --max-time 20 "${AUTH[@]}" -H 'Content-Type: application/json' \
    -X PUT -d @"$TMPDIR/client.json" \
    "$KEYCLOAK_URL/admin/realms/$KEYCLOAK_REALM/clients/$CLIENT_UUID" >/dev/null
fi

# Ensure profile/email/roles scopes are in the access token so OpenShift can
# map preferred_username -> OpenShift user.
SCOPES="$(curl -ksS --max-time 20 "${AUTH[@]}" \
  "$KEYCLOAK_URL/admin/realms/$KEYCLOAK_REALM/client-scopes")"
for scope_name in profile email roles; do
  scope_id="$(jq -r --arg n "$scope_name" '.[] | select(.name == $n) | .id' <<<"$SCOPES")"
  [ -n "$scope_id" ] || continue
  code="$(curl -ksS --max-time 20 -o /dev/null -w '%{http_code}' "${AUTH[@]}" -X PUT \
    "$KEYCLOAK_URL/admin/realms/$KEYCLOAK_REALM/clients/$CLIENT_UUID/default-client-scopes/$scope_id")"
  case "$code" in 204|409) ;; *) echo "add scope $scope_name failed: HTTP $code" >&2; exit 1;; esac
done

# Ensure OIDC groups claim maps Keycloak group membership to OpenShift groups
# (e.g. Keycloak group `cluster-admin` -> OpenShift Group `cluster-admin`).
MAPPER_ID="$(curl -ksS --max-time 20 "${AUTH[@]}" \
  "$KEYCLOAK_URL/admin/realms/$KEYCLOAK_REALM/clients/$CLIENT_UUID/protocol-mappers/models" |
  jq -r '.[] | select(.name == "groups") | .id // empty')"
if [ -z "$MAPPER_ID" ]; then
  code="$(curl -ksS --max-time 20 -o /dev/null -w '%{http_code}' "${AUTH[@]}" \
    -H 'Content-Type: application/json' -X POST \
    -d '{"name":"groups","protocol":"openid-connect","protocolMapper":"oidc-group-membership-mapper","config":{"claim.name":"groups","full.path":"false","id.token.claim":"true","access.token.claim":"true","userinfo.token.claim":"true","multivalued":"true"}}' \
    "$KEYCLOAK_URL/admin/realms/$KEYCLOAK_REALM/clients/$CLIENT_UUID/protocol-mappers/models")"
  case "$code" in 201|409) ;; *) echo "create groups mapper failed: HTTP $code" >&2; exit 1;; esac
fi

CLIENT_SECRET="$(curl -ksS --max-time 20 "${AUTH[@]}" \
  "$KEYCLOAK_URL/admin/realms/$KEYCLOAK_REALM/clients/$CLIENT_UUID/client-secret" |
  jq -r '.value')"
[ -n "$CLIENT_SECRET" ] || { echo "could not read client secret" >&2; exit 1; }

jq -n --arg secret "$CLIENT_SECRET" '{
  apiVersion: "v1", kind: "Secret", type: "Opaque",
  metadata: {name: "'"$SECRET_NAME"'", namespace: "openshift-config"},
  stringData: {clientSecret: $secret}
}' | oc apply -f - >/dev/null

CA_BUNDLE="$(oc get cm default-ingress-cert -n openshift-config-managed -o jsonpath='{.data.ca-bundle\.crt}')"
oc create configmap "$CA_CONFIGMAP" -n openshift-config \
  --from-literal="ca.crt=$CA_BUNDLE" --dry-run=client -o yaml | oc apply -f - >/dev/null

ISSUER="$KEYCLOAK_URL/realms/$KEYCLOAK_REALM"
PATCH="$(oc get oauth cluster -o json | jq \
  --arg name "$IDP_NAME" --arg client "$CLIENT_ID" --arg secretName "$SECRET_NAME" \
  --arg ca "$CA_CONFIGMAP" --arg issuer "$ISSUER" --arg timeout "$TIMEOUT" '{
    spec: (.spec
      | .identityProviders = [{
          name: $name, mappingMethod: "claim", type: "OpenID",
          openID: {
            clientID: $client,
            clientSecret: {name: $secretName},
            ca: {name: $ca},
            issuer: $issuer,
            claims: {
              preferredUsername: ["preferred_username"],
              name: ["name"],
              email: ["email"],
              groups: ["groups"]
            }
          }
        }]
      | .tokenConfig = ((.tokenConfig // {}) + {accessTokenInactivityTimeout: $timeout})
    )
  }')"
oc patch oauth cluster --type=merge -p "$PATCH" >/dev/null
oc rollout status deployment/oauth-openshift -n openshift-authentication --timeout=180s >/dev/null
echo "OAuth cluster configured: OIDC provider '$IDP_NAME' (${CLIENT_ID}), HTPasswd removed, timeout=${TIMEOUT}"
