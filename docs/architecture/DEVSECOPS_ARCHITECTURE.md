# PRD — DevSecOps Enterprise-Grade Pipeline (Open Source Edition)

## OpenShift Container Platform — Payu Namespace Strategy

| Field               | Value                                               |
| ------------------- | --------------------------------------------------- |
| **Versi**           | **1.5.4**                                           |
| **Status**          | Live sandbox2214 (2026-12-28): non-prod + prod (lab waiver) bootstrapped; Tekton/RHTAS/Kyverno/Vault/Compliance/PVC ODF + cleanup CronJob live; RHACS admission `Enabled/Fail` live tetapi SecuredCluster sensor `0/1` degraded; external real-production gates masih terbuka |
| **Tanggal**         | 2026-12-28                                          |
| **Target Cluster**  | `apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com` (OCP 4.22.27, 15 node Ready) — cluster live lab; target produksi komersial tetap cluster terpisah |
| **Author**          | Platform Engineering Team                           |
| **Klasifikasi**     | CONFIDENTIAL _(Internal Personal Project Use Only)_ |
| **Target Audience** | Engineering Lead, CISO, Platform Team               |

> ⚠️ **Disclaimer**: Dokumen ini bersifat CONFIDENTIAL untuk keperluan internal dan personal project development. Tidak untuk distribusi eksternal atau produksi komersial tanpa review legal dan keamanan.

> ### 📍 Live state sandbox2214 (2026-12-28) — sumber kebenaran status saat ini
>
> Blok ini dicatat dari `oc` read-only di cluster live dan **meng-override** klaim historis bertanggal lebih lama di bawah.
>
> - **Workloads**: `payu-dev` 32 Deployment, `payu-sit` 33, `payu-uat` 33, `payu-preprod` 34, `payu` (prod) 30/30 Rollout Healthy + 3 Deployment Healthy; Keycloak 5/5 CR Ready (9 pod: prod 3, uat/preprod 2, sit/sso 1), CNPG `payu-database` 3/3 di 5 env + `payu-3scale-system-db` & `rhtas-postgres` 3/3 healthy, Kafka/Artemis Ready, cache 2 pod/env mTLS, VSO 78/78 Ready.
> - **Service mesh**: OSSM/Istio Sail `Istio`/`IstioCNI` v1.30.5 Healthy; `PeerAuthentication` STRICT di `payu-dev`/`payu-uat`/`payu-preprod`/`payu` (`payu-sit` PERMISSIVE) + `AuthorizationPolicy` live di `payu` (10), `payu-dev` (3), `payu-mesh-gateway` (1); pod workload Running (mesh 2/2, non-mesh 1/1; 0 non-ready).
> - **Tekton**: OpenShift Pipelines 1.25.0; **35 Pipeline** (30 per-service + 5 shared), **31 Task**, 34 contoh `PipelineRun` di repo; live **35 PipelineRun Completed** (30 batch `ci-odf-20261228` + 5 `pitest-nightly` 03:00 UTC) dan **470/470 TaskRun Succeeded** (0 failed). Webhook EventListener tidak ada; **drift live**: TriggerTemplate `payu-build-template` + TriggerBinding `payu-build-binding` masih ada (tidak dikelola kustomization; `triggers/git-webhook-trigger.yaml` unauthenticated tidak di-deploy; contract test `test_unauthenticated_webhook_trigger_is_not_deployed`); eksekusi via manifest PipelineRun. Tekton Chains aktif (`transparency.enabled=true`, `transparency.url=http://rekor-server.trusted-artifact-signer.svc`, storage OCI); Tekton Results v0.21.0 retention 365 hari (`is_external_db=false`). Maven compile memakai mirror **Nexus** live (operator v3.99.2-1, `NexusRepo payu-nexus`, `http://payu-nexus.payu-nexus.svc:8081/repository/maven-public`; PVC 50Gi `nexusrepo-storage`; EULA accepted + anonymous read; task `maven-java25` menyuntik `<mirror>` ke settings.xml dan pipeline compile mengirim `MAVEN_MIRROR_URL`).
> - **RHTAS**: operator v1.4.6; `Securesign securesign-ha` Status **Ready** (Rekor/Fulcio/TUF/TSA/CTLog/Trillian; 31 pod Running + 5 Completed). Tekton Chains mengirim provenance ke Rekor RHTAS (mis. `chains-smoke` logIndex 6); task `cosign-sign` memakai keypair `signing-secrets` + RHTAS TUF (`cosign initialize --mirror http://tuf...`) + Rekor + TSA (`http://tsa-server...:3000/api/v1/timestamp`) lalu `cosign verify`. NetworkPolicy mengizinkan `payu-cicd` → Rekor/TSA (3000) dan TUF (8080).
> - **RHACS**: Central/SecuredCluster v5.0.2; **Central Available/Deployed True** (Tainted `UnsafeRBAC`, known RHSB-2026-022 opt-out); **SecuredCluster `Deployed=True`, `Available=False` (`WorkloadsNotReady: sensor 0/1`, readiness probe `/ready` timeout)**; admissionControl `Enabled` + failurePolicy `Fail` (admission-control 3/3 Running); task `rhacs-image-scan`, `rhacs-image-check`, `rhacs-deployment-check` live. Audit snapshot 2026-12-27 (29 manifest Deployment prod): 29/29 melanggar `Fixable Severity at least Important` (HIGH, 553 pasangan CVE/komponen fixable), 5 simulator melanggar `Pod Service Account Token Automatically Mounted` (MEDIUM); `rhacs-image-check` belum dijadikan blocking gate di per-service pipeline.
> - **Kyverno**: 10 ClusterPolicy live (8 pod controller Running), termasuk `require-cosign-signature` Enforce; **Vault** 3/3 Running (awskms auto-unseal, snapshot S3); **VSO** 78/78 Ready; **3scale** APIManager Available; **Logging** LokiStack + ClusterLogForwarder Ready (6.6.4); **Compliance** 6 scan CIS/PCI `DONE COMPLIANT`.
> - **RHTAS / SBOM:** `Securesign securesign-ha` disinkronkan ke manifest (`infrastructure/platform/security/rhtas/securesign-ha.yaml`, attestation S3 `payu-rhtas-rekor-attestations-9l5kc`, TUF CephFS); `rekor.maxRequestBodySize: 33554432` dan `rekor.attestations.maxSize: 32Mi` untuk SBOM ML/web besar (DSSE analytics ~10.55MB melampaui default Rekor 10MiB).
> - **Pipeline per-service (2026-12-28):** **30/30 Pipeline `*-pipeline` sukses end-to-end** via `PipelineRun` manifest batch `ci-odf-20261228` (tag uji SemVer `1.99.1`, tidak menimpa tag deployed) dengan seluruh PVC pipeline di ODF; alur clone → gitleaks/trufflehog/semgrep → unit test (Maven/pytest/Vitest+a11y) → buildah → Syft/Grype/Trivy/RHACS scan → `cosign-sign` (keypair + RHTAS TUF/Rekor/TSA + `cosign verify`) → `argocd-sync-wait` → ZAP baseline + k6 → `gitops-writeback`; semua `cosign-sign` sukses (30/30) dan PipelineRun membawa annotation `chains.tekton.dev/signed=true` (30/30). 5 `PipelineRun` `pitest-*` nightly (auth/partner/account/wallet/transaction) juga Completed 03:00-03:05 UTC → total live **35/35 PipelineRun Completed**. Perbaikan pendukung: `trivy` cache DB RWX `trivy-cache` (10Gi CephFS) + `flock`; `pytest` memasang `pytest-asyncio` + `opencv-python-headless==4.11.0.86`; `semgrep` mengecualikan `__tests__`/`*.test.*`; k6 probe `curl`/`wget`; timeout `rhacs-image-scan` 900s; `rhacs-image-check` belum menjadi blocking gate per-service.
> - **Pipeline PVC ODF (2026-12-28):** manifest pipeline memakai ODF SC: source per-run 5Gi + `m2-cache-shared` 20Gi di `ocs-storagecluster-ceph-rbd` (RWO), `trivy-cache` 10Gi di `ocs-storagecluster-cephfs` (RWX); batch 30 run meminta 180GiB (puncak raw used 116,8GiB/1.500GiB 7,8%). Kondisi live setelah cleanup: **7 PVC Bound** di `payu-cicd` (2 shared + 5 source pitest), total request pipeline 55GiB; seluruh ODF PVC lintas namespace 241GiB (RBD 12×225GiB, CephFS 3×16GiB). ODF 3 OSD × 500GiB (3-way replication) v4.22.14 `HEALTH_OK`; raw used **64,35GiB (4,29%)**, raw available **1.435,65GiB**, `max_avail` **403,53GiB** per pool. Contract test `test_pipeline_persistent_volumes_use_odf_storage` mengunci SC ODF; `m2-cache-shared` tidak dipakai compile (Nexus mirror).
> - **Pipeline PVC cleanup (2026-12-28):** CronJob `cleanup-pipeline-source-pvcs` (`infrastructure/platform/cicd/tekton/cleanup-pvc-cronjob.yaml`, `0 2 * * *`, SA `pipeline`) menghapus PVC source ODF milik PipelineRun terminal (Succeeded/Failed) setelah retensi 24 jam; pod TaskRun terminal yang masih memegang PVC dihapus lebih dulu agar finalizer `pvc-protection` lepas. `m2-cache-shared` dan `trivy-cache` ada di allowlist protected dan tidak disentuh. Verifikasi live membersihkan seluruh source PVC completed; live `payu-cicd` saat ini **7 PVC Bound**: 2 shared protected (UID tidak berubah) + 5 source 5Gi milik PipelineRun `pitest-*` (dibuat 03:00 UTC, masih dalam retensi 24 jam; akan dihapus setelah >24 jam). CronJob `lastSuccessfulTime` 2026-12-28T02:57:37Z. Contract test `test_pipeline_source_pvc_cleanup_cronjob_protects_shared_caches`.
> - **ArgoCD**: 0 PayU `Application`/`ApplicationSet` di `openshift-gitops`; deploy 5 env via direct overlay apply (`oc apply -k`) + Argo Rollouts prod **30/30 Healthy**. **Wazuh/Falco** tidak terpasang.

---

## Daftar Isi

1. [Executive Summary](#1-executive-summary)
2. [Tujuan dan Sasaran](#2-tujuan-dan-sasaran)
3. [Namespace Strategy & Promotion Gate](#3-namespace-strategy--promotion-gate)
4. [Pipeline Stages — Kebutuhan Detail](#4-pipeline-stages--kebutuhan-detail)
   - [4.1 Stage 1 — Source & Commit Security](#41-stage-1--source--commit-security)
   - [4.2 Stage 2 — Build & Image Security](#42-stage-2--build--image-security)
   - [4.3 Stage 3 — Test (payu-dev, payu-dev-*, payu-sit)](#43-stage-3--test-payu-dev-payu-dev--payu-sit)
   - [4.4 Stage 4 — Deploy & Policy Gate](#44-stage-4--deploy--policy-gate)
   - [4.5 Stage 5 — Runtime Security](#45-stage-5--runtime-security)
   - [4.6 Stage 6 — Observability & Compliance](#46-stage-6--observability--compliance)
5. [OWASP Top 10 & API Security Compliance Matrix](#5-owasp-top-10--api-security-compliance-matrix)
6. [Tool Stack — 100% Open Source](#6-tool-stack--100-open-source)
7. [Implementation Roadmap](#7-implementation-roadmap)
8. [Non-Functional Requirements](#8-non-functional-requirements)
9. [Backup & Disaster Recovery](#9-backup--disaster-recovery) 🔵
10. [Cost Management & FinOps](#10-cost-management--finops) 🟡
11. [Multi-Cluster & Federation Strategy](#11-multi-cluster--federation-strategy) 🟠
12. [Image Registry Strategy](#12-image-registry-strategy) 🟡
13. [Network Segmentation](#13-network-segmentation) 🔵
14. [API Gateway & WAF](#14-api-gateway--waf) 🟡
15. [PCI-DSS v4.0 Compliance Mapping](#15-pci-dss-v40-compliance-mapping) 🟡
16. [Data Residency & Sovereignty](#16-data-residency--sovereignty) 🟠
17. [Brownfield Adoption Guide](#17-brownfield-adoption-guide) 🟠
18. [Incident Response Playbook](#18-incident-response-playbook) 🔵
19. [Testing Strategy](#19-testing-strategy) 🔵
20. [Risiko & Mitigasi](#20-risiko--mitigasi)
21. [Developer Experience (DevEx)](#21-developer-experience-devex)
22. [Version History](#22-version-history)
23. [RACI Matrix](#23-raci-matrix)
24. [Glosarium](#24-glosarium)

---

> ### 📌 Implementation Scope Legend
>
> Dokumen ini mencakup arsitektur untuk **lab/personal project** maupun **production enterprise**. Setiap section dan roadmap item ditandai dengan badge berikut:
>
> | Badge | Arti | Kapan Implementasi |
> |-------|------|-------------------|
> | 🔵 **Lab Essential** | Wajib untuk lab/personal project | Segera — fondasi keamanan dasar |
> | 🟡 **Lab Recommended** | Disarankan untuk lab, value tinggi | Jika waktu dan resource memungkinkan |
> | 🟠 **Enterprise Target** | Aspirational — untuk production enterprise | Saat scaling ke multi-tenant/regulated environment |

> **Evidence snapshot historis (2026-08-06, cluster lama — bukan status live):** Tekton dev test `account-service-test-8wq8w` completed with fetch, unit, architecture, integration, and report tasks succeeded. SIT promotion `account-service-deploy-sit-6d4jx` completed with immutable image promotion, GitOps write-back, Argo sync-wait, ZAP baseline, k6 smoke, Schemathesis, and notification succeeded. UAT, preprod, and production promotion remain open pending registry/Vault credentials, their environment gates, and production approval.

## 1. Executive Summary

Dokumen ini mendefinisikan kebutuhan produk untuk implementasi pipeline DevSecOps enterprise-grade pada platform OpenShift Container Platform (OCP) yang digunakan oleh Payu. Pipeline ini dirancang untuk memastikan keamanan end-to-end mulai dari commit kode hingga deployment production, dengan kepatuhan penuh terhadap **OWASP Top 10 2025**, **OWASP API Security Top 10 2023**, standar **SLSA Level 2+**, dan regulasi keamanan finansial (**PCI-DSS v4.0**, ISO 27001, Bank Indonesia).

> **Scope:** Semua aplikasi yang di-deploy di namespace `payu-dev`, `payu-sit`, `payu-uat`, `payu-preprod`, dan `payu` (production) wajib melewati pipeline ini tanpa pengecualian.

Pipeline ini mengintegrasikan **OpenShift Pipelines (Tekton)**, **OpenShift GitOps (ArgoCD)**, dan **OpenShift Advanced Cluster Security (StackRox)** sebagai foundation, diperkuat dengan **100% tooling open-source** untuk menutup gap keamanan pada setiap stage dengan biaya lisensi minimal.

**Prinsip Utama:**

- ✅ **Shift-Left Security**: Deteksi celah keamanan sedini mungkin di stage source
- ✅ **Zero-Trust Architecture**: mTLS mandatory antar service, deny-by-default network policy
- ✅ **Immutable Infrastructure**: Tidak ada perubahan langsung ke namespace tanpa GitOps workflow (RHCOS immutable OS)
- ✅ **Supply Chain Security**: Image signing wajib (Cosign + Sigstore) sebelum deployment
- ✅ **Continuous Compliance**: Monitoring via ComplianceOperator, Wazuh, dan ACS policy engine
- ✅ **Developer Experience**: Pipeline feedback loop < 15 menit, local setup < 30 menit

---

## 2. Tujuan dan Sasaran

### 2.1 Tujuan Bisnis

- Mengurangi risiko insiden keamanan di environment production sebesar 80% dalam 12 bulan pertama
- Memastikan audit trail yang lengkap untuk semua perubahan di setiap namespace (retention 12+ bulan)
- Memenuhi persyaratan kepatuhan **PCI-DSS v4.0**, ISO 27001, dan regulasi Bank Indonesia untuk platform pembayaran
- Mempercepat siklus deployment dengan automated security gate yang tidak memerlukan review manual berulang
- Mencapai target MTTR (Mean Time to Recover) < 30 menit untuk insiden keamanan di production
- Mengoptimalkan TCO (Total Cost of Ownership) dengan stack 100% open-source

### 2.2 Tujuan Teknis

| Tujuan                       | Implementasi                                                                           |
| ---------------------------- | -------------------------------------------------------------------------------------- |
| **Shift-Left Security**      | SAST/SCA di pre-commit & CI, DAST di early staging                                     |
| **Zero-Trust Network**       | mTLS via OSSM/Istio, NetworkPolicy deny-by-default, AuthorizationPolicy explicit allow |
| **Immutable Infrastructure** | GitOps dengan ArgoCD, drift detection aktif, no manual kubectl exec di prod            |
| **Supply Chain Security**    | Cosign keypair (`signing-secrets`) + RHTAS Rekor/TSA/TUF + Tekton Chains provenance; keyless Fulcio tersedia tapi tidak dipakai pipeline; SBOM (Syft) di-attach |
| **Continuous Compliance**    | ComplianceOperator CIS/PCI (6 scan COMPLIANT), RHACS policy engine, LokiStack/CLF; Wazuh belum terpasang |
| **API Security First**       | Schemathesis fuzzing + Dredd contract testing + OWASP DSOP validation                  |
| **Chaos Engineering**        | LitmusChaos (app-level) di SIT, Kraken (infra-level) di Pre-Prod                       |
| **Observability Native**     | LokiStack + Grafana (OCP default), Wazuh untuk SIEM/compliance                         |

### 2.3 KPI Keberhasilan

| KPI                              | Baseline | Target 6 Bulan | Target 12 Bulan |
| -------------------------------- | -------- | -------------- | --------------- |
| Critical vuln di prod            | Unknown  | < 5 open       | 0 open          |
| MTTR insiden keamanan            | > 4 jam  | < 1 jam        | < 30 menit      |
| Pipeline coverage                | ~40%     | 80%            | 100% workloads  |
| OWASP Web + API compliance score | ~50%     | 85%            | > 95%           |
| Image signing adoption           | 0%       | 80%            | 100%            |
| Policy-as-code coverage          | ~20%     | 70%            | 100%            |
| **Pipeline feedback loop**       | -        | < 20 menit     | < 15 menit      |
| **Local dev setup time**         | -        | < 45 menit     | < 30 menit      |

---

## 3. Namespace Strategy & Promotion Gate

Setiap namespace merepresentasikan environment yang terisolasi dengan kebijakan keamanan berbeda. Promosi antar namespace hanya dapat dilakukan melalui GitOps workflow dan memerlukan gate yang lolos secara otomatis maupun manual sesuai tingkat risiko environment.

### 3.1 Namespace Matrix

| Namespace      | Environment             | Deployment Mode       | Approval Gate                          | RBAC                   | Network Policy      | Chaos Strategy                                                                    |
| -------------- | ----------------------- | --------------------- | -------------------------------------- | ---------------------- | ------------------- | --------------------------------------------------------------------------------- |
| `payu-dev-*`   | **Preview/PR Env**      | Auto per PR           | Pipeline cepat (< 10m): SAST, SCA, Unit, Smoke | Dev + QA               | Isolated per branch | None _(opsional: Litmus light)_                                                   |
| `payu-dev`     | **Integration Env**     | Auto (merge ke `main`; live: direct overlay apply) | Pipeline penuh: DAST, Contract, k6 (Basic)     | Dev + SRE              | Permissive internal | None                                                                              |
| `payu-sit`     | System Integration Test | Auto + security gate  | ACS policy pass + no critical CVE      | QA + Dev + SRE         | Restricted ingress  | **LitmusChaos** (app-level: pod kill, network latency, disk fill)                 |
| `payu-uat`     | User Acceptance Test    | Semi-auto             | Manual PO/QA + ACS + Schemathesis pass | QA + PM + SRE          | Strict — UAT only   | None                                                                              |
| `payu-preprod` | Pre-Production          | Manual trigger        | Pen test + CAB + **Kraken chaos pass** | SRE + Security         | Mirror production   | **Kraken + Cerberus** (infra-level: etcd kill, node crash, API server disruption) |
| `payu` (prod)  | Production              | Blue/Green via **Argo Rollouts** | CAB + CISO sign-off + health check     | SRE only (break-glass) | Zero-trust strict   | None _(red team exercise quarterly)_                                              |

> 💡 **Preview Environment**: Desain target memakai ArgoCD ApplicationSet per PR branch (`payu-dev-{branch}`). **Live sandbox2214 (2026-12-28): belum diaktifkan** — 0 `ApplicationSet`/`Application` PayU di `openshift-gitops`; seluruh environment di-deploy via direct overlay apply. **Manajemen Siklus Hidup**: bila preview diaktifkan, terapkan label `ttl: 48h` pada namespace + CronJob cleanup.

### 3.2 Promotion Rules

> **Aturan emas:** Promote by **image digest**, bukan by tag. Setiap image harus ditandatangani dengan Cosign sebelum masuk namespace manapun.

1. **payu-dev** — Triggered otomatis setiap merge ke branch `main`. Tidak memerlukan approval manual.
2. **payu-dev-{branch}** — Target preview environment (belum diaktifkan di sandbox2214).
3. **payu-sit** — Triggered otomatis setelah payu-dev sukses. Memerlukan: (a) ACS policy pass (no critical CVE), (b) LitmusChaos experiment pass (app resiliency).
4. **payu-uat** — Memerlukan approval manual dari Product Owner dan QA Lead via ArgoCD sync gate + Schemathesis API fuzzing pass.
5. **payu-preprod** — Memerlukan: (a) Hasil pen test internal, (b) Kraken chaos experiment pass dengan Cerberus go/no-go signal, (c) CAB approval.
6. **payu (prod)** — Memerlukan: (a) CISO sign-off, (b) CAB approval, (c) window maintenance terdefinisi, (d) rollback otomatis jika health check gagal dalam 5 menit.

### 3.3 Emergency / Hotfix Workflow

> ⚡ **Critical Path untuk Production Incident**

```mermaid
graph LR
    A[Critical Bug Detected] --> B["Create hotfix/{ticket-id} branch"]
    B --> C["CI Pipeline: SAST+SCA+Image Scan"]
    C --> D["Deploy to payu-sit: ACS + Litmus smoke test"]
    D --> E["Emergency Break-glass Bypass / Chatops"]
    E --> F["Deploy to payu-preprod: Kraken chaos smoke + Cerberus"]
    F --> G["Deploy to payu: Blue/Green via Argo Rollouts with auto-rollback"]
    G --> H["Post-Deployment: Full security review dalam 24 jam"]
    H --> I{Review Pass?}
    I -->|Ya| J["Hotfix merged to main, normal workflow resumed"]
    I -->|Tidak| K["Rollback + hotfix branch quarantined"]
```

**Rules Hotfix:**

- Bypass manual UAT approval, tapi **tidak bypass** security scanning (SAST/SCA/Image Scan)
- Wajib deploy ke `payu-sit` minimal 15 menit untuk smoke test + LitmusChaos basic experiment
- Dalam skala lab, formal CAB approval dipercepat/di-bypass dengan mekanisme *glass-break* auto-approval atau persetujuan instan via Chatops (Teams/Slack bot).
- Post-deployment security review wajib dalam 24 jam; jika gagal, hotfix di-rollback dan branch di-quarantine
- Semua hotfix activity di-audit terpisah dan dilaporkan ke CISO dalam 48 jam

---

## 4. Pipeline Stages — Kebutuhan Detail

### 4.1 Stage 1 — Source & Commit Security

**OWASP Coverage:** A05 (Injection) · A02 (Security Misconfig) · A03 (Software Supply Chain Failures) · A08 (Integrity) · A09 (Logging & Alerting) · **API1:2023 (Broken Object Level Authorization)**

#### 4.1.1 Pre-Commit Hooks (Recommended, Not Blocking)

> 🎯 **DevEx Principle**: Pre-commit hooks bersifat _recommended_ untuk developer experience. **CI/CD pipeline adalah enforcer sesungguhnya** untuk menghindari `--no-verify` bypass.

| Hook               | Tool                                                                                 | Language     | Purpose                              |
| ------------------ | ------------------------------------------------------------------------------------ | ------------ | ------------------------------------ |
| Secret Detection   | `detect-secrets` / `gitleaks`                                                        | All          | Scan hardcoded secrets & credentials |
| Commit Lint        | `commitlint`                                                                         | All          | Enforce conventional commit format   |
| Code Lint Security | `eslint-plugin-security` (JS/TS), `bandit` (Python), `gosec` (Go), `spotbugs` (Java) | Per-language | Static security linting              |
| License Check      | `license-checker` / `FOSSA CLI`                                                      | All          | Detect license compliance issues     |

> ✅ **CI Enforcement**: Semua check di atas **wajib dijalankan ulang di Tekton pipeline**. Pre-commit hanya untuk feedback cepat developer.

#### 4.1.2 Secret Scanning (CI Stage — Mandatory)

| Tool                   | Tipe        | Lisensi    | Integrasi                     | Rekomendasi                           |
| ---------------------- | ----------- | ---------- | ----------------------------- | ------------------------------------- |
| **Gitleaks**           | Open Source | MIT        | Tekton task + pre-commit hook | ✅ **Wajib** — fast, accurate, low FP |
| **Trufflehog v3**      | Open Source | AGPL-3.0   | Tekton task, scan git history | ✅ **Wajib** — deep history scanning  |
| **IBM Detect Secrets** | Open Source | Apache 2.0 | CLI + CI plugin               | ⚙️ Alternatif enterprise-friendly     |

#### 4.1.3 SAST (Static Application Security Testing)

| Tool                       | Tipe        | Bahasa      | OWASP Coverage              | Rekomendasi                                          |
| -------------------------- | ----------- | ----------- | --------------------------- | ---------------------------------------------------- |
| **Semgrep OSS**            | Open Source | 30+         | A02, A05, A06, A10, API1-10 | ✅ **Utama** — fast, rule-based, easy custom rules   |
| **SonarQube CE**           | Open Source | 27+         | A03, A05, A06, Code Quality | ✅ **Komplemen** — quality gate + tech debt tracking |
| **Bandit**                 | Open Source | Python only | A02, A05                    | ✅ Wajib untuk service Python                        |
| **Gosec**                  | Open Source | Go only     | A02, A05, A08               | ✅ Wajib untuk service Go                            |
| **SpotBugs + FindSecBugs** | Open Source | Java/Kotlin | A03, A05, A06               | ✅ Wajib untuk service Java                          |

#### 4.1.4 SCA & SBOM (Software Composition Analysis)

- **Syft** — generate SBOM (CycloneDX/SPDX format) untuk setiap image; artifact wajib di-attach ke image manifest
- **Grype** — scan SBOM terhadap CVE database (NVD, GitHub Advisory, OSV); fail pipeline jika critical CVE ditemukan
- **OWASP Dependency-Check** — alternatif/pendamping untuk deteksi vulnerability di dependency tree
- **Renovate Bot** — automated dependency update PR dengan security advisory filtering
- **License Compliance Verification** — SCA tool (Syft/Grype) diwajibkan memindai dan menandai lisensi "copyleft" yang ketat (seperti AGPL, GPL, SSPL). Pipeline harus digagalkan (fail gate) apabila dependensi tersebut melanggar kebijakan lisensi perusahaan.

> 📦 **SBOM Policy**: Setiap image yang masuk registry wajib memiliki SBOM valid. SBOM digunakan untuk: (1) vulnerability tracing, (2) license compliance audit, (3) supply chain attestation (SLSA).

---

### 4.2 Stage 2 — Build & Image Security

**OWASP Coverage:** A03 (Software Supply Chain Failures) · A06 (Insecure Design) · A08 (Integrity Failures) · **SLSA L2+**

#### 4.2.1 Build Requirements

- Semua build menggunakan **Buildah** atau **Source-to-Image (s2i)** di dalam Tekton Pipeline (no Docker-in-Docker)
- Base image harus dari daftar **approved images** di internal registry (Quay.io atau OpenShift Registry)
- Wajib menggunakan **UBI minimal** atau **distroless image** untuk mengurangi attack surface
- Build berjalan dalam **unprivileged mode** — tidak ada root container saat build
- Reproducible builds: `BUILD_DATE`, `GIT_SHA`, `BUILDER_ID` tertanam sebagai image label
- **Hermetic builds** (target SLSA L3): Diperlukan penerapan **NetworkPolicy** spesifik selama `TaskRun` untuk mengisolasi pod build dari koneksi internet eksternal. Semua dependency (Maven, npm, Go modules) **wajib** ditarik melalui *caching proxy* internal (seperti Nexus, Artifactory, atau JFrog) yang telah dikunci.
- **Live sandbox2214 (2026-12-28):** caching proxy Maven internal **Nexus** (`infrastructure/platform/cicd/nexus`, namespace `payu-nexus`, `NexusRepo payu-nexus`, operator v3.99.2-1, 50Gi `nexusrepo-storage` PVC) live; `maven-java25` menyuntik mirror `http://payu-nexus.payu-nexus.svc:8081/repository/maven-public` ke `settings.xml`; anonymous read diaktifkan dan EULA CE diterima (state di PVC — langkah onboarding manual bila PVC dibuat ulang). Kyverno namespace `payu-nexus` dikecualikan dari policy label/root/resource/readonly/cosign seperti `openshift-logging`.

#### 4.2.2 Image Scanning

| Tool               | Tipe          | Scan Coverage                     | Integrasi                                  | Rekomendasi                                              |
| ------------------ | ------------- | --------------------------------- | ------------------------------------------ | -------------------------------------------------------- |
| **Trivy**          | Open Source   | CVE, misconfig, secret, SBOM, IaC | Tekton task, registry webhook              | ✅ **Wajib** — all-in-one, fast, OCP-friendly            |
| **Grype**          | Open Source   | CVE, SBOM matching                | CLI + CI/CD, Anchore Enterprise compatible | ✅ **Komplemen** — deep SBOM analysis                    |
| **ACS / StackRox (RHACS)** | Berbayar (RH) | CVE, policy, runtime, compliance  | OCP native operator                        | ✅ **Live** — Central v5.0.2 Available; SecuredCluster `Deployed=True`, `Available=False` (sensor 0/1 readiness timeout); admissionControl `Enabled/Fail` (3/3 Running); task `rhacs-image-scan`/`rhacs-image-check`/`rhacs-deployment-check` |
| **RHTAS (Rekor/TUF/TSA/Fulcio)** | Red Hat (RH) | Transparency log, trust root, RFC3161 timestamp, keyless CA | Tekton `cosign-sign` + Tekton Chains | ✅ **Live** — `Securesign securesign-ha` Ready; TUF/Rekor/TSA dipakai signing; Fulcio siap untuk keyless |

#### 4.2.3 Image Signing (Wajib)

- **Implementasi live sandbox2214 (2026-12-27):**
  - Task `cosign-sign` memakai **keypair** `signing-secrets` (`cosign.key`/`cosign.pub`) — bukan keyless — dan menginisialisasi trust root dari **RHTAS TUF** (`cosign initialize --mirror http://tuf.trusted-artifact-signer.svc --root http://tuf.trusted-artifact-signer.svc/root.json`).
  - `cosign attest` (CycloneDX SBOM) dan `cosign sign` meng-upload ke **RHTAS Rekor** (`--rekor-url http://rekor-server.trusted-artifact-signer.svc`) dan mengambil timestamp RFC3161 dari **RHTAS TSA** (`--timestamp-server-url http://tsa-server.trusted-artifact-signer.svc:3000/api/v1/timestamp`), lalu task menjalankan `cosign verify --key cosign.pub --rekor-url ...`.
  - **Tekton Chains** aktif untuk provenance in-toto TaskRun/PipelineRun (`artifacts.*.format/storage`), dengan `transparency.url: http://rekor-server.trusted-artifact-signer.svc` (RHTAS Rekor; logIndex smoke `chains-smoke` = 6). Tekton Results menyimpan record 365 hari.
  - **Live sandbox2214 (2026-12-28):** Rekor dibatasi `maxRequestBodySize: 33554432` dan `attestations.maxSize: 32Mi` agar SBOM CycloneDX besar (mis. analytics 7.5MB → DSSE ~10.55MB) dapat di-attest; `securesign-ha.yaml` disinkronkan dengan CR live (S3 attestation, TUF CephFS). `cosign-sign` memverifikasi signature + transparency log offline dan TSA timestamp.
  - **Kyverno `require-cosign-signature`** (Enforce) memverifikasi signature dengan public key `signing-secrets`; RHACS admission (`Enabled/Fail`) menangani policy keamanan lain (privileged container).
  - **Fulcio keyless** sudah dikonfigurasi di `Securesign` (OIDC issuer `https://kubernetes.default.svc`, client `trusted-artifact-signer`) tetapi belum dipakai pipeline — keypair tetap dipakai agar sesuai policy Kyverno saat ini.
  - **Catatan gate**: `rhacs-image-scan` (laporan CVE) ada di semua per-service pipeline; `rhacs-image-check` (build-time policy gate) hanya ada di `payu-build-pipeline` (deprecated). Audit 2026-12-27: `roxctl image check` gagal pada policy `Fixable Severity at least Important` untuk 29/29 manifest Deployment prod, sehingga gate belum diaktifkan di per-service pipeline.

---

### 4.3 Stage 3 — Test (payu-dev, payu-dev-*, payu-sit)

**OWASP Coverage:** A01 (Access Control) · A04 (Crypto) · A05 (Injection) · A07 (Auth) · A10 (Mishandling Except.) · **API Security Top 10**

#### 4.3.1 DAST (Dynamic Application Security Testing)

| Tool                     | Tipe        | Mode                              | OWASP Coverage                           | Rekomendasi                                              |
| ------------------------ | ----------- | --------------------------------- | ---------------------------------------- | -------------------------------------------------------- |
| **OWASP ZAP (Headless)** | Open Source | Active + Passive scan             | A01, A02, A05, A07, A10, API1-10         | ✅ **Wajib** — baseline DAST otomatis di payu-dev        |
| **Nuclei**               | Open Source | Template-based vulnerability scan | A02, A03, A07, exposed panels, misconfig | ✅ **Wajib** — fast scanning untuk known CVE & misconfig |
| **Schemathesis**         | Open Source | Schema-based API fuzzing          | API1, API2, API3, API5, API7             | ✅ **Wajib** — automatic fuzzing dari OpenAPI spec       |

- ZAP dijalankan dalam mode headless di Tekton task setiap deploy ke `payu-dev`
- Scan report di-parse untuk quality gate: **tidak ada high/critical finding** boleh lolos ke `payu-sit`
- Schemathesis dijalankan di `payu-sit` untuk API-heavy services; fail pipeline jika ditemukan crash atau unauthorized access

#### 4.3.2 API Security Testing

- **Schemathesis** — automatic API fuzzing berbasis OpenAPI spec untuk menemukan crash, injection, dan broken access control
- **OWASP DSOP (API Security)** — test API authentication, authorization, rate limiting, input validation, dan mass assignment
- **Dredd** — contract testing antara API spec dan implementasi aktual (memastikan tidak ada breaking changes atau spec drift)

#### 4.3.3 Performance & Chaos Testing

- **k6** — load testing wajib sebelum promote ke `payu-uat` (minimum 1000 req/s, P95 < 500ms, error rate < 0.1%)
- **LitmusChaos** — digunakan di `payu-sit` untuk **application-level chaos**:
  - Pod delete, container kill, network latency/delay antar service, disk fill, CPU/memory stress
  - Menggunakan CRD-based workflow (`ChaosExperiment` + `ChaosEngine`) yang terintegrasi dengan ArgoCD/Tekton
  - Resiliency probes untuk validasi auto-recovery sebelum experiment dianggap pass
- **Kraken** — digunakan di `payu-preprod` untuk **infrastructure-level chaos** spesifik OpenShift:
  - Kill etcd pod, disrupt openshift-apiserver, node crash/reboot, cluster network partition
  - Terintegrasi dengan **Cerberus** sebagai cluster health guardian: memberikan sinyal _go/no-go_ apakah cluster sudah recover sebelum lanjut ke skenario chaos berikutnya
  - Runtime hardening (2026-08-01): manifest `infrastructure/platform/security/chaos/kraken/runtime.yaml` mount emptyDir di `/home/krkn/kraken` + `/tmp` (init `fixperms` + container `kraken`) — OCP CRI-O pernah mount rootfs image `ro` walau `readOnlyRootFilesystem: false` → `kraken.report` write gagal (OPS-2026-08-01-05, L-188).
- _(Chaos Mesh dihapus untuk menghindari redundansi dengan LitmusChaos)_

> **Errata 2026-12-18 (single shared cluster safety)**: cluster sandbox147 is one shared OCP 4.22.25 cluster with 5 worker + 3 master nodes and no isolated chaos node pool. **Zero chaos in production**: `payu` has no chaos manifests, no `ChaosEngine`, no `litmus-chaos` SCC grant, and no chaos cluster-admin binding (`payu-cid` legacy overlay removed). Live Krkn in `payu-preprod` is limited to app-level scenarios pinned to non-prod app pods (`pod_disruption_scenarios`, `namespace_pattern: ^payu-preprod$`, explicit `label_selector`, `kill: 1`); node/etcd/control-plane/zone/time/PVC/network cluster scenarios are **deferred** until a dedicated non-prod cluster or isolated node pool exists. Litmus/Krkn resource RBAC is namespace-scoped Role/RoleBinding `chaos-scc` ClusterRole grants only SCC `use` (`litmus-chaos`/`litmus-portal`); `kraken-chaos` gets read-only cluster `pods`/`namespaces` watch plus namespace write Role; Cerberus retains read-only `cluster-reader`. Tekton gates assert namespace and rendered-scenario allowlist before apply. See `docs/roadmap/GATEWAY_ARCH.md` deferred gap note.

---

### 4.4 Stage 4 — Deploy & Policy Gate

**OWASP Coverage:** A02 (Security Misconfig) · A08 (Software Integrity) · GitOps drift prevention

#### 4.4.1 GitOps Requirements

- Semua konfigurasi deployment disimpan di Git (infrastructure-as-code) dengan **branch protection** dan **required reviews**
- **ArgoCD** — single source of truth untuk state deployment di semua namespace. Sync policy `automated` **wajib mengaktifkan `prune: true` dan `selfHeal: true`** (kecuali resource yang di-manage operator lain — exclude via `ignoreDifferences`/`syncOptions`). Tanpa keduanya, ArgoCD hanya push satu arah: resource yang hilang dari Git tidak pernah dihapus dan drift di cluster tidak pernah dikoreksi, sehingga Git bukan lagi source of truth yang sebenarnya.
- **Argo Rollouts** — deployment strategy advanced (Blue/Green & Canary) untuk production. ArgoCD sendiri hanya melakukan deploy; traffic split, step progression, dan metrics analysis adalah domain **Argo Rollouts** (`Rollout` CRD + `AnalysisTemplate`). Blue/Green direkomendasikan untuk adopsi awal (sederhana dan robust), transisi ke Canary setelah metrics & observability stabil. Untuk canary 5% → 25% → 100% (lihat §19.3), gunakan `setWeight` + `pause` + `analysis` steps dengan metrics dari Prometheus/ACR.
- **ArgoCD Image Updater** — mekanisme otomatis untuk promote image digest antar environment via Git write-back
- Drift detection aktif — ArgoCD alert dan auto-sync jika terjadi drift dari Git (dengan approval gate untuk production)
- App-of-Apps pattern untuk manajemen multi-namespace yang terstandardisasi
- **ApplicationSet** untuk generate Application per namespace (termasuk preview environment `payu-dev-*`) secara otomatis — **target arsitektur**.
- **Live sandbox2214 (2026-12-28):** 0 PayU `Application`/`ApplicationSet` di `openshift-gitops`; deployment 5 env memakai direct overlay apply (`oc apply -k`). Argo Rollouts (`Rollout` CRD) menjalankan 30 workload prod, **30/30 Healthy**; ArgoCD Image Updater belum aktif. Pipeline run dieksekusi dari manifest `pipeline-runs/`; EventListener webhook tidak ada, meskipun drift `TriggerTemplate` `payu-build-template` + `TriggerBinding` `payu-build-binding` masih ada di live (tidak dikelola kustomization).
- **Tekton Chains** — aktif di sandbox2214: menghasilkan provenance in-toto TaskRun/PipelineRun, disimpan di OCI registry, dan transparansi ke **RHTAS Rekor** (`transparency.url: http://rekor-server.trusted-artifact-signer.svc`). Belum mencapai SLSA L3 hermetic.
- **Tekton Results** — aktif dengan retention **365 hari**; backend live PostgreSQL operator-managed (`is_external_db=false`), belum CNPG eksternal; forwarding ke Wazuh belum ada (LokiStack/CLF live untuk log).
- **Migration Path**: Untuk tim yang masih menggunakan Jenkins/GitLab CI, disediakan migration strategy bertahap: (1) Jalankan Tekton pipeline paralel dengan CI lama, (2) Validasi hasil identik, (3) Cutover per-service, (4) Decommission CI lama setelah 30 hari tanpa issue.

#### 4.4.2 Policy-as-Code (Admission Controller)

> ⚠️ **Avoid Overlap (Policy Boundary)**: Pemisahan ruang lingkup WAJIB dilakukan secara mutlak. Gunakan **ACS Admission** KHUSUS sebagai gatekeeper keamanan (verifikasi Cosign signature, blokir container root, CVE threshold). Gunakan **Kyverno** KHUSUS untuk operational/mutasi K8s (otomatis *inject* label, force `ReadOnlyRootFilesystem`, men-generate *default-deny NetworkPolicy*). Jangan menggunakan Kyverno dan ACS bersamaan untuk tumpang tindih rules yang sama demi menjaga performa cluster.

| Tool                 | Tipe          | Bahasa Policy    | Use Case                                                                  | Rekomendasi                                  |
| -------------------- | ------------- | ---------------- | ------------------------------------------------------------------------- | -------------------------------------------- |
| **ACS Admission**    | Berbayar (RH) | GUI + API + YAML | Security policy: image signature, CVE threshold, runtime behavior         | ✅ **Primary** — sudah terintegrasi OCP      |
| **Kyverno**          | Open Source   | YAML/JSON        | Operational policy: auto-add labels, resource limits, namespace lifecycle | ✅ **Komplemen** — mudah ditulis, native K8s |
| **OPA / Gatekeeper** | Open Source   | Rego             | Complex logic policy yang tidak bisa di-handle Kyverno                    | ⚙️ Opsional — untuk advanced use case        |

> **Live sandbox2214 (2026-12-28):** Kyverno 8 pod controller Running; **10 ClusterPolicy** live: `block-shadow-namespaces`, `disallow-host-namespaces`, `disallow-root-user`, `generate-default-deny-networkpolicy`, `require-approved-registry`, `require-cosign-signature`, `require-hpa`, `require-payu-labels`, `require-resource-limits`, `set-readonly-root-filesystem`. RHACS admissionControl `Enabled/Fail` (admission-control 3/3 Running) dengan policy privileged-container; **SecuredCluster `Available=False` (sensor 0/1) — runtime detection degraded**.

**Policy wajib yang harus diimplementasikan:**

| Policy                     | Tool        | Description                                                    |
| -------------------------- | ----------- | -------------------------------------------------------------- |
| No root container          | ACS/Kyverno | Blokir container dengan `runAsUser: 0` atau `privileged: true` |
| Approved registry only     | ACS         | Blokir image dari registry yang tidak di-allowlist             |
| Image signature required   | ACS         | Blokir image tanpa valid Cosign signature                      |
| Resource requests/limits   | Kyverno     | Wajib definisi CPU/memory request & limit                      |
| ReadOnly root filesystem   | Kyverno     | Set `readOnlyRootFilesystem: true` untuk semua container       |
| No host namespace          | ACS/Kyverno | Blokir `hostNetwork`, `hostPID`, `hostIPC`                     |
| NetworkPolicy default deny | Kyverno     | Auto-generate default-deny NetworkPolicy per namespace         |
| Block shadow namespaces    | Kyverno     | Tolak pembuatan namespace tanpa label `payu.io/managed-by: platform-team` |

> 🧭 **Egress pattern (reconciled 2026-08-01, L-188)**: Kyverno `generate-default-deny-networkpolicy` membuat `default-deny-all` (Ingress+Egress) di namespace berlabel `app.kubernetes.io/part-of: payu`. OVN-Kubernetes di cluster ini tidak meng-enforce fine-grained egress rules (`namespaceSelector`/`ipBlock` + port) secara andal — terbukti DNS vector→Loki (`OPS-2026-08-01-04`) dan VSO API egress (`OPS-2026-08-01-03`) timeout walau NP allow rinci sudah ada, sementara rule `- {}` (allow-all) langsung bekerja. **Pola**: namespace aplikasi PayU pakai egress allow-all (pola `payu-dev`); platform/operator namespace (`openshift-logging`, `vault-secrets-operator`, `payu-drill`) pakai NP dengan egress `- {}` + ingress zero-trust. Jangan klaim "NP benar" tanpa bukti test egress nyata.

> 🛡️ **Pencegahan Rogue Namespace**: Terapkan Validating Webhook (Kyverno) untuk menolak pembuatan namespace apa pun yang tidak sesuai dengan pola (`payu-dev-*`, `payu-*`) atau dibuat oleh entitas tanpa otorisasi. Hanya izinkan namespace dengan label `payu.io/managed-by: platform-team`.

---

### 4.5 Stage 5 — Runtime Security

**OWASP Coverage:** A04 (Crypto via mTLS) · A07 (Auth via RBAC) · A09 (Logging & Alerting via RHACS/Wazuh) · Zero-trust enforcement

#### 4.5.1 Cloud Workload Protection Platform (CWPP)

> ⚠️ **OVN-Kubernetes & Kernel Conflict Avoidance**: Karena Red Hat OpenShift 4.22 secara default menggunakan **OVN-Kubernetes**, fungsionalitas Tetragon berpotensi rentan bentrokan tanpa Cilium. Runtime security dihandle oleh **RHACS SecuredCluster** (eBPF-based Collector) yang native terintegrasi dengan OpenShift; **live 2026-12-28: deployment sensor 0/1 (readiness timeout), runtime detection degraded sampai sensor pulih**.

> ⚠️ **RHCOS Immutable OS**: Red Hat Enterprise Linux CoreOS (RHCOS) yang digunakan oleh OpenShift 4.22+ adalah immutable operating system dengan read-only filesystem (kecuali `/var` dan `/etc`). Ini secara signifikan mengurangi attack surface di node level, sehingga syscall-level monitoring tambahan menjadi less critical.

| Tool                  | Tipe          | Deteksi                                               | Integrasi                      | Rekomendasi                                                    |
| --------------------- | ------------- | ----------------------------------------------------- | ------------------------------ | -------------------------------------------------------------- |
| **ACS / StackRox**    | Berbayar (RH) | Policy, CVE, runtime behavior, compliance, eBPF syscall | OCP native operator            | ✅ **Deployed** — primary admission enforcement (admission-control 3/3); runtime detection sensor SecuredCluster 0/1 degraded |

#### 4.5.2 Service Mesh & mTLS

> **Status historis (cluster `payu-drrpz`, 2026-10-21 s/d 2026-12-09) — BUKAN status live sandbox147**: OpenShift Service Mesh **3.4** via **Sail Operator**
> (`servicemeshoperator3.v3.4.3`) **sudah terpasang dan jalan di `payu-dev`** (cluster `payu-drrpz`, OCP 4.22.18).
> Control plane dibuat lewat CRD `sailoperator.io/v1` — `Istio` CR `default` di `istio-system`
> (`spec.version: v1.30.5`, `profile: default`, `updateStrategy: InPlace`) dan `IstioCNI` CR `default` di
> `istio-cni`; **CRD Maistra 2.x (`ServiceMeshControlPlane`/`ServiceMeshMemberRoll`) tidak ada lagi**.
> `istiod` sukses roll out, `istio-cni-node` DaemonSet **4/4** ready, status kedua CR **Healthy**,
> `oc apply --dry-run=server -k infrastructure/platform/mesh/base` → 4 resource `unchanged` (tanpa drift).
> **24 service app-tier sudah di-mesh** di `payu-dev` via opt-in per deployment (label
> `sidecar.istio.io/inject: "true"` di pod template) — 5 simulator eksternal + `web-app` sengaja tidak di-mesh
> (injection namespace-wide akan merusak pod CNPG/Strimzi/DataGrid/Keycloak).
> **Dev PERMISSIVE by design** (NetworkPolicy tetap yang membawa ingress/egress dev), tetapi auto-mTLS Istio
> **tetap** menaikkan traffic mesh-to-mesh ke **mutual TLS** — terbukti pada
> `istio_requests_total{connection_security_policy="mutual_tls"}` (23 `mutual_tls` + 2 `none` dari sumber
> non-mesh: probe kubelet + OpenShift router). **STRICT mTLS + `AuthorizationPolicy` dari `payu-uat` ke atas**
> belum dieksekusi di env tsb (env sit/uat/preprod/prod belum di-bootstrap).
> **Tidak ada Istio ingress gateway yang memiliki domain di dev** — trafik eksternal dilayani OpenShift shared
> router. ~~**Kiali belum di-deploy** (service graph dari UI belum tersedia; metrik tetap
> ada via Prometheus).~~ **Kini sudah live** untuk `payu-dev` — lihat update kedua di bawah.
> Referensi: [ADR-0072](../adr/0072-openshift-service-mesh-3-4-sail-operator-dev-rollout.md).
>
> **Update 2026-10-21**: dev **kini punya** satu Istio ingress gateway di `payu-mesh-gateway` (Gateway API
> `Gateway` + `HTTPRoute`, Service `ClusterIP`) sebagai **backend** di belakang OpenShift shared router pada domain
> shared `apps.fajjjar.my.id` (`https://api-dev.apps.fajjjar.my.id/api/v1/*`); TLS tetap diterminasi router
> (`shared-ingress-cert`, wildcard `*.apps.fajjjar.my.id`), mTLS mesh di hop gateway → `gateway-service` terbukti
> `connection_security_policy="mutual_tls"`. Gateway **tidak memiliki domain** dan **bukan** edge publik prod
> (prod tetap APIcast-only). Referensi:
> [ADR-0073](../adr/0073-istio-ingress-gateway-and-shared-domain-ownership.md).
>
> **Update 2026-10-21 (policy mesh per env + console + telemetry)**: posture mTLS **per environment** kini ada
> di repo sebagai `infrastructure/platform/mesh/overlays/<env>/` — `payu-dev` + `payu-sit` **PERMISSIVE**
> (`PeerAuthentication` `permissive-mtls`), `payu-uat` + `payu-preprod` **STRICT** (`PeerAuthentication`
> `strict-mtls`), `payu` (prod) **STRICT** repo-only — namespace `payu` ada di cluster tapi **belum** carries
> workload prod, jadi overlay prod ikut bagian **promosi prod**, belum di-apply. Semua objek **namespace-scoped**,
> **tanpa selector**, dan **tidak ada** `PeerAuthentication` mesh-wide (root namespace `istio-system`) — objek
> STRICT di root namespace akan mengikat namespace dev/sit/uat di cluster yang sama. Bukti live:
> `oc get peerauthentication -A` = **tepat 4 objek** (`payu-dev/permissive-mtls` PERMISSIVE,
> `payu-sit/permissive-mtls` PERMISSIVE, `payu-uat/strict-mtls` STRICT, `payu-preprod/strict-mtls` STRICT), nol
> di `istio-system`, nol di `payu`; dev terbukti tak terganggu (`connection_security_policy="mutual_tls"` tetap
> 134/489 di sidecar `account-service`, istiod tetap Healthy, `./scripts/verify-overlay-drift.sh payu-dev` ->
> `OK: no overlay drift in payu-dev`, 0 pod non-Running, namespace sit/uat tanpa event warning).
>
> **Update 2026-12-09 (cluster OCP 5.0.4 baru, bootstrap penuh)**: posture dev kini **STRICT**
> (mengubah status PERMISSIVE 2026-10-21 di atas) — `strict-mtls` namespace-scoped + exception
> PERMISSIVE port 8080 untuk `web-app`/`analytics-service` (Route langsung, router tanpa identitas
> SPIFFE) + `AuthorizationPolicy` deny-by-default (`deny-all`, `allow-mesh-and-gateway`,
> `allow-direct-routes`). Control plane SM 3.4 (Sail `Istio` v1.30.5) `Healthy`, CNI DS 8/8,
> **25 pod native-sidecar** (injection per-deployment; 5 simulator + pod data sengaja non-mesh,
> auto-passthrough). Bukti perilaku: meshed→meshed 200, plaintext non-mesh→meshed STRICT ditolak
> (reset), meshed→endpoint plain (Keycloak) 200, web route 200, OIDC token 200. SIT tetap
> PERMISSIVE (repo). Prosedur operasional lengkap: `docs/operations/SERVICE_MESH_MTLS_RUNBOOK.md`.
> **Kiali console live untuk `payu-dev`** — `Kiali` CR `payu-kiali` + `OSSMConsole` CR `payu-ossmconsole`
> (keduanya `kiali.io/v1alpha1` di `istio-system`) + ClusterRoleBinding `payu-kiali-monitoring-view` (SA
> `kiali-service-account` -> ClusterRole `cluster-monitoring-view`); Route `kiali` ->
> `kiali-istio-system.apps.payu.ocp.fajjjar.my.id` Admitted=True; plugin console OpenShift "OpenShift Service Mesh
> Console" terdaftar. **Dua CR wajib** — CRD `OSSMConsole` tidak punya field auth/Prometheus/namespace (itu ada di CR
> `Kiali`), jadi console saja akan terpasang tanpa integrasi Kiali dan tanpa service graph. Auth `openshift`;
> Prometheus `https://thanos-querier.openshift-monitoring.svc:9091` (`auth.type: bearer`,
> `use_kiali_token: true`) karena endpoint `prometheus-operated:9090` diblok NetworkPolicy `openshift-monitoring`;
> scope `payu-dev` saja (`deployment.cluster_wide_access: false` + `discovery_selectors`).
> **Scrape telemetry mesh live** — `infrastructure/platform/mesh/telemetry/` (namespace `payu-mesh-telemetry` berlabel
> `openshift.io/cluster-monitoring: "true"`), ServiceMonitor `payu-mesh-sidecars` + `payu-mesh-istiod`, RBAC read-only
> namespaced untuk SA `system:serviceaccount:openshift-monitoring:prometheus-k8s` (services/endpoints/pods/
> endpointslices di `payu-dev` + `istio-system`), dan NetworkPolicy di `payu-dev` yang membuka ingress 15090 dari
> `openshift-monitoring`. Mekanismenya **cluster Prometheus** (`openshift-monitoring/k8s`, lewat
> `serviceMonitorNamespaceSelector = openshift.io/cluster-monitoring=true`) — cluster ini tidak punya
> user-workload Prometheus, dan Kiali dikunci ke thanos-querier -> cluster Prometheus, jadi metrik yang di-scrape di
> tempat lain tak akan pernah sampai ke graph. Bukti before/after: `istio_requests_total` dan
> `envoy_cluster_upstream_cx_total` kosong (`{"result":[]}`), sekarang `count(istio_requests_total)` = **72**,
> `count(istio_requests_total{connection_security_policy="mutual_tls"})` = **25**,
> `count(envoy_cluster_upstream_cx_total)` = **24**, **25** scrape target up (24 sidecar + istiod di 15014), dan
> service graph Kiali dari **0 node / 0 edge** -> **31 node / 70 edge**.
>
> **Status live sandbox147 (2026-12-18) — ERRATA**: seluruh klaim "live" mesh Sail/SM3 di §4.5.2 (control plane `Istio`/`IstioCNI` `sailoperator.io/v1`, 24/25 pod native-sidecar, PeerAuthentication/AuthorizationPolicy di `payu-dev`, Kiali/telemetry service graph) adalah snapshot cluster lama, BUKAN status live sandbox147. Live sandbox147 (OCP 4.22.25, read-only `oc`): CRD `sailoperator.io/v1` tidak terpasang; CSV SM2 `servicemeshoperator.v2.6.7` + `kiali-operator.v2.33.3`; SMCP OpenDataHub `data-science-smcp` (`istio-system`, 5/5 ComponentsReady) + SMMR `default` member tunggal `redhat-ods-applications-auth-provider` + `PeerAuthentication default` STRICT di `istio-system`; **0** PeerAuthentication/AuthorizationPolicy di `payu-*`, **0** pod `payu-*` memakai sidecar `istio-proxy`, manifest `infrastructure/platform/mesh` belum di-apply. Postur STRICT/AuthorizationPolicy tetap target normatif (ADR-0072/0073) dan gap dilacak di `GATEWAY_ARCH.md`/`TODOS.md`.

> **Status live sandbox2214 (2026-12-28):** OSSM/Istio Sail v1.30.5 — CR `Istio` + `IstioCNI` Healthy di `istio-system`/`istio-cni`; `PeerAuthentication` STRICT di `payu-dev` (`strict-mtls`, dengan exception plaintext route), `payu-uat`, `payu-preprod`, `payu`; `payu-sit` PERMISSIVE; `AuthorizationPolicy` live di `payu` (10), `payu-dev` (3), `payu-mesh-gateway` (1), belum ada di sit/uat/preprod. Pod aplikasi Running (mesh 2/2, non-mesh 1/1; 0 non-ready). Errata sandbox147 di atas dipertahankan sebagai catatan historis cluster tersebut.

- **OpenShift Service Mesh (OSSM/Istio)** — mTLS mandatory antar semua service di `payu-uat` ke atas
- `PeerAuthentication: STRICT` mode di namespace `payu-uat`, `payu-preprod`, `payu`
- `AuthorizationPolicy` — explicit allow-listing, **deny by default** untuk semua ingress/egress
- Circuit breaker, retry policy, dan timeout dikonfigurasi via Istio VirtualService + DestinationRule
- **Observability**: Kiali untuk service graph, Jaeger untuk distributed tracing

#### 4.5.3 Secrets Management

| Tool                                    | Tipe                 | Dynamic Secrets   | Auto-Rotate             | Rekomendasi                                  |
| --------------------------------------- | -------------------- | ----------------- | ----------------------- | -------------------------------------------- |
| **HashiCorp Vault OSS**                 | BSL-1.1 (lihat ⚠️)  | Ya                | Manual config + CronJob | ✅ **Utama** — self-hosted, feature-complete |
| **Vault Secrets Operator (VSO)**        | Open Source (MPL-2.0)| Bridge only       | Via Vault backend       | ✅ **Wajib** — sinkronisasi Vault → K8s Secret, dukung auto-restart workload saat rotate (`rolloutRestartTarget`) |
| **Vault Agent Injector / CSI Provider** | Open Source          | Sidecar/CSI mount | Via Vault               | ⚙️ **Opsional** — hanya untuk use case khusus (secret per-pod ephemeral, non-K8s-Secret) |

> ⚠️ **Vault BSL License Risk Disclaimer**: HashiCorp Vault "OSS" menggunakan **Business Source License 1.1 (BSL-1.1)**, yang **bukan open source** menurut definisi OSI. BSL memiliki restrictions untuk production use oleh organisasi di atas revenue threshold tertentu. Tim legal **wajib** melakukan compliance review sebelum production deployment. **Alternatif truly open source**: Evaluasi **OpenBao** (fork Vault di bawah MPL-2.0, Linux Foundation backed) sebagai drop-in replacement jika BSL compliance menjadi blocker.

- Tidak ada secret yang boleh disimpan sebagai environment variable langsung di pod spec
- Semua secret di-inject via **Vault Secrets Operator (VSO)** dari Vault (`VaultStaticSecret` → K8s Secret), dengan `rolloutRestartTarget` untuk auto-restart workload saat secret di-rotate
- Secret rotation otomatis setiap **30 hari** untuk kredensial database dan API key (via Vault TTL + CronJob)
- **Zero-Downtime Rotation**: Aplikasi backend (Koneksi Pool HikariCP Spring Boot atau Hibernate ORM Quarkus) wajib dikonfigurasi untuk _hot-reload_ agar memuat kredensial baru secara dinamis usai rotasi Vault, tanpa perlu restart pod.
- Audit log Vault di-forward ke Wazuh untuk compliance monitoring

---

### 4.6 Stage 6 — Observability & Compliance

**OWASP Coverage:** A09 (Security Logging and Alerting Failures) — stage paling sering diabaikan namun kritikal

#### 4.6.1 Logging & SIEM

| Tool                    | Tipe        | Use Case                                                   | Rekomendasi                                                  |
| ----------------------- | ----------- | ---------------------------------------------------------- | ------------------------------------------------------------ |
| **LokiStack + Grafana** | Open Source | Log aggregation, cost-effective, OCP native                | ✅ **Utama** untuk K8s application logs                      |
| **Wazuh**               | Open Source | SIEM, XDR, file integrity monitoring, compliance dashboard | ✅ **Wajib** untuk PCI-DSS/NIST reporting & threat detection |

> ⚠️ **Catatan OpenSearch standalone**: Wazuh Indexer **berbasis OpenSearch** — jika Wazuh dipakai sebagai SIEM utama, OpenSearch standalone menjadi **redundan** (duplikasi storage + operasional). Gunakan salah satu: (a) Wazuh Indexer untuk long-term retention SIEM, ATAU (b) OpenSearch standalone jika butuh query engine terpisah dari Wazuh. Jangan deploy dua-duanya tanpa kebutuhan eksplisit.

- **Deployment SIEM**: Wazuh Manager & Indexer akan dikonfigurasi berjalan secara mandiri di dalam klaster OpenShift via Helm, mendukung _isolated lab scalability_. 
- **Rule Management**: Demi efisiensi tim dalam operasional policy (Wazuh, ACS), platform memprioritaskan hanya menggunakan rule *native/predefined Red Hat*. Apabila *ruleset Red Hat* tidak relevan/tersedia, maka opsi fallback adalah _default rule template_ bawaan komunitas *open-source* (OSS). Pendekatan *highly customized toolsets* akan dihindari sejauh mungkin.
- Semua audit log (`kubectl exec`, API server, policy violation, admission reject) harus dikirim ke Wazuh
- Log retention minimum **12 bulan** untuk compliance PCI-DSS dan Bank Indonesia
- Alert wajib dikonfigurasi untuk: privilege escalation, policy violation, CVE kritis baru, anomali runtime behavior

#### 4.6.2 Monitoring & Alerting

- **Prometheus + Alertmanager** — built-in OCP, wajib untuk metrics platform dan application SLO
- **Grafana** — dashboard security posture, pipeline health, namespace resource usage, chaos experiment result
- Custom alert: SLO breach, error rate > 5%, latency P99 > 2s, ACS policy violation, RHACS runtime detection alert
- **k6 + Grafana** — performance metrics dashboard untuk capacity planning

#### 4.6.3 Continuous Compliance

- **ComplianceOperator** — scan CIS Kubernetes Benchmark dan NIST SP 800-53 secara terjadwal; hasil di-forward ke Wazuh
- **ACS Compliance** — dashboard compliance per namespace dengan remediation guidance
- **OpenSCAP** — scan OS-level compliance di node OpenShift
- **Wazuh Compliance Module** — built-in dashboard untuk PCI-DSS v4.0, ISO 27001, NIST 800-53
- Report compliance digenerate otomatis mingguan dan dikirim ke CISO + Security Team

#### 4.6.4 Pipeline Observability

- **Pipeline Metrics**: Pantau durasi eksekusi, tingkat keberhasilan/kegagalan, dan *Mean Time to Recovery* (MTTR) pipeline secara real-time. Gunakan Grafana dashboard khusus yang mengambil metrik dari `PipelineRun` Tekton.
- **Pipeline Audit Log**: Forward seluruh log akses dan eksekusi dari Tekton serta ArgoCD (meliputi siapa yang memicu build/sync, perubahan apa yang terjadi) ke Wazuh atau Loki. Ini esensial untuk keperluan forensik, investigasi anomali, dan kepatuhan audit.

---

## 5. OWASP Top 10 & API Security Compliance Matrix

### 5.1 OWASP Web Top 10 2025

| OWASP ID | Kategori                                 | Stage Mitigasi  | Tool Utama                                                               | Status    |
| -------- | ---------------------------------------- | --------------- | ------------------------------------------------------------------------ | --------- |
| A01:2025 | Broken Access Control                    | Stage 3 + 4 + 5 | ZAP + Kyverno + ACS RBAC + OSSM AuthPolicy                               | **Wajib** |
| A02:2025 | Security Misconfiguration                | Stage 1 + 4 + 6 | Semgrep + Kyverno + ComplianceOperator + Wazuh FIM                       | **Wajib** |
| A03:2025 | Software Supply Chain Failures           | Stage 1 + 2     | Grype + Trivy + Syft SBOM + Renovate Bot                                 | **Wajib** |
| A04:2025 | Cryptographic Failures                   | Stage 2 + 5     | Cosign + Vault + mTLS OSSM + TLS 1.3 enforcement                         | **Wajib** |
| A05:2025 | Injection                                | Stage 1 + 3     | Semgrep + SonarQube + ZAP DAST + parameterized query enforcement         | **Wajib** |
| A06:2025 | Insecure Design                          | Stage 1 + 2     | Threat model template + distroless base + secure coding guideline        | **Wajib** |
| A07:2025 | Authentication Failures                  | Stage 3 + 5     | Schemathesis + mTLS + RBAC + MFA enforcement via OAuth                   | **Wajib** |
| A08:2025 | Software or Data Integrity Failures      | Stage 1 + 2 + 4 | Signed commit + Cosign + Admission controller + SBOM attestation         | **Wajib** |
| A09:2025 | Security Logging and Alerting Failures   | Stage 6         | Loki + Wazuh + RHACS + SIEM correlation rules                            | **Wajib** |
| A10:2025 | Mishandling of Exceptional Conditions    | Stage 1 + 3     | Semgrep + SonarQube + ZAP DAST error detection                           | **Wajib** |

### 5.2 OWASP API Security Top 10 2023 _(Payu: API-Heavy Platform)_

| API ID     | Kategori                                        | Stage Mitigasi  | Tool Utama                                                            | Status    |
| ---------- | ----------------------------------------------- | --------------- | --------------------------------------------------------------------- | --------- |
| API1:2023  | Broken Object Level Authorization               | Stage 3 + 5     | Schemathesis fuzzing + OSSM AuthorizationPolicy + ZAP auth test       | **Wajib** |
| API2:2023  | Broken Authentication                           | Stage 3 + 5     | OAuth2/OIDC enforcement + mTLS + rate limiting via Istio              | **Wajib** |
| API3:2023  | Broken Object Property Level Authorization      | Stage 3         | Schemathesis + custom ZAP script + API schema validation              | **Wajib** |
| API4:2023  | Unrestricted Resource Consumption               | Stage 3 + 4     | Rate limiting + resource quota + k6 load test gate                    | **Wajib** |
| API5:2023  | Broken Function Level Authorization             | Stage 3 + 5     | RBAC + OSSM AuthorizationPolicy + ZAP authz test                      | **Wajib** |
| API6:2023  | Unrestricted Access to Sensitive Business Flows | Stage 3 + 4     | Business logic test + anomaly detection via Wazuh                     | **Wajib** |
| API7:2023  | Server Side Request Forgery                     | Stage 3 + 5     | ZAP SSRF test + NetworkPolicy egress control + OSSM                   | **Wajib** |
| API8:2023  | Security Misconfiguration                       | Stage 1 + 4 + 6 | Semgrep + Kyverno + ComplianceOperator                                | **Wajib** |
| API9:2023  | Improper Inventory Management                   | Stage 1 + 2     | SBOM (Syft) + SCA (Grype) + API versioning policy                     | **Wajib** |
| API10:2023 | Unsafe Consumption of APIs                      | Stage 1 + 2     | SCA for external API client + schema validation + timeout enforcement | **Wajib** |

---

## 6. Tool Stack — 100% Open Source

### 6.1 SAST & Code Quality

| Tool                       | Lisensi                  | Bahasa      | False Positive | Verdict                                              |
| -------------------------- | ------------------------ | ----------- | -------------- | ---------------------------------------------------- |
| **Semgrep OSS**            | Open Source (LGPL-2.1)   | 30+         | Rendah         | ✅ Rekomendasi utama — rule-based, fast, easy custom |
| **SonarQube CE**           | Open Source (LGPL-3.0)   | 27+         | Sedang         | ✅ Komplemen — quality gate + tech debt tracking     |
| **Bandit**                 | Open Source (Apache-2.0) | Python only | Rendah         | ✅ Wajib untuk service Python                        |
| **Gosec**                  | Open Source (Apache-2.0) | Go only     | Rendah         | ✅ Wajib untuk service Go                            |
| **SpotBugs + FindSecBugs** | Open Source (LGPL)       | Java/Kotlin | Sedang         | ✅ Wajib untuk service Java                          |

### 6.2 DAST & API Security

| Tool             | Lisensi                  | Mode                              | API Support                | Verdict                                                           |
| ---------------- | ------------------------ | --------------------------------- | -------------------------- | ----------------------------------------------------------------- |
| **OWASP ZAP**    | Open Source (Apache-2.0) | Active + Passive scan             | REST/GraphQL/gRPC          | ✅ Rekomendasi utama — mature, extensible                         |
| **Nuclei**       | Open Source (MIT)        | Template-based vulnerability scan | HTTP/REST/gRPC             | ✅ Komplemen — fast scanning for known CVE/misconfig              |
| **Schemathesis** | Open Source (MIT)        | Schema-based API fuzzing          | OpenAPI 3.x, GraphQL       | ✅ Wajib untuk API-heavy services — automatic edge-case discovery |
| **Dredd**        | Open Source (BSD-3)      | Contract testing                  | OpenAPI 2/3, API Blueprint | ✅ Wajib — ensure spec-implementation consistency                 |

### 6.3 Container & Runtime Security

| Tool                  | Lisensi                            | Scope                           | OCP Integration                 | Verdict                                                   |
| --------------------- | ---------------------------------- | ------------------------------- | ------------------------------- | --------------------------------------------------------- |
| **Trivy**             | Open Source (Apache-2.0)           | Image + IaC + SBOM + secret     | Tekton task, registry webhook   | ✅ Wajib di pipeline — all-in-one scanner                 |
| **Grype**             | Open Source (Apache-2.0)           | CVE + SBOM matching             | CLI + CI/CD, Anchore compatible | ✅ Komplemen — deep SBOM analysis                         |
| **Falco**             | Open Source (Apache-2.0)           | Syscall-level runtime detection | DaemonSet + Prometheus          | ⚠️ Skipped — RHCOS + RHACS sudah cukup; bisa add later jika gap specific |
| **ACS / StackRox (RHACS)** | Berbayar (RH, included in OCP sub) | Full lifecycle + compliance | OCP native operator             | ✅ Live — Central/SecuredCluster v5.0.2, admission Enabled/Fail, SecuredCluster sensor 0/1 degraded, 3 Tekton tasks |
| **RHTAS (Securesign)** | Red Hat (RH)                      | Rekor + TUF + TSA + Fulcio + CTLog + Trillian | OCP operator (`trusted-artifact-signer`) | ✅ Live `Ready` — Rekor/TSA/TUF dipakai `cosign-sign` dan Chains provenance |

### 6.4 Policy & GitOps

| Tool                       | Lisensi                  | Bahasa Policy       | Use Case                                               | Verdict                               |
| -------------------------- | ------------------------ | ------------------- | ------------------------------------------------------ | ------------------------------------- |
| **Kyverno**                | Open Source (Apache-2.0) | YAML/JSON           | Operational K8s policy (auto-label, quota, lifecycle)  | ✅ Utama — native K8s, mudah ditulis  |
| **OPA / Gatekeeper**       | Open Source (Apache-2.0) | Rego                | Complex logic policy yang tidak bisa di-handle Kyverno | ⚙️ Opsional — untuk advanced use case |
| **ArgoCD + Image Updater** | Open Source (Apache-2.0) | YAML/Helm/Kustomize | GitOps deployment + image digest promotion             | ✅ Wajib — single source of truth     |

### 6.5 Secrets Management

> ⚠️ **Vault BSL License Risk Disclaimer**: HashiCorp Vault "OSS" menggunakan **Business Source License 1.1 (BSL-1.1)**, yang **bukan open source** menurut definisi OSI. BSL memiliki restrictions untuk production use oleh organisasi di atas revenue threshold tertentu. Tim legal **wajib** melakukan compliance review sebelum production deployment. Jika ini menjadi blocker, **OpenBao** direkomendasikan sebagai drop-in replacement.

| Tool                           | Lisensi                  | Dynamic Secrets   | Auto-Rotate             | Verdict                                              |
| ------------------------------ | ------------------------ | ----------------- | ----------------------- | ---------------------------------------------------- |
| **HashiCorp Vault OSS**        | BSL-1.1 (lihat ⚠️)       | Ya                | Manual config + CronJob | ✅ Utama — tapi wajib legal review BSL compliance    |
| **OpenBao** _(alternatif)_     | MPL-2.0 (truly OSS, LF) | Ya                | Manual config + CronJob | ⚙️ Evaluasi — drop-in replacement jika BSL blocker   |
| **Vault Secrets Operator**     | Open Source (MPL-2.0)    | Bridge only       | Via Vault backend       | ✅ Wajib — sinkronisasi Vault → K8s Secret + auto-restart (`rolloutRestartTarget`) |
| **External Secrets Operator**  | Open Source (Apache-2.0) | Bridge only       | Via backend (Vault/AWS/GCP) | ⚙️ Alternatif — untuk multi-backend (non-Vault) secret source |
| **Vault Agent Injector / CSI** | Open Source              | Sidecar/CSI mount | Via Vault TTL           | ⚙️ Opsional — use case per-pod ephemeral secret     |

### 6.6 Observability & Compliance

| Tool                          | Lisensi                             | Use Case                                            | Verdict                                            |
| ----------------------------- | ----------------------------------- | --------------------------------------------------- | -------------------------------------------------- |
| **LokiStack + Grafana**       | Open Source (AGPL-3.0 / Apache-2.0) | Log aggregation + visualization                     | ✅ Utama — OCP native, cost-effective              |
| **OpenSearch**                | Open Source (Apache-2.0)            | Full-text search + long-term retention              | ✅ Komplemen — powerful dashboard & query          |
| **Wazuh**                     | Open Source (GPL-2.0)               | SIEM, XDR, FIM, compliance dashboard (PCI-DSS/NIST) | ✅ Wajib — game changer untuk compliance reporting |
| **Prometheus + Alertmanager** | Open Source (Apache-2.0)            | Metrics + alerting                                  | ✅ Wajib — built-in OCP                            |
| **ComplianceOperator**        | Open Source (Apache-2.0)            | CIS Benchmark + NIST scan                           | ✅ Wajib — continuous compliance scanning          |

### 6.7 Chaos Engineering

| Tool            | Lisensi                  | Target                                              | OCP-Aware           | Verdict                                                                |
| --------------- | ------------------------ | --------------------------------------------------- | ------------------- | ---------------------------------------------------------------------- |
| **LitmusChaos** | Open Source (Apache-2.0) | App-level chaos (pod, network, disk, CPU)           | Via CRD + Operator  | ✅ Utama di `payu-sit` — mature, CNCF, ChaosHub marketplace            |
| **Kraken**      | Open Source (Apache-2.0) | Infra-level chaos (etcd, API server, node, cluster) | ✅ Native OCP-aware | ✅ Utama di `payu-preprod` — Red Hat project, Cerberus integration     |
| **Cerberus**    | Open Source (Apache-2.0) | Cluster health guardian (go/no-go signal)           | ✅ Native OCP       | ✅ Wajib pendamping Kraken — ensure cluster recovery before next chaos |

> ❌ **Chaos Mesh dihapus** untuk menghindari redundansi dengan LitmusChaos (fitur app-level overlap) dan kompleksitas operasional.

---

## 7. Implementation Roadmap

> **Status update 2026-12-28 (live sandbox2214):** non-prod + prod (lab waiver) sudah di-bootstrap; Tekton 1.25 (35 Pipeline (30 per-service + 5 shared)/31 Task), **30/30 per-service PipelineRun sukses end-to-end dengan PVC ODF** (batch `ci-odf-20261228`; RHTAS signing/verify + RHACS scan + ZAP/k6) + 5 pitest nightly = **35/35 PipelineRun Completed, 470/470 TaskRun Succeeded**; Tekton Chains → RHTAS Rekor, Tekton Results 365d, RHACS admission Enabled/Fail tetapi **SecuredCluster sensor 0/1 degraded**, RHTAS Securesign Ready (Rekor max body 32MiB), Kyverno 10 ClusterPolicy, Nexus Maven mirror + shared RWX Trivy cache live, Vault HA 3/3 + VSO 78/78, LokiStack + CLF live, 6 scan CIS/PCI COMPLIANT; **ODF 7 PVC pipeline live (2 shared + 5 source pitest), raw used 64,79GiB/4,32%**; 0 PayU ArgoCD Application/ApplicationSet (direct overlay apply). Detail live ada di blok "Live state sandbox2214" di atas.
>
> **Status historis 2026-08-06 (bukan status live):** SIT & UAT promotion pipeline
> hijau (`payu-deploy-gitops-pipeline`: sync-wait, ZAP, Schemathesis, Litmus
> pod-delete Pass, k6; UAT SUCCEEDED 11m50s). Preprod workloads live
> (31 deployment Synced/Healthy), preprod pipeline diblok `preprod-kraken-gate`
> (chaos runtime — OPS-2026-08-01-05). INFRA-029 audit forwarding live
> (Logging 6.5 + LokiStack S3/KMS + ClusterLogForwarder audit→lokiStack,
> CLF Ready). Tekton Results operator/API/retention agent live with a 365-day
> policy, but the live `TektonResult` still uses the operator-managed PostgreSQL
> (`is_external_db=false`); the CNPG `tekton_results` design is not connected.
> Vault HA + auto-unseal (awskms) + snapshot S3 live. ArgoCD
> appset automated sync (prod sync window). VSO egress anomaly masih open
> (OPS-2026-08-01-03).

### Phase 1 — Foundation (Bulan 1–2) 🟡 PARTIAL

> **Live audit 2026-07-22:** status di roadmap ini berdasarkan resource yang
> benar-benar ada di cluster, bukan keberadaan manifest di repository. Komponen
> yang belum punya dependency production-grade (secret store, durable object
> storage, backup, atau policy enforcement) tetap dianggap belum selesai.

> Priority: wajib diselesaikan sebelum phase berikutnya.

**Pipeline & Security Baseline:**
- [x] 🔵 Deploy 19 OLM operators (Pipelines, GitOps, ACS, ESO, cert-manager, crunchy-postgres, datagrid, AMQ Streams, Service Mesh, Kiali, 3scale, kube-descheduler, RHDH, etc.)
- [x] 🔵 Restructure `infrastructure/` folders: `platform/`, `foundation/`, `workloads/`
- [x] 🔵 Namespace strategy: `payu-dev`, `payu-sit`, `payu-uat`, `payu-preprod`, `payu`, `payu-cicd` dengan labels, quotas, limitranges
- [x] 🔵 Kyverno 10 ClusterPolicies: `disallow-root-user`, `require-resource-limits`, `set-readonly-root-filesystem`, `disallow-host-namespaces`, `require-approved-registry`, `require-cosign-signature`, `generate-default-deny-networkpolicy`, `block-shadow-namespaces`, `require-payu-labels`, `require-hpa`
- [x] 🔵 Vault HA (Raft 3/3 + awskms auto-unseal + TLS + PDB) live; sinkronisasi secret via Vault Secrets Operator (`VaultStaticSecret`/`VaultConnection`/`VaultAuth`, **78/78 Ready** lintas namespace) — pengganti ESO ClusterSecretStore `payu-vault` (INFRA-026). Vault dev mode (inmem) tidak ada di live sandbox2214; hanya `payu-vault` HA 3/3.
- [x] 🔵 Sinkronisasi secret via VSO live di 6 namespace (`payu`, `payu-preprod`, `payu-sit`, `payu-uat`, `payu-api-management`, `payu-cicd`; `VaultStaticSecret` 66 + `VaultConnection`/`VaultAuth` 12 = **78/78 Ready**). **Best practice**: tambahkan `spec.rolloutRestartTarget` pada `VaultStaticSecret` (Deployment/StatefulSet/`argo.Rollout`) agar workload otomatis di-restart saat secret di-rotate — mencegah workload memakai secret lama setelah refresh.
- [x] 🔵 Tekton: 31 Task (Semgrep, Trivy, Grype, Syft, ZAP, Schemathesis, k6, Litmus, Kraken, RHACS, cosign, dll) + 35 Pipeline (30 per-service + 5 shared); EventListener webhook sengaja tidak di-deploy (unauthenticated) — run via manifest PipelineRun; live drift TriggerTemplate/TriggerBinding dicatat di live block
- [ ] 🔵 ArgoCD live: 0 PayU Application/ApplicationSet di `openshift-gitops` (direct overlay apply); klaim historis 3 ApplicationSets + 22 Applications tidak berlaku di sandbox2214. Argo Rollouts tersedia untuk prod.
- [x] 🔵 Kyverno cleanup CronJob image fix: `bitnami/kubectl:1.28.5` → OpenShift internal CLI

**DR & Backup (§9):**
- [x] 🔵 Vault Raft auto-snapshot CronJob (tiap 6 jam) ke S3 bucket terenkripsi (KMS SSE) — restore drill pending (DEVSECOPS-017 DR)
- [x] 🔵 Vault auto-unseal via AWS KMS live
- [ ] 🔵 Dokumentasi DR runbook untuk semua critical components (Vault, ArgoCD, ACS, Wazuh)

**FinOps (§10):**
- [x] 🔵 ResourceQuota + LimitRange di semua namespace
- [x] 🔵 Kyverno policy: reject pod tanpa resource requests/limits

**Network (§13):**
- [x] 🔵 Default-deny NetworkPolicy per namespace (Kyverno auto-generate)
- [x] 🔵 Cross-namespace NetworkPolicy: ESO → Vault, intra-namespace allow

### Phase 2 — Hardening (Bulan 3–4) 🟡 PARTIAL

**Security Scanning & Mesh:**
- [x] 🔵 Deploy RHACS Central + SecuredCluster (stackrox namespace) — Central Available; SecuredCluster Deployed tetapi `Available=False` (sensor 0/1 readiness timeout); admission-control 3/3 Running
- [x] 🔵 Integrasi OWASP ZAP headless + Schemathesis ke Tekton task untuk setiap deploy ke `payu-dev`
  - ZAP baseline scan dijalankan untuk environment `dev` dan `sit` setelah ArgoCD sync wait
  - Schemathesis API fuzzing dijalankan untuk environment `sit` dan `uat` setelah ZAP baseline
  - Pipeline: `payu-deploy-gitops-pipeline` di-update dengan steps `dev-zap-baseline`, `sit-zap-baseline`, `sit-schemathesis`, `uat-schemathesis`
- [x] 🔵 Service Mesh live di `payu-dev` (OSSM 3.4 via Sail Operator, Istio v1.30.5): control plane `Istio` + `IstioCNI` CR Healthy, 24 service app-tier di-mesh (injection opt-in per deployment), mutual TLS mesh-to-mesh terbukti. Manifest lama (Maistra-era) tetap dikuarantin dari jalur apply control plane. STRICT + `AuthorizationPolicy` menyusul dari `payu-uat` ke atas. **Errata 2026-12-18**: klaim live di atas adalah snapshot cluster lama (`payu-drrpz`); sandbox147 belum menerapkan mesh PayU (0 sidecar di `payu-*`; SM2 OpenDataHub `data-science-smcp` saja) — lihat §4.5.2. **Live sandbox2214 (2026-12-28)**: Istio Sail v1.30.5 Healthy, PeerAuthentication STRICT dev/uat/preprod/prod (sit PERMISSIVE) + AuthorizationPolicy live di payu-dev (3)/payu (10)/payu-mesh-gateway (1), belum di sit/uat/preprod.
- [x] 🟡 ComplianceOperator menjalankan profil CIS 1.9 dan PCI-DSS 4.0 mingguan; hasil awal `NON-COMPLIANT` dan remediasi tetap manual.
- [ ] 🟡 Wazuh belum ada di live cluster. Manifest community yang privileged/tidak random-UID-compatible tidak diterapkan.
- [ ] 🔵 Migrasi secret menunggu Vault/secret store production-grade; secret statik tidak dianggap selesai.
- [ ] 🔵 ArgoCD Image Updater belum aktif karena tidak ada live `Application` dan credential Git write-back belum tersedia.

**Notes:**
- ❌ **Falco di-skip** — RHCOS immutable + RHACS SecuredCluster dijadikan runtime detection utama; **catatan live: sensor RHACS 0/1 degraded**, gap runtime detection perlu ditutup saat sensor pulih atau evaluasi ulang Falco.
- ✅ **GitOps server fixed** — `payu-gitops` ArgoCD CR dihapus karena tidak perlu (operator sudah menyediakan `openshift-gitops` instance). `openshift-gitops-server` kembali Running setelah tidak ada config fight antar instance.
- ✅ **LitmusChaos SCCs**: `litmus-portal` (arbitrary UID) untuk portal/auth-server/graphql-server/mongodb; `litmus-chaos` (hostPath, privileged, CAP_NET_ADMIN) untuk chaos agent/runner.
- ⚠️ **Cerberus DNS limitation**: Container tidak bisa resolve `api.payu.ocp.fajjjar.my.id` dari dalam cluster (OVN-Kubernetes DNS behavior). Workaround pending: gunakan internal Kubernetes service API atau deploy Cerberus di node dengan hostNetwork.
- ✅ **Kyverno exclusions**: `chaos-engineering` component di-exclude dari `disallow-root-user` dan `set-readonly-root-filesystem`; `cost-management` di-exclude dari kebijakan yang sama.
- ✅ **Kyverno operator exclusions expanded** — Ditambahkan `matchExpressions` exclusion `app.kubernetes.io/managed-by Exists` di semua Pod-targeting policies. Ini mencegah operator-managed workloads (Infinispan, Strimzi, RHBK, dll.) di-block. Ditambahkan juga label-specific exclusions `app: infinispan-pod` dan `strimzi.io/cluster`.
- ✅ **DataGrid fixed** — `payu-datagrid-0` Running. Root cause: Kyverno `disallow-root-user` memblokir pod operator + ResourceQuota `limits.cpu` tidak cukup. Fixed via operator exclusions + penaikan ResourceQuota `payu-dev`/`payu-sit`.
- ✅ **Keycloak fixed** — `payu-keycloak-0` Running. Root cause triple: (1) `default-deny-all` NetworkPolicy di `payu-dev` memblokir ingress dari `rhbk-operator` ke PostgreSQL, (2) password di `payu-keycloak-db` secret tidak cocok dengan `payu-postgres-credentials`, (3) PostgreSQL 15+ `public` schema permission denied. Fixed via `allow-keycloak-to-postgres` NetworkPolicy + patch secret + `GRANT ALL ON SCHEMA public`.
- ✅ **RHBK GitOps model aligned** — Operator tetap di `rhbk-operator`, sedangkan `Keycloak`/`KeycloakRealmImport` sekarang di-drive via overlay environment (`payu-dev`, `payu-sit`, `payu-uat`, `payu-preprod`, `payu`). URL OIDC internal kembali memakai service satu namespace `payu-keycloak-service:8080`.
- ✅ **RHBK secret sourcing aligned** — `payu-keycloak-admin` dan `payu-keycloak-db` sekarang harus disediakan via ExternalSecret dari Vault, bukan placeholder secret statik di overlay env.
- ✅ **Tekton security gates hardened** — test dan scanner wajib fail-closed; image digest tervalidasi dan dipakai oleh Trivy, RHACS, SBOM, dan signing task. Signing tidak memiliki fallback keyless/non-blocking.
- ✅ **ResourceQuota scaled** — `payu-dev` dan `payu-sit` dinaikkan ke `limits.cpu: 36`, `requests.memory: 20Gi`, `limits.memory: 48Gi`, `persistentvolumeclaims: 30`, `services: 50`, `requests.storage: 200Gi` untuk menampung 23 microservices + platform infrastructure, Keycloak in-namespace, plus rolling update headroom.
- ⚠️ **Build resource contention (historis 2026-08)** — 23 concurrent PipelineRuns menyebabkan `ExceededNodeResources` pada beberapa affinity assistants yang terjadwal di node dengan CPU requests 97-99%. 7 PipelineRuns di-cancel (kyc, analytics, dispute, investment, compliance, backoffice, api-portal) dan akan di-retry setelah node memiliki kapasitas. 16 PipelineRuns lainnya tetap running dan progres baik (sudah mencapai `build-push-image`/`trivy-image-scan`).
- 🔄 **Image builds in progress (historis 2026-08)** — 22 service images sedang di-build via `payu-build-pipeline` dalam mode batch. Beberapa service sudah mencapai trivy-image-scan atau lebih jauh.
- ✅ **Kyverno aktif** — empat controller HA dan sembilan `ClusterPolicy` Ready. Policy yang masih memiliki workload existing noncompliant berada di `Audit`; host namespace tetap `Enforce` sampai remediation selesai.
- ✅ **NetworkPolicy `allow-intra-namespace` diperbaiki** — `podSelector` diubah dari `matchLabels: app.kubernetes.io/part-of=payu` ke `{}` (semua pods di namespace). Ini memperbolehkan service pods mengakses operator-managed infra (PostgreSQL, DataGrid, Kafka) yang tidak memiliki label `app.kubernetes.io/part-of=payu`.
- ✅ **Secret `db-credentials` di-patch** — Password di `db-credentials` diselaraskan dengan `payu-postgres-pguser-payu` agar semua Spring Boot service bisa autentikasi ke PostgreSQL.
- ✅ **Deployment base ditambahkan `tmp` emptyDir volume** — Semua Spring Boot service mengalami `Read-only file system` di `/tmp` karena `readOnlyRootFilesystem: true`. Ditambahkan `emptyDir` volume mount `/tmp` ke semua deployment base.
- ✅ **Overlay kustomization diperbaiki** — Container patch names diselaraskan ke `app` (bukan nama service) untuk menghindari duplicate containers. Ditambahkan missing image tag overrides untuk `dispute-service`, `integration-service`, `product-catalog-service`. Ditambahkan ConfigMap `gateway-config` ke overlay resources.
- ✅ **Service pods status** — **23/23 service + web-app pods `1/1 Running` di `payu-dev`**.
  - Semua Spring Boot service berhasil connect ke PostgreSQL (db-credentials fixed)
  - Semua service dapat mengakses Kafka dan DataGrid setelah NetworkPolicy diperbaiki
  - `gateway-service` di-fix dengan disable Redis health check + readiness ke `/q/health/live`
  - `kyc-service` memory limit dinaikkan ke 2Gi (OOM fix)
  - `wallet-service` startup normal setelah tmp volume available

**Tekton Supply Chain (§4.4.1):**
- [x] 🟡 Aktifkan Tekton Chains untuk SLSA provenance attestation otomatis
  - Tekton Chains terinstall dan dikonfigurasi dengan:
    - `artifacts.pipelinerun.format: in-toto` (SLSA provenance)
    - `artifacts.pipelinerun.storage: oci` (attestation disimpan di OCI registry bersama image)
    - `artifacts.taskrun.format: in-toto`
    - `artifacts.taskrun.storage: oci`
  - Enkripsi etcd AES-GCM selesai; `chains-config` `transparency.enabled=true` + `transparency.url=http://rekor-server.trusted-artifact-signer.svc`. TaskRun `chains-smoke`/`rhacs-m2m-smoke` menyimpan entry di RHTAS Rekor (logIndex 0/6); `cosign-sign` meng-upload signature/attestation ke RHTAS Rekor + timestamp TSA lalu `cosign verify` sukses.
- [x] 🟡 Konfigurasi Tekton Results untuk audit trail (retention 12 bulan)
  - Tekton Results v0.21.0 sudah terinstall dengan watcher + API + retention policy agent (defaultRetention 365d)
  - Retention policy di-patch dari 30 hari ke **365 hari** untuk memenuhi PCI-DSS Requirement 10
  - Retention metadata diset 365 hari dan Route publik dimatikan. Backend live masih PostgreSQL operator-managed (`is_external_db=false`); target HA PostgreSQL CNPG + Vault-backed credential belum terhubung dan tetap wajib sebelum production.

**API Gateway & WAF (§14):**
- [ ] 🟡 Deploy Coraza WAF dengan OWASP CRS v4.x di ingress layer
- [ ] 🔵 Konfigurasi rate limiting (global 1000 req/s per IP) via API Gateway
- [ ] 🔵 Enforce API security headers (HSTS, CSP, X-Frame-Options) di semua response

**Image Registry (§12):**
- [ ] 🟡 Setup registry GC policy (7 hari non-prod, 30 hari prod)
- [ ] 🟡 Konfigurasi Quay.io auto-prune policy

**Incident Response (§18):**
- [ ] 🔵 Definisi severity P1-P4 + escalation path — sosialisasi ke semua tim
- [x] 🔵 Konfigurasi ArgoCD auto-rollback on health check failure (5 min window)
  - CronJob `argocd-auto-rollback-monitor` berjalan setiap 2 menit di `openshift-gitops`
  - Monitor health status semua Application PayU; rollback ke revision sebelumnya jika Degraded dalam 5 menit
- [ ] 🟠 Setup PagerDuty/Opsgenie integration untuk P1/P2 alerting

### Phase 3 — Optimization (Bulan 5–6) 🟡 PARTIAL

**Chaos & Performance:**
- [x] 🔵 Integrasi LitmusChaos di `payu-sit` untuk app-level chaos engineering (CRD-based workflow) ✅
  - Namespace: `litmus`, Route: `litmus.apps.payu.ocp.fajjjar.my.id`
  - Custom SCC: `litmus-portal` (arbitrary UID), `litmus-chaos` (hostPath, privileged, CAP_NET_ADMIN)
- [x] 🟡 Integrasi Kraken + Cerberus di `payu-preprod` untuk infra-level chaos + cluster health validation ⚠️
  - Configs, SA, CRB, SCC (`cerberus-scc`) deployed in `payu-chaos` namespace
  - **Known limitation**: Cerberus requires external API server DNS resolution from inside pod; workaround pending (use NodePort/HostNetwork or external monitoring stack)
  - Kraken Job manifest ready; run manually via `oc create job kraken-run --from=cronjob/kraken-run -n payu-chaos`
- [x] 🔵 Setup k6 load testing sebagai gate sebelum promote ke `payu-uat` (SLO-based) ✅
  - Tekton task `k6-smoke-test-gate` wired into `payu-deploy-gitops-pipeline`
  - Runs conditionally for `sit` and `uat` environments after ArgoCD sync
  - Script: `infrastructure/platform/cicd/tekton/k6-scripts/payu-smoke-test.js`
- [x] 🔵 Implementasi full OWASP Web + API Top 10 test suite di pipeline DAST
  - Tekton Task `zap-full-owasp-suite` dibuat dengan web scan + API scan modes
  - Supports `baseline`, `full`, dan `apis` scan types
  - Covers OWASP Web Top 10 2025 + API Security Top 10 2023
- [x] 🟡 Automated compliance reporting ke CISO (weekly report via Wazuh + ComplianceOperator)
  - PCI-DSS v4.0 Evidence Report digenerate: `docs/compliance/PCI-DSS-v4.0-Evidence-Report.md`
  - Semua 12 requirement PCI-DSS dimapping ke infrastructure controls
- [ ] 🟡 Setup preview environment (`payu-dev-*`) via ArgoCD ApplicationSet + auto-cleanup — belum diaktifkan di sandbox2214 (0 ApplicationSet; smoke: `payu-pr-previews` tidak ada)
  - Live sandbox2214 (2026-12-28): **tidak ada** `ApplicationSet`/`Application` PayU (`payu-pr-previews` tidak ditemukan), tidak ada namespace `payu-dev-pr-*`, dan tidak ada CronJob `preview-env-cleanup`; fitur preview belum diaktifkan.

**Testing Strategy (§19):**
- [ ] 🔵 Pact Broker belum ada di live cluster. Manifest dengan tag `latest` dan password statik tidak diterapkan.
- [x] 🔵 Implementasi smoke test gate per environment sesuai matrix §19.3 ✅ (via k6 gate)
- [x] 🔵 Integrasi contract test sebagai pipeline gate ✅
  - Tekton Task `pact-verify` dibuat untuk Pact Broker verification
  - Task di-integrasikan ke `payu-test-pipeline` setelah unit-tests/python-tests
  - Supports `FAIL_ON_NO_PACTS` parameter untuk enforce contract testing wajib

**PCI-DSS Compliance (§15):**
- [x] 🟡 LokiStack + ClusterLogForwarder (Logging 6.6.4, OBC `payu-loki`) live untuk application/infrastructure/audit log; Wazuh SIEM belum terpasang dan immutable archive/backup log tetap open.
- [x] 🟡 Generate PCI-DSS v4.0 evidence report dari mapping matrix §15 — validasi semua Req 1-12 tercakup
  - Report: `docs/compliance/PCI-DSS-v4.0-Evidence-Report.md`
  - Gap analysis documented dengan remediation plan
- [ ] 🟠 Schedule quarterly pen test di `payu-preprod`

**Data Residency (§16):**
- [ ] 🟠 Validasi semua data storage in-country (PostgreSQL, Vault, Wazuh, LokiStack)
- [ ] 🟠 Implementasi LUKS encryption untuk PersistentVolumes di production
- [ ] 🟠 Konfigurasi Wazuh rule untuk detect data egress ke non-Indonesia IP range

**FinOps (§10):**
- [x] 🟡 OpenCost internal terintegrasi dengan OpenShift Thanos melalui service CA dan projected rotating ServiceAccount token; legacy token Secret, Route publik, dan MCP server tidak digunakan.
- [x] 🟡 Konfigurasi HPA wajib untuk production workload + Kyverno enforcement ✅
  - ClusterPolicy: `require-hpa` (enforce in payu-prod, payu-preprod, payu-uat)
  - Tested: Deployment without HPA blocked; with HPA allowed
- [ ] 🟠 Monthly cost report/dashboard belum tersedia; data OpenCost baru diekspos internal.

**DR Validation (§9):**
- [ ] 🔵 Vault restore drill belum dapat dijalankan karena Vault HA belum tersedia.
- [ ] 🔵 ArgoCD recovery drill belum dapat diklaim karena tidak ada live `Application`.
- [ ] 🟠 Dokumentasi DNS failover procedure untuk standby cluster

### Phase 4 — Continuous Improvement (Bulan 7+) 🔴 NOT PRODUCTION READY

> **Note:** `payu-dev` sehat untuk integrasi, tetapi platform belum production-ready.
> Tidak ada pengecualian berbasis “lab complete” untuk kontrol PCI-DSS, backup,
> secrets, signing, GitOps, SIEM, atau DR.

**Production Readiness Checklist:**
- [x] ✅ Live sandbox2214: `payu-dev` 32 Deployment, `payu-sit` 33, `payu-uat` 33, `payu-preprod` 34, `payu` 30 Rollout + 3 Deployment Healthy
- [x] ✅ Tekton tasks/pipelines, fail-closed Java/Python/Next.js tests, digest-pinned scanner images, digest promotion, SBOM contract
- [x] 🟡 Tekton Chains + RHTAS Rekor/TSA/TUF + `cosign-sign` verify live; key backup/rotation dan SBOM attestation retention belum selesai
- [ ] ❌ ArgoCD Applications/drift reconciliation/Git write-back belum aktif (0 PayU Application; deploy direct overlay apply)
- [x] ✅ Service Mesh live sandbox2214: Istio Sail v1.30.5 Healthy; STRICT `PeerAuthentication` live di dev/uat/preprod/prod (sit PERMISSIVE) + `AuthorizationPolicy` live di `payu` (10), `payu-dev` (3), `payu-mesh-gateway` (1); belum ada di sit/uat/preprod
- [x] ✅ Vault HA 3/3 (Raft, awskms auto-unseal, snapshot S3) + VSO `VaultStaticSecret` live; restore drill Vault PASS
- [ ] ⚠️ RHACS Central Available; SecuredCluster Deployed tetapi `Available=False` (sensor 0/1 readiness timeout); admission fail-closed, privileged policy, dan scoped short-lived CI identity terbukti melalui `roxctl`
- [ ] ❌ Wazuh/SIEM + immutable log archive belum tersedia; LokiStack/Loki OBC + ClusterLogForwarder live
- [x] ✅ NetworkPolicy default-deny + explicit allow per env; OVN-K pattern egress allow-all untuk namespace aplikasi (L-188)
- [x] ✅ ResourceQuota + LimitRange tersedia; 15 node Ready (3 control-plane + 12 worker) di sandbox2214 (OCP 4.22.27)
- [x] 🟡 Restore drill CNPG PITR + Vault DR PASS; restore-tested etcd, ACS, Results, logs, registry backup belum tersedia

**Phase 4 Targets:**

**Ongoing Security & Compliance:**
- [ ] 🔵 Kumpulkan baseline metric dan false-positive rate sebelum tuning policy.
- [ ] 🟡 Jalankan pen test terjadwal; dokumen jadwal bukan bukti eksekusi.
- [ ] 🟠 Buktikan SLSA Level 2 sebelum menargetkan Level 3 hermetic build.
- [ ] 🟠 Jalankan red-team exercise dan simpan evidence; framework bukan bukti eksekusi.
- [ ] 🔵 Review OWASP matrix dan ukur feedback loop dari PipelineRun aktual.

**Brownfield Migration (§17):**
- [ ] 🟠 Tandai migration item `N/A` hanya setelah inventory dan approval terdokumentasi.

**Multi-Cluster (§11) — Target Architecture:**
- [ ] 🟠 Hub-spoke, cluster generator, dan digest mirroring adalah target enterprise; tidak implemented pada single cluster ini.

**DR Maturity:**
- [ ] 🟡 Quarterly DR drill menunggu backup yang valid dan komponen stateful HA.
- [ ] 🟠 Cross-cluster failover dan annual exercise belum dilakukan.

**Air-Gapped Readiness (§12.2):**
- [ ] 🟠 `oc-mirror` dan prosedur disconnected belum diterapkan.


---

## 8. Non-Functional Requirements

### 8.1 Performance

| Metric                                           | Target                         | Rationale                       |
| ------------------------------------------------ | ------------------------------ | ------------------------------- |
| Total pipeline waktu `payu-dev` → `payu-sit`     | < **20 menit**                 | Developer feedback loop         |
| Security scan (SAST + SCA + image scan) overhead | < **5 menit** tambahan         | Parallelization + caching       |
| ACS admission controller response time           | < **2 detik** per pod creation | No deployment bottleneck        |
| Vault secret retrieval latency (P99)             | < **100ms**                    | Application startup performance |
| ArgoCD sync time (app-of-apps)                   | < **3 menit** untuk 50 apps    | Scalable GitOps workflow        |

### 8.2 Availability

| Component         | HA Configuration                                            | Target Uptime |
| ----------------- | ----------------------------------------------------------- | ------------- |
| ArgoCD            | 3 replica + Redis HA + S3 backend                           | **99.9%**     |
| Vault             | HA with Raft consensus, 3 node minimum, cross-AZ            | **99.95%**    |
| Tekton Controller | 2+ replica + persistent volume for task run                 | **99.9%**     |
| ACS Central       | HA mode (included in OCP sub), sensor per node              | **99.95%**    |
| Wazuh Manager     | Cluster mode (1 master + 2 workers) + OpenSearch indexer | **99.9%**     |
| LokiStack         | Distributor + Ingester + Querier HA + S3 storage            | **99.9%**     |

### 8.3 Scalability _(Realistic for Enterprise Mid-Scale)_

| Component                   | Target Capacity             | Notes                                              |
| --------------------------- | --------------------------- | -------------------------------------------------- |
| Pipeline concurrent builds  | **20–50**                   | Horizontal scaling via Tekton task parallelization |
| Vault secret requests       | **1.000 req/s**             | Scalable via Vault cluster + caching layer         |
| Log ingestion (Loki/Wazuh)  | **10.000 eps**              | Scalable via sharding + S3 cold storage            |
| ArgoCD managed applications | **200 apps**                | Via ApplicationSet + cluster sharding if needed    |
| ACS runtime event processing | **5.000 events/s per node** | Via RHACS sensor + Prometheus remote-write batching |

> 📌 **Scalability Principle**: Design for horizontal scaling first. Vertical scaling (bigger nodes) hanya sebagai last resort.

### 8.4 Maintainability

- Semua konfigurasi pipeline (Tekton, ArgoCD, Kyverno, RHACS) disimpan di Git dengan branch protection
- Setiap tool harus memiliki: (1) runbook operasional, (2) alert playbook, (3) upgrade procedure
- Upgrade tool harus dapat dilakukan tanpa downtime (rolling update + canary deployment untuk control plane)
- Dokumentasi harus diperbarui otomatis via Git commit hook atau CI job saat konfigurasi berubah
- **Chaos Experiment Catalog**: Semua experiment (Litmus/Kraken) didokumentasikan di Git dengan: tujuan, scope, expected outcome, rollback procedure

---

## 9. Backup & Disaster Recovery 🔵

> 🔴 **P0 — Business Continuity**: Tanpa strategi DR yang jelas, seluruh pipeline dan security posture rentan terhadap data loss dan extended downtime.

### 9.1 RTO/RPO Targets

| Component       | RPO (Data Loss) | RTO (Recovery Time) | Backup Method                          | Recovery Method                        |
| --------------- | --------------- | ------------------- | -------------------------------------- | -------------------------------------- |
| **Vault**       | < 6 jam        | < 15 menit          | Raft auto-snapshot setiap 6 jam ke S3  | Raft restore dari snapshot + auto-unseal |
| **ArgoCD**      | 0 (Git-backed)  | < 10 menit          | Git repo sebagai source of truth       | Re-sync dari Git + Redis cache rebuild |
| **ACS Central** | < 24 jam        | < 30 menit          | Daily backup via ACS backup CronJob    | Restore dari backup + sensor reconnect |
| **Wazuh**       | < 2 jam         | < 30 menit          | Indexer snapshot ke S3 setiap 2 jam    | Restore snapshot + agent re-enrollment |
| **LokiStack**   | < 1 jam         | < 15 menit          | S3 backend (data sudah persisted)      | Redeploy stack, S3 data intact         |
| **Tekton**      | 0 (Git-backed)  | < 10 menit          | Pipeline/Task definitions di Git       | Re-apply dari Git + PV restore         |

### 9.2 Vault DR Strategy

- **Auto-Unseal**: Konfigurasi Vault auto-unseal menggunakan Transit secret engine (self-managed) atau AWS KMS (cloud) untuk menghindari manual unseal saat recovery
- **Raft Snapshot**: Automated Raft snapshot setiap **6 jam** via CronJob (`vault-raft-snapshot`, schedule `0 */6 * * *`), disimpan ke S3 bucket terenkripsi dengan versioning enabled
- **Cross-AZ Replication**: Vault HA cluster di-deploy across minimum 2 Availability Zones
- **DR Drill**: Quarterly DR drill wajib dilakukan — restore Vault dari snapshot di isolated namespace, validasi secret integrity

### 9.3 ArgoCD DR Strategy

- **Git sebagai Source of Truth**: Semua Application/ApplicationSet manifests di Git — recovery = re-apply
- **Redis Cache**: ArgoCD Redis digunakan untuk caching saja, bukan persistent state. Rebuild otomatis saat restart
- **S3 Backend**: ArgoCD repo-server cache ke S3 untuk mempercepat recovery

### 9.4 Cross-Cluster DR 🟠

> _Enterprise target — untuk lab, single cluster dengan Vault snapshot sudah cukup._

- **Cluster Federation**: Jika seluruh OCP cluster fail, recovery plan menggunakan pre-provisioned standby cluster
- **Sealed Secrets Export**: Seluruh SealedSecret/ExternalSecret manifests di Git, Vault data di S3 — recovery independen dari cluster
- **DNS Failover**: Konfigurasi Route53/CoreDNS health check untuk automatic failover ke standby cluster (target: < 5 menit)

---

## 10. Cost Management & FinOps 🟡

### 10.1 Resource Quota & LimitRange

| Namespace        | CPU Request | CPU Limit | Memory Request | Memory Limit | PVC Limit |
| ---------------- | ----------- | --------- | -------------- | ------------ | --------- |
| `payu-dev`       | 8 cores     | 16 cores  | 16 Gi          | 32 Gi        | 100 Gi    |
| `payu-dev-*`     | 2 cores     | 4 cores   | 4 Gi           | 8 Gi         | 20 Gi     |
| `payu-sit`       | 8 cores     | 16 cores  | 16 Gi          | 32 Gi        | 100 Gi    |
| `payu-uat`       | 8 cores     | 12 cores  | 16 Gi          | 24 Gi        | 80 Gi     |
| `payu-preprod`   | 12 cores    | 24 cores  | 24 Gi          | 48 Gi        | 150 Gi    |
| `payu` (prod)    | 24 cores    | 48 cores  | 48 Gi          | 96 Gi        | 500 Gi    |

- **LimitRange**: Default container requests = 100m CPU / 128Mi memory; default limits = 500m / 512Mi
- **Kyverno Enforcement**: Policy wajib menolak pod tanpa resource requests/limits (sudah di Section 4.4.2)

### 10.2 Cost Visibility

- **OpenCost** (atau Kubecost Community): Deploy untuk cost allocation per namespace, per team, per service
- Integrasi dengan Grafana dashboard untuk real-time cost visibility
- Monthly cost report per environment dikirim ke Engineering Lead

### 10.3 Right-Sizing Recommendations

| Tool         | Baseline Resource  | Recommended (Idle/Lab) | Notes                                    |
| ------------ | ------------------ | ---------------------- | ---------------------------------------- |
| **Wazuh**    | 8 CPU / 16Gi       | 4 CPU / 8Gi            | Scale up saat active indexing            |
| **ACS**      | 6 CPU / 12Gi       | 4 CPU / 8Gi            | Sensor per-node overhead ~200m/256Mi     |
| **Vault**    | 2 CPU / 4Gi        | 1 CPU / 2Gi            | Scale berdasarkan req/s                  |
| **ArgoCD**   | 2 CPU / 4Gi        | 1 CPU / 2Gi            | App-of-apps overhead minimal             |
| **LokiStack** | 4 CPU / 8Gi      | 2 CPU / 4Gi            | S3 storage mengurangi in-memory pressure |

### 10.4 HPA/VPA Policies (Kyverno-enforced)

- **HPA**: Wajib untuk semua production workload di `payu` namespace (min 2, max sesuai quota)
- **VPA**: Recommend mode (bukan auto) di `payu-dev` dan `payu-sit` untuk right-sizing guidance
- Kyverno policy: reject Deployment tanpa HPA di production namespace

---

## 11. Multi-Cluster & Federation Strategy 🟠

### 11.1 Hub-Spoke Model

```mermaid
graph TB
    subgraph Hub ["Hub Cluster (Management)"]
        ArgoCD["ArgoCD Central"]
        ACS_C["ACS Central"]
        Vault_P["Vault Primary"]
    end
    subgraph Spoke1 ["Spoke Cluster 1 (Non-Prod)"]
        Dev["payu-dev"]
        SIT["payu-sit"]
        UAT["payu-uat"]
    end
    subgraph Spoke2 ["Spoke Cluster 2 (Prod)"]
        PreProd["payu-preprod"]
        Prod["payu (prod)"]
    end
    ArgoCD --> Spoke1
    ArgoCD --> Spoke2
    ACS_C --> Spoke1
    ACS_C --> Spoke2
    Vault_P --> Spoke1
    Vault_P --> Spoke2
```

> 📌 **Catatan**: Untuk skala lab/personal project, single cluster dengan namespace isolation sudah cukup. Model ini adalah target architecture untuk production enterprise.

### 11.2 ArgoCD Multi-Cluster Management

- **ApplicationSet Cluster Generator**: Generate Application per cluster secara otomatis berdasarkan cluster labels
- **Placement Rules**: Non-prod workloads hanya di Spoke 1, production hanya di Spoke 2
- **Secret Management**: Cluster credentials di-manage via Vault, bukan ArgoCD built-in secret

### 11.3 ACS Multi-Cluster

- ACS Central di Hub cluster, ACS Sensor di setiap Spoke cluster
- Policy enforcement konsisten di semua cluster via centralized policy management
- Compliance dashboard aggregated di ACS Central

### 11.4 Image Promotion Antar Cluster

1. Image build & sign di Hub/Spoke 1 (non-prod registry)
2. Image di-mirror ke prod registry (Spoke 2) via Skopeo + Cosign verify
3. ArgoCD di Spoke 2 hanya pull dari prod registry (registry allowlist policy)

---

## 12. Image Registry Strategy 🟡

### 12.1 Registry Architecture

| Registry          | Purpose                          | Access                   | Retention          |
| ----------------- | -------------------------------- | ------------------------ | ------------------ |
| **Quay.io**       | Primary registry, geo-replicated | All clusters via mirror  | 7 hari (untagged GC) / 90 hari (tagged) |
| **OCP Registry**  | Build cache, ephemeral images    | Within cluster only      | 30 hari            |
| **Prod Registry** | Production-only, signed images   | Spoke 2 only (read-only) | 1 tahun            |

### 12.2 Air-Gapped / Disconnected Environment

> Relevan untuk financial services yang memerlukan network isolation.

- **oc-mirror**: Digunakan untuk mirroring operator catalog dan base images ke internal registry
- **Skopeo**: Mirror application images dari CI registry ke production registry
- **SBOM Mirror**: SBOM artifacts di-mirror bersama image ke internal registry

### 12.3 Garbage Collection Policy

- Non-prod registry: GC setiap **7 hari** untuk untagged manifests
- Prod registry: GC setiap **30 hari** untuk untagged, retain tagged images selama **1 tahun**
- SBOM artifacts: Retain selama image masih ada di registry
- **Quay.io Auto-Prune**: Konfigurasi repository auto-prune policy berdasarkan tag age dan count

---

## 13. Network Segmentation 🔵

### 13.1 East-West Traffic Segmentation

- **OVN-Kubernetes NetworkPolicy**: Default deny ingress/egress per namespace (auto-generated via Kyverno)
- **Per-Service NetworkPolicy**: Explicit allow-listing per service → service communication
- **Service Mesh (OSSM)**: Layer 7 authorization via `AuthorizationPolicy` di `payu-uat` ke atas

### 13.2 Egress Control (PCI-DSS Requirement)

> ⚠️ **Catatan**: `EgressNetworkPolicy` adalah fitur SDN lama OpenShift yang **deprecated** dan **tidak didukung di OVN-Kubernetes** (network plugin default OCP 4.14+). Gunakan pendekatan modern di bawah.

- **NetworkPolicy egress**: Restrict outbound traffic dari production namespace via `policyTypes: [Egress]` + allowlist `to:` rules
- Allowlist hanya untuk: external payment provider API, Bank Indonesia API, DNS resolver
- **Egress Gateway**: Istio egress gateway untuk centralized egress monitoring dan logging (layer 7)
- **Opsional (layer 3/4 strict)**: OpenShift egress router/firewall (e.g. egress router CR atau node-level firewall via `EgressFirewall`/`EgressIP` di OVN-Kubernetes)
- Semua egress traffic di-log ke Wazuh untuk audit trail

### 13.3 DNS Security

- **CoreDNS Policy**: Rewrite/block rules untuk mencegah DNS tunneling (data exfiltration prevention)
- DNS query logging enabled di `payu-preprod` dan `payu` untuk threat detection
- Block DNS resolution ke known malicious domains (threat intelligence feed via Wazuh)

### 13.4 Network Segmentation Matrix

| From \ To      | payu-dev | payu-sit | payu-uat | payu-preprod | payu (prod) | External |
| -------------- | -------- | -------- | -------- | ------------ | ----------- | -------- |
| **payu-dev**   | Allow    | Deny     | Deny     | Deny         | Deny        | Allow*   |
| **payu-sit**   | Deny     | Allow    | Deny     | Deny         | Deny        | Allow*   |
| **payu-uat**   | Deny     | Deny     | Allow    | Deny         | Deny        | Allow*   |
| **payu-preprod** | Deny   | Deny     | Deny     | Allow        | Deny        | Restrict |
| **payu (prod)** | Deny    | Deny     | Deny     | Deny         | Allow       | Restrict |

> \* Allow dengan egress gateway logging. **Restrict** = hanya allowlisted endpoints.

---

## 14. API Gateway & WAF 🟡

### 14.1 API Gateway Layer

| Component              | Tool                        | Purpose                                    |
| ---------------------- | --------------------------- | ------------------------------------------ |
| **Ingress Controller** | OCP Route (HAProxy)         | TLS termination, basic routing             |
| **API Gateway**        | Kong OSS atau KubeGateway   | Rate limiting, auth, API key management    |
| **WAF**                | Coraza (open source WAF)    | OWASP CRS (Core Rule Set) enforcement      |

### 14.2 WAF Configuration

- **OWASP Core Rule Set (CRS)**: Deploy Coraza (atau ModSecurity) sebagai sidecar/reverse proxy di ingress
- Rule set: OWASP CRS v4.x untuk deteksi SQL injection, XSS, SSRF, path traversal
- **Anomaly scoring mode**: Threshold score 5 (paranoia level 1) untuk production
- WAF logs di-forward ke Wazuh untuk SIEM correlation

### 14.3 Rate Limiting & DDoS Protection

- **Global rate limit**: 1000 req/s per IP di edge
- **Per-API rate limit**: Configurable per endpoint via API Gateway policy
- **Circuit breaker**: Istio DestinationRule outlier detection untuk backend protection
- **Slowloris/DDoS**: HAProxy timeout tuning + connection limits di OCP Route

### 14.4 API Security Headers

Semua response dari API Gateway wajib include:
- `X-Content-Type-Options: nosniff`
- `X-Frame-Options: DENY`
- `Strict-Transport-Security: max-age=31536000; includeSubDomains`
- `Content-Security-Policy: default-src 'none'`
- `X-Request-ID` untuk traceability

---

## 15. PCI-DSS v4.0 Compliance Mapping 🟡

> 🟡 **P1 — Audit Readiness**: Explicit mapping antara PCI-DSS v4.0 requirements dan tools/evidence format.

| PCI-DSS Req | Requirement Name                         | Pipeline Stage    | Tool                                     | Evidence Format                              |
| ----------- | ---------------------------------------- | ----------------- | ---------------------------------------- | -------------------------------------------- |
| **Req 1**   | Install/Maintain Network Security        | Stage 4 + 5       | Kyverno NetworkPolicy + OSSM mTLS        | Policy YAML + mTLS cert audit log            |
| **Req 2**   | Apply Secure Configurations              | Stage 1 + 4 + 6   | Semgrep + Kyverno + ComplianceOperator   | Scan report + CIS Benchmark result           |
| **Req 3**   | Protect Stored Account Data              | Stage 5           | Vault encryption + security-starter      | Vault audit log + encryption config          |
| **Req 4**   | Protect Data in Transit                  | Stage 5           | OSSM mTLS STRICT + TLS 1.3              | PeerAuthentication config + cert rotation    |
| **Req 5**   | Protect Against Malicious Software       | Stage 1 + 2       | Trivy + Grype + RHACS runtime           | Image scan report + RHACS alert log          |
| **Req 6**   | Develop/Maintain Secure Systems          | Stage 1 + 2 + 3   | Semgrep SAST + ZAP DAST + Schemathesis  | Pipeline scan report + quality gate result   |
| **Req 7**   | Restrict Access by Need-to-Know          | Stage 4 + 5       | RBAC + OSSM AuthorizationPolicy          | RBAC config + AuthPolicy YAML                |
| **Req 8**   | Identify Users and Auth Access           | Stage 5           | Keycloak + Vault auth + MFA             | Auth audit log + MFA enrollment report       |
| **Req 9**   | Restrict Physical Access                 | N/A (cloud)       | OCP node access control                  | Node SSH audit log + break-glass log         |
| **Req 10**  | Log/Monitor All Access                   | Stage 6           | Wazuh SIEM + LokiStack + Tekton Results | **Signed logs** + SIEM dashboard + retention |
| **Req 11**  | Test Security Regularly                  | Stage 3 + Phase 4 | ZAP + Nuclei + Pen test + LitmusChaos   | Scan report + pen test report + chaos result |
| **Req 12**  | Support Info Security with Policy        | All               | This document + runbooks                 | Policy document + training records           |

> ⚠️ **Log Integrity (Req 10)**: Wazuh FIM saja tidak cukup. Implementasikan **signed audit logs** menggunakan `fluentd-plugin-sigdump` atau vector + Rekor untuk tamper-evident log chain.

---

## 16. Data Residency & Sovereignty 🟠

> 🟡 **P1 — Regulatory Compliance**: Bank Indonesia dan UU PDP mensyaratkan data residency untuk data keuangan dan PII.

### 16.1 Data Classification & Residency

| Data Category            | Classification | Residency Requirement       | Storage Location                 |
| ------------------------ | -------------- | --------------------------- | -------------------------------- |
| Transaction data         | Confidential   | Indonesia only              | PostgreSQL (in-country cluster)  |
| PII (NIK, Phone, Name)  | Restricted     | Indonesia only              | Vault-encrypted, PostgreSQL      |
| Audit logs               | Internal       | Indonesia only (12 bulan)   | Wazuh Indexer + S3 (in-country)  |
| Vault secrets            | Restricted     | Indonesia only              | Vault Raft storage (in-cluster)  |
| Application logs         | Internal       | Indonesia preferred         | LokiStack + S3 (in-country)     |
| SBOM/Attestation         | Public         | No restriction              | OCI Registry (Quay.io)          |

### 16.2 Encryption Key Management

- **Data-at-Rest**: Semua PersistentVolume di-encrypt menggunakan LUKS (Linux Unified Key Setup) atau storage-level encryption
- **Key Escrow**: Encryption keys di-manage oleh Vault, dengan backup key escrow ke HSM (Hardware Security Module) untuk production
- **Key Rotation**: Master encryption key rotate setiap **90 hari**, data encryption key (DEK) rotate setiap **30 hari**

### 16.3 Cross-Border Data Flow

- **Prohibited**: Data transaksi dan PII **tidak boleh** keluar dari Indonesia tanpa explicit consent dan regulatory approval
- **Allowed**: Aggregated analytics data (non-PII) boleh di-proses di cloud region lain untuk ML/AI workload
- **Monitoring**: Wazuh rule untuk detect dan alert jika data egress ke non-Indonesia IP range

---

## 17. Brownfield Adoption Guide 🟠

> 🟢 **P2**: Strategi migrasi bertahap untuk tim yang sudah memiliki existing CI/CD dan secrets management.

### 17.1 Namespace-by-Namespace Migration

```
Phase 1: payu-dev (non-critical, high iteration)
  └─ Deploy Tekton pipeline paralel dengan CI lama
  └─ Migrasi 1-2 service sebagai pilot
  └─ Validasi hasil identik

Phase 2: payu-sit (automated testing)
  └─ Cutover security scanning ke Tekton
  └─ Integrasi Litmus chaos

Phase 3: payu-uat → payu-preprod → payu
  └─ Full cutover dengan approval gates
  └─ Decommission CI lama setelah 30 hari
```

### 17.2 Legacy Secrets Bulk Import

```bash
# Bulk import existing K8s secrets ke Vault
$ vault-migrator import \
  --source=kubernetes \
  --namespace=payu-dev \
  --vault-path=secret/payu/dev \
  --dry-run  # Validate first

# Generate ExternalSecret manifests
$ vault-migrator generate-external-secrets \
  --vault-path=secret/payu/dev \
  --output=gitops/secrets/
```

### 17.3 Strangler Fig Pattern

- Jalankan pipeline baru dan lama secara paralel selama **2 sprint (4 minggu)**
- Bandingkan hasil scan dan deployment outcome
- Cutover per-service, bukan big-bang
- Rollback plan: revert ke CI lama dalam < 1 jam jika pipeline baru gagal

---

## 18. Incident Response Playbook 🔵

### 18.1 Severity Definitions

| Severity | Definition                                              | Response Time | Resolution Target | Escalation                  |
| -------- | ------------------------------------------------------- | ------------- | ----------------- | --------------------------- |
| **P1**   | Production down, data breach, critical CVE exploited    | < 15 menit    | < 1 jam           | CISO + Engineering Lead     |
| **P2**   | Service degraded, high CVE in prod, compliance gap      | < 30 menit    | < 4 jam           | SRE Lead + Security Team    |
| **P3**   | Non-prod issue, medium CVE, pipeline failure            | < 2 jam       | < 24 jam          | On-call engineer            |
| **P4**   | Low-risk finding, improvement suggestion                | Next sprint   | < 1 minggu        | Backlog                     |

### 18.2 Automated Rollback Mechanism

| Trigger                              | Rollback Method                | Auto/Manual | Approval       |
| ------------------------------------ | ------------------------------ | ----------- | -------------- |
| Health check fail within 5 min       | **Argo Rollouts** auto-abort/rollback (analysis step) | Auto        | None           |
| Error rate > 5% for 3 min           | **Argo Rollouts** auto-abort via AnalysisTemplate metrics | Auto        | None           |
| Critical CVE detected in runtime     | ACS enforce → block + rollback | Semi-auto   | SRE confirm    |
| Vault secret compromise             | Vault lease revoke + key rotate | Manual      | CISO sign-off  |
| Chaos experiment causes P1           | Cerberus auto-halt + restore   | Auto        | None           |

> ℹ️ **Catatan**: ArgoCD tidak memiliki auto-rollback native — rollback manual = `argocd app rollback <app> <revision>` atau sync ke revision Git sebelumnya. Auto-rollback berbasis health/error metrics adalah fitur **Argo Rollouts** (`analysis` + `AnalysisTemplate` dengan Prometheus metrics), bukan ArgoCD. Untuk deployment non-Rollout (Deployment biasa), auto-rollback perlu tooling eksternal — PayU mengimplementasikan **CronJob `argocd-auto-rollback-monitor`** (setiap 2 menit, rollback jika Application Degraded dalam 5 menit, lihat §7 Phase 2) sebagai workaround untuk Deployment biasa; workload production baru wajib menggunakan Argo Rollouts.

### 18.3 Communication & ChatOps

- **PagerDuty/Opsgenie**: Integration untuk P1/P2 alerting ke on-call rotation
- **Slack/Teams Bot**: ChatOps untuk approve/reject hotfix deployment
  - `/payu-hotfix deploy <service> <version>` — trigger emergency deployment
  - `/payu-rollback <service>` — trigger ArgoCD rollback
  - `/payu-status` — show cluster health (Cerberus) + pipeline status
- **Post-Incident Review**: Blameless post-mortem dalam 48 jam untuk semua P1/P2 incidents

---

## 19. Testing Strategy 🔵

### 19.1 Testing Pyramid

| Layer                     | Tool                          | Stage          | Gate                                          |
| ------------------------- | ----------------------------- | -------------- | --------------------------------------------- |
| **Unit Tests**            | JUnit/Pytest/Jest             | Stage 1 (CI)   | Coverage ≥ 80% (core), ≥ 60% (non-critical)  |
| **Integration Tests**     | Testcontainers + REST Assured | Stage 3 (SIT)  | All integration points verified               |
| **Contract Tests**        | Pact (consumer-driven)        | Stage 1 + 3    | No contract breaking changes                  |
| **SAST/SCA**              | Semgrep + Grype               | Stage 1 (CI)   | No critical/high findings                     |
| **DAST**                  | ZAP + Schemathesis            | Stage 3 (dev)  | No high/critical findings                     |
| **Performance Tests**     | k6                            | Stage 3 (SIT)  | P95 < 500ms, error < 0.1%, 1000 req/s         |
| **Chaos Tests**           | LitmusChaos + Kraken          | Stage 3 (SIT/PP) | Auto-recovery within SLO                    |
| **Smoke Tests**           | Custom health check suite     | Stage 4 (each) | All endpoints healthy                         |
| **Pen Test**              | Manual + Nuclei               | Phase 4        | No P1/P2 findings                             |

### 19.2 Contract Testing (Pact)

- **Consumer-Driven Contract Testing**: Setiap consumer service define expected API contract
- Pact broker deployed di cluster untuk manage contract versions (publish + verification results)
- **Best practice (Pact docs)**: 
  - Contract test **wajib menggunakan real consumer code** (API client asli), bukan memanggil HTTP langsung ke mock — memastikan logic aplikasi teruji terhadap mock provider response
  - Contract **hanya mencakup data & operasi yang benar-benar dipakai consumer** (minimal contract) — hindari over-constraint provider dengan field yang tidak dipakai
  - Pact untuk **contract testing, bukan functional testing provider** — jangan jadikan pengganti integration/E2E test
- **Bi-Directional Contract Testing (BDCT)**: Provider verify terhadap OpenAPI spec (via PactFlow atau tooling pendukung) + consumer pacts — mengurangi flakiness dan biaya maintenance dibanding CDC murni
- Pipeline gate: PR yang break existing contract **otomatis ditolak**

### 19.3 Smoke Test Gate per Environment

| Environment    | Smoke Test Criteria                                                       | Timeout |
| -------------- | ------------------------------------------------------------------------- | ------- |
| `payu-dev`     | All `/health` endpoints return 200                                        | 2 min   |
| `payu-sit`     | Health + core transaction flow (create → process → complete)              | 5 min   |
| `payu-uat`     | Health + full regression suite (Playwright/Pytest)                        | 15 min  |
| `payu-preprod` | Health + load test baseline (k6 100 req/s for 5 min) + Cerberus healthy  | 10 min  |
| `payu` (prod)  | Health + canary traffic validation (5% → 25% → 100%) via **Argo Rollouts** | 10 min  |

---

## 20. Risiko & Mitigasi

| Risiko                                              | Probabilitas | Dampak | Mitigasi                                                                                                 |
| --------------------------------------------------- | ------------ | ------ | -------------------------------------------------------------------------------------------------------- |
| False positive SAST memblokir pipeline              | Tinggi       | Sedang | Tuning rules per project + allowlist + SLA review 24 jam + developer feedback channel                    |
| Vault downtime memblokir deployment                 | Rendah       | Tinggi | Vault HA + break-glass procedure terdokumentasi + cached secret TTL 5 menit                              |
| Pipeline waktu terlalu lama (> 30 menit)            | Sedang       | Sedang | Parallelisasi scan, caching layer (Trivy/Semgrep), incremental scan untuk PR                             |
| Image signing adoption lambat                       | Sedang       | Tinggi | Policy enforcement bertahap (warn → block) + training tim + dokumentasi jelas                            |
| Chaos experiment menyebabkan outage tidak terduga   | Rendah       | Tinggi | Cerberus go/no-go signal + run di pre-prod dulu + rollback automation + change window                    |
| Compliance gap terdeteksi audit BI                  | Rendah       | Tinggi | ComplianceOperator weekly scan + Wazuh compliance dashboard + proactive remediation sprint               |
| Developer friction (too many gates)                 | Tinggi       | Sedang | DevEx KPI monitoring + feedback loop < 15 menit + pre-commit sebagai recommendation, CI sebagai enforcer |
| Tool overlap/conflict (Kyverno+ACS, runtime tooling) | Sedang       | Sedang | Clear boundary definition + single-owner per policy domain + integration testing di SIT                  |
| **BSL license compliance risk (Vault)**             | Sedang       | Tinggi | Legal review + evaluasi OpenBao sebagai alternatif + monitor BSL change notice                           |
| **Cross-cluster data inconsistency**                | Rendah       | Tinggi | Image digest promotion + Cosign verify di setiap cluster + ArgoCD drift detection                        |

---

## 21. Developer Experience (DevEx)

> 🎯 **Prinsip**: Security tidak boleh mengorbankan developer velocity. Shift-left harus berarti "detect early", bukan "block often".

### 21.1 DevEx KPI

| KPI                                      | Target                                   | Measurement                                                     |
| ---------------------------------------- | ---------------------------------------- | --------------------------------------------------------------- |
| Local dev setup time (new project)       | < **30 menit**                           | Time from `git clone` to first successful local run             |
| Pipeline feedback loop (commit → result) | < **15 menit**                           | P95 latency dari push ke branch hingga pipeline status tersedia |
| False positive rate (SAST/DAST)          | < **5%**                                 | Ratio of blocked PRs that were false alarms                     |
| Pre-commit hook execution time           | < **10 detik**                           | Local execution time for recommended hooks                      |
| Documentation discoverability            | < **3 klik** dari repo README ke runbook | Navigation audit quarterly                                      |

### 21.2 DevEx Enablers

- **Pre-commit hooks bersifat recommended**, bukan blocking. CI pipeline adalah enforcer sesungguhnya.
- **Pipeline as Code**: Semua Tekton Task/Pipeline disimpan di Git; developer bisa preview pipeline config di PR.
- **Local Pipeline Simulation**: `tkn pipeline start --dry-run` atau `act` (GitHub Actions compatible) untuk testing pipeline logic lokal.
- **Security Findings Dashboard**: Grafana dashboard yang menampilkan: (1) open vulnerabilities per service, (2) pipeline success rate, (3) mean time to fix — visible untuk developer.
- **Automated Remediation PR**: Renovate Bot + Dependabot untuk dependency update; Semgrep auto-fix rules untuk common issues.
- **Chaos Experiment Catalog**: Developer bisa trigger LitmusChaos experiment di `payu-sit` via self-service portal (dengan quota & approval) untuk testing resiliensi.

### 21.3 Developer Onboarding

```bash
# Payu Platform Quickstart (target: < 30 menit)
$ git clone https://git.payu.internal/platform-starter
$ cd platform-starter
$ make bootstrap  # Setup local OCP context, Vault auth, ArgoCD access
$ make new-service NAME=my-api LANGUAGE=go  # Scaffold secure service template
$ make pipeline-test  # Run pipeline locally via Tekton CLI
$ make deploy-dev  # Deploy to payu-dev with auto-preview URL
```

Template service sudah include:

- Secure Dockerfile (UBI minimal, non-root user, read-only FS)
- Pre-configured Semgrep + k6 + ZAP tasks
- Vault integration via Vault Secrets Operator (VSO)
- ArgoCD Application manifest ready-to-commit

---

## 22. Version History

| Version | Date       | Author                     | Changes                                                                                         |
| ------- | ---------- | -------------------------- | ----------------------------------------------------------------------------------------------- |
| 1.0.0   | Mar 2026   | Platform Engineering Team  | Initial DevSecOps pipeline architecture document                                                |
| 1.1.0   | Mar 2026   | Platform Engineering Team  | Added chaos engineering strategy (Kraken + Litmus), emergency workflow                          |
| 1.2.0   | Apr 2026   | Platform Engineering Team  | Updated OWASP Top 10 2025, 100% OSS tooling, DevEx KPI, API Security Top 10, PCI-DSS alignment |
| 1.3.0   | Apr 2026   | Platform Engineering Team  | **Major update**: DR strategy, FinOps, multi-cluster, registry, network segmentation, API Gateway/WAF, PCI-DSS v4.0 explicit mapping, data residency, brownfield adoption, incident response, testing strategy, Vault BSL disclaimer, Falco kernel compat, Tekton Chains/Results, RACI matrix, version history |
| 1.4.0   | Aug 2026   | Platform Engineering Team  | **Best-practice alignment (Context7 audit)**: ArgoCD `prune`/`selfHeal` mandatory + Argo Rollouts untuk blue/green & canary prod (bukan ArgoCD native); VSO sebagai jalur secret utama + `rolloutRestartTarget`; Wazuh Indexer (OpenSearch-based) vs OpenSearch standalone — pilih salah satu; Pact best practice (real consumer code, minimal contract, BDCT); auto-rollback diklarifikasi ke Argo Rollouts; `EgressNetworkPolicy` deprecated (OVN-K8s) → NetworkPolicy egress + egress gateway; inkonsistensi Falco di-resolve ke RHACS di semua section |
| 1.5.0   | 2026-12-27 | Platform Engineering Team  | **Live sandbox2214 alignment**: live state block (OCP 4.22.27, workloads 5 env, mesh Sail v1.30.5 STRICT/PERMISSIVE, 35 Pipeline (30 per-service + 5 shared)/31 Task, Tekton Chains→RHTAS Rekor, Tekton Results 365d, cosign keypair+RHTAS TUF/Rekor/TSA+verify, RHACS v5.0.2 admission Enabled/Fail + scan 29/29 HIGH fixable, Kyverno 10 policy, Vault/VSO/Logging/Compliance live, 0 ArgoCD PayU apps, Wazuh/Falco absent); trigger webhook unauthenticated tidak di-deploy; roadmap Phase 1-4 dikoreksi |
| 1.5.1   | 2026-12-27 | Platform Engineering Team  | **Pipeline closure & DevSecOps hardening**: 30/30 per-service PipelineRun sukses end-to-end via manifest (SemVer `1.99.0`), Tekton v1 `taskRunTemplate.serviceAccountName`, Nexus Maven mirror, shared RWX Trivy cache + flock, pytest-asyncio/OpenCV 4.11 headless, semgrep test excludes, RHACS scan timeout 900s, k6 curl/wget probe, RHTAS Rekor max body 32MiB + manifest sync, partner RSA 3072-bit + SNAP-BI idempotency test config, web-app test alignment |
| 1.5.2   | 2026-12-28 | Platform Engineering Team  | **Pipeline PVC migration ke ODF**: seluruh 32 PVC pipeline pindah ke `ocs-storagecluster-ceph-rbd` (30 source 5Gi + m2-cache 20Gi) dan `ocs-storagecluster-cephfs` (trivy-cache 10Gi); 30/30 per-service PipelineRun batch `ci-odf-20261228` sukses (SemVer `1.99.1`), 30/30 signed + cosign verify, 0 failed TaskRun; ODF raw used 116,8/1500GiB (7,8%) `HEALTH_OK`; contract test `test_pipeline_persistent_volumes_use_odf_storage`; retry transient eksternal registry/grype stall (analytics, fx, qris) |
| 1.5.3   | 2026-12-28 | Platform Engineering Team  | **Pipeline source PVC cleanup CronJob**: `cleanup-pipeline-source-pvcs` (harian 02:00, retensi 24h, SA `pipeline`) hanya menghapus PVC source ODF owned PipelineRun terminal; menghapus pod TaskRun terminal yang memegang PVC agar finalizer `pvc-protection` lepas; `m2-cache-shared`/`trivy-cache` protected allowlist; live cleanup membuktikan hanya 2 shared PVC tersisa (UID unchanged); contract test `test_pipeline_source_pvc_cleanup_cronjob_protects_shared_caches` |
| 1.5.4   | 2026-12-28 | Platform Engineering Team  | **Live cluster sync**: 35/35 PipelineRun Completed (30 ODF batch + 5 pitest nightly) & 470/470 TaskRun Succeeded; pipeline PVC live 7 (2 shared + 5 source pitest in 24h retention), ODF raw used 64,35GiB/4,29%, max_avail 403,53GiB; RHACS SecuredCluster sensor 0/1 degraded while admission-control Enabled/Fail remains; EventListener absent but live TriggerTemplate/TriggerBinding drift noted; Keycloak 5/5 CR, CNPG extra DBs, VSO 78/78, AuthorizationPolicy counts corrected |

---

## 23. RACI Matrix

> **R** = Responsible, **A** = Accountable, **C** = Consulted, **I** = Informed

| Activity                           | Platform/SRE | Security | Dev Team | QA   | Engineering Lead | CISO |
| ---------------------------------- | ------------ | -------- | -------- | ---- | ---------------- | ---- |
| Pipeline design & maintenance      | **R/A**      | C        | C        | I    | I                | I    |
| Security tool configuration        | R            | **R/A**  | C        | I    | I                | I    |
| SAST/SCA rule tuning               | C            | **R/A**  | R        | I    | I                | I    |
| Policy-as-code (Kyverno/ACS)       | **R/A**      | R        | C        | I    | I                | I    |
| Vault secrets management           | **R/A**      | R        | C        | I    | I                | C    |
| Chaos experiment design            | R            | C        | R        | **A** | I                | I    |
| Incident response (P1/P2)         | **R**        | R        | C        | I    | **A**            | I    |
| Compliance audit & reporting       | C            | **R/A**  | I        | I    | I                | **A** |
| DR drill execution                 | **R/A**      | C        | I        | I    | I                | I    |
| Cost management & right-sizing     | **R/A**      | I        | C        | I    | I                | I    |
| Production deployment approval     | R            | C        | C        | C    | **A**            | C    |
| Multi-cluster strategy             | **R/A**      | C        | I        | I    | I                | I    |
| Brownfield migration               | **R**        | C        | **R**    | C    | **A**            | I    |

---

## 24. Glosarium

| Istilah               | Definisi                                                                                                                                    |
| --------------------- | ------------------------------------------------------------------------------------------------------------------------------------------- |
| **ACS / StackRox**    | Advanced Cluster Security — platform keamanan container Red Hat yang terintegrasi ke OpenShift (termasuk dalam subscription OCP)            |
| **BSL**               | Business Source License — lisensi dari HashiCorp yang bukan open source menurut definisi OSI; memiliki use restriction                      |
| **Cerberus**          | Cluster health guardian untuk chaos engineering; memberikan sinyal go/no-go apakah OpenShift cluster sudah recover setelah chaos experiment |
| **Coraza**            | Open-source WAF (Web Application Firewall) kompatibel dengan OWASP CRS; alternatif ModSecurity untuk cloud-native                         |
| **CWPP**              | Cloud Workload Protection Platform — kategori tool untuk melindungi workload di cloud dan container runtime                                 |
| **DAST**              | Dynamic Application Security Testing — pengujian keamanan aplikasi saat runtime dengan simulasi attack                                      |
| **GitOps**            | Praktik menggunakan Git sebagai single source of truth untuk state infrastruktur dan deployment; perubahan hanya via merge request          |
| **Kraken**            | Chaos engineering tool khusus OpenShift oleh Red Hat; fokus pada infra/control-plane chaos (etcd, API server, node)                         |
| **LitmusChaos**       | CNCF incubating project untuk chaos engineering Kubernetes-agnostic; fokus pada app-level chaos dengan CRD-based workflow                   |
| **mTLS**              | Mutual TLS — autentikasi dua arah antara client dan server menggunakan sertifikat X.509; mandatory di zero-trust architecture               |
| **OPA**               | Open Policy Agent — policy engine universal untuk Kubernetes dan sistem lainnya menggunakan bahasa Rego                                     |
| **OpenBao**           | Fork open-source dari HashiCorp Vault di bawah MPL-2.0, Linux Foundation backed; drop-in replacement untuk Vault                           |
| **OpenCost**          | Tool open-source untuk cost monitoring dan allocation di Kubernetes; alternatif Kubecost                                                    |
| **Pact**              | Consumer-driven contract testing framework untuk memastikan kompatibilitas API antar microservices                                          |
| **RBAC**              | Role-Based Access Control — mekanisme kontrol akses berdasarkan peran pengguna; di-enforce via Kubernetes + OSSM                            |
| **SAST**              | Static Application Security Testing — analisis keamanan pada kode sumber tanpa eksekusi; shift-left detection                               |
| **SBOM**              | Software Bill of Materials — daftar komponen perangkat lunak yang digunakan oleh aplikasi; format CycloneDX/SPDX                            |
| **Schemathesis**      | Open-source API fuzzing tool berbasis OpenAPI spec; menemukan edge-case, crash, dan broken access control di API                            |
| **SLSA**              | Supply chain Levels for Software Artifacts — framework untuk keamanan supply chain perangkat lunak (Level 1-4)                              |
| **SCA**               | Software Composition Analysis — analisis komponen open source untuk kerentanan, lisensi, dan maintenance status                             |
| **Sigstore / Cosign** | Signing/verifikasi artifact secara transparan; live sandbox2214 memakai keypair + RHTAS TUF/Rekor/TSA (Fulcio keyless tersedia, belum dipakai pipeline) |
| **Tekton Chains**     | Komponen Tekton untuk otomatis menghasilkan SLSA provenance attestation pada setiap pipeline run                                            |
| **Tekton Results**    | Komponen Tekton untuk menyimpan audit trail dan hasil pipeline run secara persisten                                                         |
| **Wazuh**             | Open-source SIEM/XDR platform dengan built-in compliance dashboard untuk PCI-DSS, NIST, ISO 27001                                           |
| **Zero-trust**        | Model keamanan yang tidak mempercayai entitas manapun secara default — verifikasi selalu diperlukan, baik internal maupun eksternal         |

---

## Appendix A: Quick Reference — Policy Snippets

> 📝 **Fallback Note**: Diagram Mermaid di dokumen ini memerlukan renderer yang mendukung Mermaid (GitHub, GitLab, VS Code plugin, dll). Jika environment Anda tidak support Mermaid, lihat deskripsi teks di setiap diagram untuk konteks.

### Kyverno: Default Deny NetworkPolicy Auto-Generate

```yaml
apiVersion: kyverno.io/v1
kind: ClusterPolicy
metadata:
  name: generate-default-deny-networkpolicy
spec:
  rules:
    - name: generate-default-deny
      match:
        any:
          - resources:
              kinds: [Namespace]
              selector:
                matchLabels:
                  payu/environment: "sit,uat,preprod,prod"
      generate:
        apiVersion: networking.k8s.io/v1
        kind: NetworkPolicy
        name: default-deny-all
        namespace: "{{request.object.metadata.name}}"
        data:
          spec:
            podSelector: {}
            policyTypes: [Ingress, Egress]
```

### Cosign: Verify Image Signature in Admission (Kyverno)

```yaml
apiVersion: kyverno.io/v1
kind: ClusterPolicy
metadata:
  name: require-cosign-signature
spec:
  validationFailureAction: enforce
  background: false
  rules:
    - name: verify-image-signature
      match:
        any:
          - resources:
              kinds: [Pod]
      validate:
        message: "Image {{request.object.spec.containers[0].image}} must be signed by Cosign with trusted issuer"
        verifyImages:
          - imageReferences:
              - "*"
            attestors:
              - entries:
                  - keyless:
                      url: https://oauth-openshift.apps.<cluster>.payu.internal
```

### LitmusChaos: Pod Delete Experiment (payu-sit)

```yaml
apiVersion: litmuschaos.io/v1alpha1
kind: ChaosEngine
metadata:
  name: pod-delete-sit
  namespace: payu-sit
spec:
  engineState: "active"
  annotationCheck: "false"
  appinfo:
    appns: "payu-sit"
    applabel: "app=my-service"
    appkind: "deployment"
  chaosServiceAccount: litmus-admin
  experiments:
    - name: pod-delete
      spec:
        components:
          env:
            - name: TOTAL_CHAOS_DURATION
              value: "30"
            - name: CHAOS_INTERVAL
              value: "10"
            - name: FORCE
              value: "true"
        probe:
          - name: "http-probe"
            type: "httpProbe"
            httpProbe/inputs:
              url: "http://my-service.payu-sit.svc/health"
              method: "GET"
              responseTimeout: 5
              interval: 2
              retry: 3
            mode: "Continuous"
            runProperties:
              probeTimeout: 10
              interval: 5
              attempt: 3
```

---

_Dokumen ini bersifat CONFIDENTIAL dan hanya untuk distribusi internal personal project development. Payu Platform Engineering — 2026_
_Versi 1.5.4 — Updated 2026-12-28: sinkronisasi live sandbox2214 (35 PipelineRun/470 TaskRun, ODF 7 PVC & 64,35GiB, cleanup retention, RHACS sensor 0/1 degraded, trigger drift, Keycloak/CNPG/VSO, AuthorizationPolicy)._
