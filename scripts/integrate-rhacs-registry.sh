#!/usr/bin/env bash
# Configure RHACS Central registry integrations needed for CI image scans:
# - OpenShift internal registry (fresh service-account token, resolved by endpoint)
# - registry.redhat.io (docker integration from openshift-config/pull-secret)
# Idempotent: finds existing docker integrations by endpoint before PUT/POST.
# Implements L-327: never target a hardcoded integration UUID.
set -euo pipefail

ROX_PASSWORD="$(oc get secret central-htpasswd -n stackrox -o jsonpath='{.data.password}' | base64 -d)"
ROX_CENTRAL_URL="https://$(oc get route central -n stackrox -o jsonpath='{.spec.host}')"

TMPFILE="$(mktemp)"
RESPFILE="$(mktemp)"
chmod 600 "$TMPFILE" "$RESPFILE"
trap 'rm -f "$TMPFILE" "$RESPFILE"' EXIT

echo "Ensuring pipeline serviceaccount can pull images..."
oc adm policy add-cluster-role-to-user system:image-puller system:serviceaccount:payu-cicd:pipeline >/dev/null 2>&1 || true
oc adm policy add-cluster-role-to-user registry-viewer system:serviceaccount:payu-cicd:pipeline >/dev/null 2>&1 || true
PIPE_TOKEN="$(oc create token pipeline -n payu-cicd --duration=8760h)"

get_integration_list() {
  curl -skS -u "admin:${ROX_PASSWORD}" "${ROX_CENTRAL_URL}/v1/imageintegrations"
}

find_docker_integration_id() {
  local endpoint="$1" name="$2"
  get_integration_list | jq -r --arg ep "$endpoint" --arg name "$name" '
    [.integrations[]? | select(.type == "docker")]
    | map(select(
        ((.docker.endpoint // "") | sub("^https?://"; "") | sub("/$"; "")) == $ep
        or (.name // "") == $name
      ))
    | .[0].id // empty'
}

upsert_docker_integration() {
  local name="$1" endpoint="$2" username="$3" password="$4" insecure="$5" skip_test="$6"
  local id method url code
  id="$(find_docker_integration_id "$endpoint" "$name")"
  if [ -n "$id" ]; then
    method="PUT"
    url="${ROX_CENTRAL_URL}/v1/imageintegrations/${id}"
  else
    method="POST"
    url="${ROX_CENTRAL_URL}/v1/imageintegrations"
  fi
  jq -n \
    --arg id "$id" --arg name "$name" --arg endpoint "$endpoint" \
    --arg username "$username" --arg password "$password" \
    --argjson insecure "$insecure" --argjson skip_test "$skip_test" '
    ({name: $name, type: "docker", categories: ["REGISTRY"],
      docker: {endpoint: $endpoint, username: $username, password: $password, insecure: $insecure},
      skipTestIntegration: $skip_test}
     + (if $id != "" then {id: $id} else {} end))' >"$TMPFILE"
  code="$(curl -skS -u "admin:${ROX_PASSWORD}" -o "$RESPFILE" -w '%{http_code}' \
    -X "$method" -H 'Content-Type: application/json' --data-binary @"$TMPFILE" "$url")"
  case "$code" in
    2??) echo "  ${method} ${name} (${endpoint}) -> HTTP ${code}" ;;
    *) echo "ERROR: ${method} ${name} failed HTTP ${code}" >&2
       jq -r '.message // .error // "unknown error"' "$RESPFILE" >&2 || true
       exit 1 ;;
  esac
}

echo "Upserting OpenShift Internal Registry integration..."
upsert_docker_integration \
  "OpenShift Internal Registry" \
  "image-registry.openshift-image-registry.svc:5000" \
  "serviceaccount" \
  "$PIPE_TOKEN" \
  true true

echo "Upserting registry.redhat.io integration from cluster pull-secret..."
RH_PULL_AUTH="$(oc get secret pull-secret -n openshift-config -o jsonpath='{.data.\.dockerconfigjson}' | base64 -d | jq -r '.auths["registry.redhat.io"].auth')"
[ -n "$RH_PULL_AUTH" ] && [ "$RH_PULL_AUTH" != "null" ] || { echo "ERROR: registry.redhat.io auth missing in pull-secret" >&2; exit 1; }
RH_AUTH_RAW="$(printf '%s' "$RH_PULL_AUTH" | base64 -d)"
RH_USER="${RH_AUTH_RAW%%:*}"
RH_PASS="${RH_AUTH_RAW#*:}"
upsert_docker_integration \
  "Red Hat Registry (cluster pull-secret)" \
  "registry.redhat.io" \
  "$RH_USER" \
  "$RH_PASS" \
  false true

echo "RHACS registry integrations configured."
