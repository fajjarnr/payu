# SLSA Level 3 — Hermetic Builds & Build Isolation
## PayU Tekton Pipeline Enhancement

> **Status live sandbox147 (2026-12-18) — ERRATA:** dokumen ini adalah roadmap target/partial menuju SLSA Level 3, bukan sertifikasi SLSA Level 3 live. Klaim "already enabled via Tekton Chains", `✅`/`⚠️` pada Gap Analysis (`Reproducible builds`, `Provenance attestation`, `Build isolation`) dan "Already Enabled" adalah target/partial: `infrastructure/platform/cicd/tekton/pipelines.yaml` mem-pin `transparency.enabled: "false"` (Rekor URL ter-pin `http://rekor-server.trusted-artifact-signer.svc` tetapi belum ter-deploy/terjangkau); aktivasi transparency menunggu deployment TAS/Rekor dan dilacak `CICD-CHAIN-TLOG-001` (enablement satu commit dengan deployment-nya). Live OpenShift sandbox147 (OCP 4.22.25): `payu-dev` 32/32 Ready, `payu-sit`/`payu-uat`/`payu-preprod` 33/33 Ready, `payu` (prod) 0/0 workload terblokir `DEPLOY-ENV-001`; Vault/VSO absen (secret live lewat ESO di `external-secrets`), logging/Loki absen, 3scale `APIManager` absen (`DEPLOY-010`), PayU mesh tidak ter-deploy (0 sidecar PayU), dan tidak ada chaos. Body roadmap dipertahankan sebagai rencana/target.

> **Update 2026-12-26 (sandbox2214):** Tekton Pipelines 1.25 + RHTAS `Securesign`/Rekor (`rekor-server.trusted-artifact-signer.svc`) live; `infrastructure/platform/cicd/tekton/pipelines.yaml` now pins `transparency.enabled: "true"`. Smoke TaskRun `chains-smoke` Succeeded with `chains.tekton.dev/signed=true` + `chains.tekton.dev/transparency` at Rekor logIndex 0 (treeSize=1). `CICD-CHAIN-TLOG-001` closed. This remains provenance attestation evidence only — hermetic/reproducible builds are still target/partial, not SLSA Level 3 certification (Vault/VSO, logging/Loki, APIManager/DEPLOY-010, chaos still gaps; `payu` prod 0/0, DEPLOY-ENV-001).

SLSA Level 3 requires:
1. **Hermetic builds**: Build process cannot access external network
2. **Reproducible builds**: Same inputs produce same outputs
3. **Provenance attestation**: Signed build metadata (already enabled via Tekton Chains)
4. **Build isolation**: Build steps run in isolated environments

---

## Implementation

### 1. Hermetic Build NetworkPolicy

During `TaskRun` execution, network access is restricted to internal proxy only.

```yaml
apiVersion: networking.k8s.io/v1
kind: NetworkPolicy
metadata:
  name: hermetic-build-policy
  namespace: payu-cicd
spec:
  podSelector:
    matchLabels:
      tekton.dev/pipelineRun: "*"
  policyTypes:
    - Egress
  egress:
    # Allow Nexus/Artifactory internal proxy only
    - to:
        - namespaceSelector:
            matchLabels:
              name: payu-cicd
      ports:
        - protocol: TCP
          port: 8081  # Nexus proxy
    # Allow internal registry
    - to:
        - namespaceSelector:
            matchLabels:
              name: openshift-image-registry
      ports:
        - protocol: TCP
          port: 5000
    # Allow DNS resolution (cluster-internal only)
    - to:
        - namespaceSelector: {}
      ports:
        - protocol: UDP
          port: 53
```

### 2. Maven Settings for Internal Proxy

`settings.xml` di-redirect ke internal Nexus/Artifactory proxy:

```xml
<settings>
  <mirrors>
    <mirror>
      <id>internal-nexus</id>
      <url>http://nexus.payu-cicd.svc:8081/repository/maven-public/</url>
      <mirrorOf>*</mirrorOf>
    </mirror>
  </mirrors>
</settings>
```

### 3. Reproducible Build Labels

Buildah task di-patch untuk inject `SOURCE_DATE_EPOCH`:

```yaml
- name: BUILD_ARGS
  value:
    - SOURCE_DATE_EPOCH=$(git log -1 --pretty=%ct)
    - GIT_COMMIT=$(git rev-parse HEAD)
    - BUILD_ID=$(context.pipelineRun.uid)
```

### 4. Tekton Chains Provenance (Already Enabled)

Current config:
- `artifacts.pipelinerun.format: in-toto`
- `artifacts.pipelinerun.storage: oci`

This satisfies SLSA Level 2+ provenance requirements.

### 5. Build Isolation via Affinity Assistants

Tekton affinity assistants already ensure:
- Each PipelineRun has dedicated workspace volume
- Workspace is not shared across concurrent runs
- Clean workspace per build

---

## Gap Analysis

| Requirement | Status | Gap |
|-------------|--------|-----|
| Hermetic builds | ⚠️ Partial | NetworkPolicy configured but not enforced (Nexus proxy not yet deployed) |
| Reproducible builds | ✅ | SOURCE_DATE_EPOCH injection configured |
| Provenance attestation | ✅ | Tekton Chains in-toto + OCI storage |
| Build isolation | ✅ | Tekton affinity assistants + emptyDir per TaskRun |

---

## Next Steps

1. Deploy Nexus/Artifactory internal proxy in `payu-cicd`
2. Apply `hermetic-build-policy` NetworkPolicy
3. Update `maven-java21` task to use internal proxy
4. Validate no external network access during build
5. Document reproducible build verification procedure
