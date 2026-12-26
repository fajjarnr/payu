#!/usr/bin/env bash
# Trust the cert-manager PayU Central CA in RHACS Central after applying
# acs/rhacs.yaml. The CA content is dynamic, so it is synced post-issuance
# instead of being committed to Git.
set -euo pipefail

NS="${RHACS_NAMESPACE:-stackrox}"
CENTRAL="${RHACS_CENTRAL:-payu-central}"
SECRET="${RHACS_CA_SECRET:-payu-central-ca-secret}"

CA="$(oc get secret "$SECRET" -n "$NS" -o jsonpath='{.data.tls\.crt}' | base64 -d)"
[ -n "$CA" ] || { echo "CA secret $NS/$SECRET has not been issued yet" >&2; exit 1; }

# Pipeline RHACS tasks mount this ConfigMap as the Central CA bundle.
printf '%s\n' "$CA" > /tmp/rhacs-central-ca.pem
oc create configmap rhacs-central-ca -n payu-cicd --from-file=ca.pem=/tmp/rhacs-central-ca.pem \
  --dry-run=client -o yaml | oc apply -f - >/dev/null
rm -f /tmp/rhacs-central-ca.pem

CAS_JSON="$(oc get "central.platform.stackrox.io/$CENTRAL" -n "$NS" -o jsonpath='{.spec.tls.additionalCAs}')"
PATCH="$(CA="$CA" CAS_JSON="${CAS_JSON:-[]}" python3 - <<'PY'
import json, os

cas = json.loads(os.environ["CAS_JSON"])
ca = os.environ["CA"]
kept = [x for x in cas if x.get("name") not in ("payu-central-ca", "payu-central-ca.crt")]
desired = kept + [{"name": "payu-central-ca", "content": ca}]
if desired != cas:
    print(json.dumps({"spec": {"tls": {"additionalCAs": desired}}}))
PY
)"

if [ -z "$PATCH" ]; then
  echo "payu-central-ca already trusted by $NS/$CENTRAL"
  exit 0
fi

oc patch "central.platform.stackrox.io/$CENTRAL" -n "$NS" --type=merge -p "$PATCH"
oc rollout restart deployment/config-controller -n "$NS"
echo "payu-central-ca synced into $NS/$CENTRAL"
