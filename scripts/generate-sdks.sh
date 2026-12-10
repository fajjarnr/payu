#!/bin/bash
# Reproducible SDK generation from the committed OpenAPI snapshot.
# Source of truth: sdk/openapi/payu-gateway.json (snapshot of gateway-service
# /q/openapi; refresh by re-fetching from a running gateway — see sdk/README.md).
# Generator pinned: @openapitools/openapi-generator-cli 7.28.0 via npx.
# Hand-written facades are preserved: TS client.ts/errors/interceptors and the
# whole sdk/java tree are NOT overwritten (generated TS is reference-only in /tmp).
# Client library version = API version in the snapshot (info.version).
set -euo pipefail
cd "$(dirname "$0")/.."
GENVER="7.28.0"  # pin via: npx @openapitools/openapi-generator-cli version-manager set $GENVER (done once per machine)
SPEC="sdk/openapi/payu-gateway.json"
echo "[*] TypeScript (typescript-axios) -> /tmp/sdk-ts-gen (reference only; hand-maintained facade in sdk/typescript/src/client.ts + src/generated/api.ts|models.ts preserved — see sdk/README.md trade-off)"
npx -y @openapitools/openapi-generator-cli generate \
  -g typescript-axios -i "$SPEC" -o /tmp/sdk-ts-gen \
  --additional-properties=withInterfaces=true,withSeparateModelsAndApi=true,supportES6=true,typescriptThreePlus=true,useSingleRequestParameter=true,useEnumExtension=true,apiPackage=api,modelPackage=models
echo "[*] Generated TS reference written to /tmp/sdk-ts-gen (not committed over the facade)"
echo "[*] Python (python) -> sdk/python/payu_sdk"
npx -y @openapitools/openapi-generator-cli generate \
  -g python -i "$SPEC" -o /tmp/sdk-py-gen \
  --additional-properties=projectName=payu_sdk,packageName=payu_sdk
rm -rf sdk/python/payu_sdk
cp -r /tmp/sdk-py-gen/payu_sdk sdk/python/payu_sdk
cp /tmp/sdk-py-gen/README.md sdk/python/README-generated.md 2>/dev/null || true
cp /tmp/sdk-py-gen/setup.py sdk/python/setup.py 2>/dev/null || true
cp /tmp/sdk-py-gen/requirements.txt sdk/python/requirements.txt 2>/dev/null || true
APIVER="$(python3 -c "import json;print(json.load(open('$SPEC'))['info']['version'])")"
sed -i "s/^__version__ = \".*\"/__version__ = \"$APIVER\"/" sdk/python/payu_sdk/__init__.py
sed -i "s/^VERSION = \".*\"/VERSION = \"$APIVER\"/" sdk/python/setup.py 2>/dev/null || true
echo "[*] Java: hand-written client remains canonical (see sdk/README.md); generated Java not emitted."
echo "Done. Generator: openapi-generator-cli $GENVER"
