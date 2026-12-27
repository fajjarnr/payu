# Method of Procedure (MOP) - PayU Shared Infrastructure Deployment

> Current operational runbook for deploying PayU infrastructure on Red Hat OpenShift.
> This replaces the obsolete Crunchy/Postgres example guide and uses the current
> Kustomize entrypoints in `infrastructure/`.

Environment-specific execution is split into dedicated runbooks. Use this file
for shared bootstrap, dependency order, common rollback rules, and troubleshooting;
use the matching environment runbook for promotion gates and acceptance criteria.

| Environment | Runbook |
|:---|:---|
| Development | [INFRASTRUCTURE_DEPLOYMENT_DEV.md](INFRASTRUCTURE_DEPLOYMENT_DEV.md) |
| SIT | [INFRASTRUCTURE_DEPLOYMENT_SIT.md](INFRASTRUCTURE_DEPLOYMENT_SIT.md) |
| UAT | [INFRASTRUCTURE_DEPLOYMENT_UAT.md](INFRASTRUCTURE_DEPLOYMENT_UAT.md) |
| Preprod | [INFRASTRUCTURE_DEPLOYMENT_PREPROD.md](INFRASTRUCTURE_DEPLOYMENT_PREPROD.md) |
| Production | [INFRASTRUCTURE_DEPLOYMENT_PROD.md](INFRASTRUCTURE_DEPLOYMENT_PROD.md) |

The environment runbooks are focused, not placeholders: each owns its
environment contract, preflight, gate evidence, abort criteria, and rollback.
Shared commands remain here; an environment gate must never be inferred from a
different environment.

## Document Control

| Field | Value |
|:---|:---|
| Scope | Infrastructure bootstrap, platform services, workload deployment, verification, rollback |
| Target platform | Red Hat OpenShift 4.22+ / 5.0.4 (kontrak target runbook) |
| Current cluster (audit 2026-12-27) | 🟡 OCP 4.22.27 (sandbox2214, domain `apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com`; live bootstrap non-prod + prod 2026-12-26/27); 15 node Ready (3 control-plane + 12 worker; MachineAutoscaler min 3/2/1 max 4; ClusterAutoscaler full config maxNodesTotal 15 / cores 48–240 / memory 256–960 GiB / scaleDown enabled; GPU machineset scaled 0, no dedicated chaos node pool); **bootstrapped non-prod + prod**: `payu-dev` 32/32, `payu-sit` 33/33, `payu-uat` 33/33, `payu-preprod` 35/35 deployment Ready; `payu` (prod) 30/30 Rollout Healthy, Keycloak 3/3, CNPG 3/3 RPO=0/PITR, cache mTLS + RESP `payu-cache-resp` Ready (lab; external managed Redis required real prod), mesh STRICT+Authz; CNPG `payu-database` 3/3 healthy di 5 env; Kafka/AMQ Broker/Keycloak Ready + realm `payu` `Done=True`; Service Mesh 3.4 (Istio/CNI v1.30.5) Healthy + sidecar; Kyverno HA + signed-image enforcement; RHACS Central/SecuredCluster Available + admission Enabled/Fail; APIServer encryption aesgcm + audit WriteRequestBodies; 3scale APIManager `payu-apimanager` Available=True/Preflights=True (CNPG `payu-3scale-system-db` 3/3, Redis Sentinel HA `redis-3scale-ha` 3 pods/3 PVCs master `payu-3scale`, 7 VSO Vault-managed secrets, 5 routes edge/Redirect; lab prod-ready `DEPLOY-010` closed); OAuth HTPasswd provider restored (`htpasswd_provider`, inactivity timeout `10m0s`); FIO v1.6.0/FileIntegrity + CSO v5.0.1 + SPO v1.0.2 installed; VSO v2.0.0 installed; Vault HA 3-node Raft live in `payu-vault` (awskms auto-unseal via CCO CredentialsRequest, S3 SSE-KMS snapshots, DR restore drill PASS 2026-12-26, leader failover tested, file audit enabled); VSO VaultConnection/VaultAuth 5/5 healthy and `redhat-registry-pull` VaultStaticSecret synced; Tekton 1.25 + TAS/Rekor Ready + Chains transparency; compliance suite `cis-compliance` DONE **COMPLIANT** (all 6 scans COMPLIANT, 0 FAIL, 43 MANUAL; all four node scans CIS/PCI COMPLIANT; master audit MachineConfig rolled 3/3, allowedRegistriesForImport + registrySources.allowedRegistries configured with MCP master+worker Updated True; all MachineSets EBS encrypted; Logging 6.6/LokiStack/ClusterLogForwarder audit forwarding Ready; tailored Profile exemptions documented for API audit-log-path scanner false negative + PCI HTPasswd lab waiver); CI registry secret `payu-cicd/redhat-registry-pull` synced from Vault HA KV (`VaultStaticSecret` Healthy/Ready, hash matches cluster pull-secret); RHACS Scanner V4 matcher initialized + registry.redhat.io integration (image-scan smoke Succeeded); 0 PayU ArgoCD Application/ApplicationSet; 3 CRD Litmus chaos (nonprod only; preprod ChaosResult `payu-preprod-chaos-pod-delete` Completed/Pass; 0 chaos resources in prod); `payu` (prod) 30/30 Rollout Healthy, Keycloak 3/3, CNPG 3/3; full prod Playwright 464/464 passed (21.3m); CAB/CISO lab waiver 2026-12-27 (`PROD-READINESS` closed for lab) |
| Last sandbox147 snapshot (historical) | OCP 4.22.25, 8 node Ready, worker MCP `Updated=True 5/5`; `payu-dev` 32/32 deployment Ready (web-app live `1.18.164`, Flyway account v117/wallet v125), Playwright chromium full gate 464/464 passed (13.5m) pada web-app `1.18.163`; `payu-sit`/`payu-uat`/`payu-preprod` bootstrapped 2026-12-18: 33/33 deployment Ready masing-masing, CNPG `payu-database` 3/3 healthy, Keycloak per env, route/gateway/SSO di domain `*.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com`, worker autoscaling aktif (3 MachineAutoscaler + ClusterAutoscaler maxNodesTotal 15); belum ada workload PayU di `payu` (prod); snapshot 2026-12-18, bukan status sandbox2214 |
| Last full bootstrap evidence (historical) | OCP 5.0.4, Kubernetes v1.36.6, 6 Ready nodes (3 control-plane + 3 workers); `payu-dev` bootstrap penuh live (32/32 deployment Ready) — 2026-12-09 |
| Last verified date | 2026-12-27 |
| Primary namespaces | `payu-dev`, `payu-sit`, `payu-uat`, `payu-preprod`, `payu`, and `payu-cicd` |
| Change mode | Live sandbox2214 (2026-12-26/27) non-prod + prod bootstrapped via direct overlay apply (`oc apply -k`); `openshift-gitops` has no ArgoCD Application/ApplicationSet objects (0 PayU ArgoCD Application/ApplicationSet). Historical sandbox147 (2026-12-18) was also bootstrapped by direct overlay apply; GitOps ArgoCD ApplicationSets with automated sync, prune, and self-heal are the target mode after app-of-apps bootstrap; manual `oc apply` only for approved operator/bootstrap resources. Lab waiver 2026-12-27 (user): CAB/CISO approval not required for this lab; real-production approval gates and sync window remain documented below |

### Document ownership and source precedence

1. `architecture/DEVSECOPS_ARCHITECTURE.md` is the architecture and gate
   contract.
2. This file is the shared bootstrap/dependency/rollback MOP.
3. The five environment files are the execution and evidence procedures.
4. Kustomize/Tekton/Argo manifests are the executable source of truth. If docs,
   rendered YAML, and live state disagree, stop and reconcile Git before a
   release. A green pod is never authority over Git.

## Architecture-to-runbook traceability

| Architecture contract | Operational owner |
|:---|:---|
| Namespace matrix and promotion order | Matching `INFRASTRUCTURE_DEPLOYMENT_<ENV>.md` |
| Source/build/image security | Dev runbook + Tekton PipelineRun/TaskRun evidence |
| ZAP, Schemathesis, k6 | SIT/UAT runbooks + deploy pipeline results |
| LitmusChaos | SIT runbook + `chaosengine`/`chaosresult` |
| Kraken/Cerberus | Preprod runbook + `kraken-run`/Cerberus evidence |
| Vault/VSO, mTLS, NetworkPolicy | Shared MOP + each environment preflight |
| Argo prune/self-heal and digest write-back | Shared MOP + SIT/UAT/preprod promotion |
| Rollouts, CAB/CISO, DR and production rollback | Production runbook; lab waiver 2026-12-27 bootstrapped `payu` via direct overlay apply; real-production CAB/CISO gates remain documented |

## Critical Drift Notes

Do not use the old deployment path `infrastructure/openshift/examples/`; it is no longer the source of truth.

Current state differs from older docs:

| Area | Current source of truth | Notes |
|:---|:---|:---|
| Namespaces | `infrastructure/foundation/namespaces/` | Creates `payu-dev`, `payu-sit`, `payu-uat`, `payu-preprod`, `payu`, and `payu-cicd` |
| Operators | `infrastructure/foundation/cluster-operators/` | Installs CNPG, Data Grid, AMQ Streams, AMQ Broker, RHBK, 3scale, GitOps, Vault Secrets, Tempo, Compliance. Pipelines is **not** declared there: OCP pre-installs Subscription `openshift-pipelines-operator` (channel `pipelines-1.18`) — see fresh-cluster deviation note below. |
| Database | `infrastructure/platform/data/base/cnpg-*.yaml` | Base manifest location; always apply via `data/overlays/<env>` |
| Kafka | `infrastructure/platform/messaging/base/kafka-amqstreams.yaml` | Base manifest location; always apply via `messaging/overlays/<env>` |
| Cache | `infrastructure/platform/data/overlays/<env>/infinispan-standalone.yaml` | Infinispan `payu-cache` standalone StatefulSet in EVERY env; dev/sit/uat/preprod plain Hot Rod 11222, prod mTLS + Hot Rod EXTERNAL (`server.pem`/`truststore.pem` PEM from Vault `payu-cache-server-tls`, `truststore-realm`, `require-ssl-client-auth`; CACHE-PROD-MTLS-ENABLEMENT-001 closed 2026-12-27); operator CR deleted (webhook panic, loop 184); cache `payu` (RESP removed — ARCH-007) |
| AMQ Broker | `infrastructure/platform/amq-broker/base/` | `payu-broker` with CORE, AMQP, and STOMP on `61616` |
| Identity | `infrastructure/platform/identity/overlays/<env>/` | RHBK `payu-keycloak` in `payu-sso`; verify CR conditions before declaring healthy |
| API management | `infrastructure/platform/api-management/` | Operator/policy only by default; `APIManager` is gated until external backing-store and Vault secrets exist |
| Workloads | `infrastructure/workloads/overlays/<env>/` | Use environment overlays, not workload base directly |
| Operator CSV caveat (audit 2026-12-18) | live `oc get csv -A` / `oc get og -n cert-manager-operator` | Core operators CNPG, AMQ Streams, AMQ Broker, RHBK, ESO, 3scale, compliance `Succeeded`; dua CSV `Failed`: `cert-manager-operator.v1.20.1` (namespace `cert-manager-operator` punya dua OperatorGroup: `cert-manager-operator` + `cert-manager-operator-og`; duplicate OG live-only, tidak ada di manifest) dan `openshift-gitops-operator.v1.21.11` (`InterOperatorGroupOwnerConflict` dengan Subscription lama `gitops-1.16` di `openshift-operators`). |
| KYC simulator URL (audit 2026-12-18) | live `kyc-service` Deployment di `payu-dev`/`payu-sit`/`payu-uat`/`payu-preprod` | `DUKCAPIL_URL=http://dukcapil-simulator:8080/api/v1`; rollout tiap env Ready 1/1 dan `GET http://kyc-service:8080/health` 200; digest image SIT/UAT/preprod dipertahankan saat patch. |

### Current platform constraints

- The lab uses a single-cluster/single-zone operating profile for the gates
  that are actually run. Production requires explicit multi-zone scheduling,
  storage, backup, and failure evidence.
- Ceph storage classes are available in the lab, but every workload must use
  the class rendered by its overlay. Do not document “CephFS” as a universal
  replacement: the current CNPG/Kafka/AMQ manifests still contain explicit
  `gp3-csi` references while shared-file workloads may use CephFS. Production
  approval requires a dedicated storage-class review.
- Cache is plain Hot Rod (standalone StatefulSet, no endpoint auth/TLS) in
  dev/sit/uat/preprod (loop 184). Prod runs mTLS + Hot Rod EXTERNAL on 11222
  using Vault PEM bundles (`payu-cache-server-tls` server.pem/truststore.pem),
  `truststore-realm`, and `require-ssl-client-auth`; prod workloads use the
  `cache-mtls` component (`USE_SSL=true`, `SASL_MECHANISM=EXTERNAL`), closed
  under CACHE-PROD-MTLS-ENABLEMENT-001 (2026-12-27).

### Fresh-cluster (OCP 5.0.4) bootstrap deviations — 2026-12-09

- Apply `cluster-operators` **bertahap**: namespaces/OperatorGroups + `subscriptions.yaml` +
  `aws-efs-csi-subscription.yaml` dulu; `external-secrets-config.yaml` dan `barman-cloud/`
  **setelah** CSV external-secrets + cert-manager `Succeeded` (CRD `Certificate`/
  `ExternalSecretsConfig` belum ada di cluster segar — apply sekaligus gagal sebagian).
- Katalog OCP 5.0 tidak lagi membawa package `rhbk-operator`: manifest memakai upstream
  `keycloak-operator` (`community-operators`, channel `fast`, CRD `k8s.keycloak.org/v2beta1`).
  Subscription ke package yang hilang meracuni resolusi OLM satu namespace — hapus
  subscription rusak itu, jangan biarkan berdampingan dengan operator lain di namespace sama.
- Subscription `openshift-pipelines-operator-rh` repo (redhat-operators, channel `latest` = v1.21+) **meracuni OLM satu namespace**: di OCP 4.22 CSV preinstalled adalah v1.18.1, jadi resolusi subscription itu `ResolutionFailed` dan *seluruh* subscription di `openshift-operators` (CNPG, datagrid, amq-streams, ESO, dst.) ikut gagal — terbukti live 2026-12-13, pulih ±1 menit setelah subscription live dihapus. Pin channel ke `pipelines-1.18` bukan perbaikan: channel itu tidak ada di katalog `redhat-operators` (hanya ada di katalog snapshot preinstalled). Blok subscription dihapus dari `subscriptions.yaml`; Pipelines datang dari subscription preinstalled `openshift-pipelines-operator` (channel `pipelines-1.18`, source `redhat-operators-snapshot-pipelines`) dan **jangan ditambahkan kembali** — dipin kontrak `test_cluster_operators_does_not_declare_pipelines_subscription`. Re-trigger meninjau ulang: cluster tanpa subscription pipelines preinstalled (TektonConfig takkan reconcile).
- Channel 3scale `threescale-2.16` tidak ada di katalog OCP 5.0 (hanya `threescale-2.13` /
  `threescale-mas`); subscription akan `ResolutionFailed`. APIManager berjalan di `payu-api-management` (`Available=True`; lab prod-ready 2026-12-27) dan gate `DEPLOY-010` ditutup untuk lab.
- Registry internal: route tidak dibuat oleh install segar ini — jalankan
  `oc patch configs.imageregistry.operator.openshift.io/cluster --type=merge -p '{"spec":{"defaultRoute":true}}'`
  dan tunggu route sebelum `scripts/build-push-ocp.sh`.
- Identity pada cluster segar butuh langkah manual sekali: apply `KeycloakRealmImport`
  (overlay dev mem-patch-delete CR realm), buat source secret
  `payu-dev/payu-keycloak-client-secrets` (keys `payu-backend-client-secret`,
  `payu-web-client-secret` sesuai client realm) sebelum ESO sync, copy secret
  `payu-keycloak-admin` dari `payu-sso` ke `payu-dev` (dipakai auth-service), dan jalankan
  ulang sync jobs bila gagal saat Keycloak belum Ready (race startup, bukan kredensial).
- CNPG: join replica dapat memakan ±9 menit per replica karena force checkpoint mengikuti
  `checkpoint_timeout=10min × completion_target=0.9`. Pantau `pg_stat_activity`
  (`walsender=IPC/CheckpointDone`, `checkpointer=CheckpointWriteDelay`) — bukan deadlock.
- AMQ Broker: overlay messaging `payu-dev` sudah men-deploy `payu-broker` (`size=2`, spec
  identik dengan base kecuali `deploymentPlan.size`). **Jangan** apply
  `platform/amq-broker/base` (`size=1`) di atasnya — itu hanya mengecilkan broker. Verifikasi
  broker dari overlay messaging.
- Secret `payu-backup-s3` (kredensial ObjectStore/barman) belum dibuat di bootstrap
  sandbox147 (butuh kredensial AWS di host); **update sandbox2214 (2026-12-27)**: apply
  `infrastructure/foundation/cluster-config/db-backup-credentials.yaml` (lima CCO
  CredentialsRequest `payu-db-backup-*`) sebelum data overlays — CCO me-mint secret
  `payu-backup-s3` di `payu-dev`/`payu-sit`/`payu-uat`/`payu-preprod`/`payu`; ObjectStore
  per env menulis ke bucket `payu-database-backups-869675794759-9l5kc` (`us-east-2`,
  SSE-KMS), plugin barman `enabled: true` di base, dan scheduled backup harian
  volumeSnapshot + plugin barman aktif (dev/sit/uat/preprod live; manifest prod siap).

### Verified non-prod bootstrap (sandbox147, 2026-12-18)

- **Images**: tag current dev ImageStreams into each env (`oc tag --source=istag payu-dev/<svc>:<tag> payu-<env>/<svc>:<tag>` for all 30 services) and pin overlay `images[].digest` to the same `sha256` (no `newTag`); target-namespace pull verified.
- **Domain**: replace `*.apps.payu.ocp.fajjjar.my.id` / `*.apps.fajjjar.my.id` / `preprod.payu.fajjjar.my.id` with `*.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com` in identity+messaging+workloads overlays; only IngressController `default` exists (no shared-ingress).
- **Apply order per env (`sit` → `uat` → `preprod`)**:
  `oc apply -k infrastructure/platform/data/overlays/<env>` →
  `oc apply -k infrastructure/platform/messaging/overlays/<env>` →
  `oc apply -k infrastructure/platform/identity/overlays/<env>` →
  `oc apply -k infrastructure/workloads/overlays/payu-<env>`.
- **Fresh-bootstrap notes (historically sandbox147; lihat update sandbox2214 2026-12-27 di atas untuk PITR)**: pada fresh bootstrap tanpa `payu-backup-s3`, jangan enable barman-cloud sampai CCO CredentialsRequest + secret tersedia (enabling tanpa itu gagal ArchiveWAL dan memblokir replica rejoin); di sandbox2214 apply `db-backup-credentials.yaml` lebih dulu. Jika replica tertahan di `pg_basebackup ... waiting for checkpoint`, percepat dengan `oc exec -n payu-<env> payu-database-1 -c postgres -- psql -U postgres -d postgres -c CHECKPOINT` (verified: db-3 joined, cluster `3/3 Cluster in healthy state`). Wait `keycloakrealmimport/payu-realm-import` `Done=True` (and all Keycloak pods Ready; UAT/preprod run 2 instances), then delete/recreate the `keycloak-admin-password-sync` + `keycloak-client-secret-sync` Jobs from the rendered identity overlay so realm clients match the ESO secret `payu-keycloak-client-secrets`.
- **Non-prod lab profile**: root workload overlays include `../../base/account-service` and delete app HPA/PDB objects (`sit`/`uat` delete all; `preprod` preserves only `partner-service-hpa`/`partner-service-pdb` per PARTNER-PROD-007); when applying over a namespace that already had HPAs/PDBs, delete stale objects (`oc delete hpa,pdb --all -n payu-<env>`) then re-apply the root overlay to return deployments to replica 1.
- **Verified per env (SIT/UAT/PREPROD)**: 33/33 deployment Ready, CNPG 3/3 healthy, `https://gateway-<env>.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com/q/health` 200, `https://app-<env>.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com/api/health` 200, SSO discovery 200, `/api/auth/authorize` 307 to env SSO; Playwright Chromium login smoke passed on all three.

### Fresh-cluster audit (sandbox2214, 2026-12-26)

Audit read-only `oc` (tanpa mutasi cluster) pada 2026-12-26: cluster aktif adalah **sandbox2214**, BUKAN sandbox147 (snapshot 2026-12-18 di atas adalah historis).

- **Version/domain**: `oc get clusterversion` -> OCP 4.18.59; `oc get ingresscontroller default -n openshift-ingress-operator` -> domain `apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com`.
- **Nodes**: `oc get nodes` -> 9 node Ready (3 control-plane + 6 worker incl. 1 GPU-tainted `nvidia.com/gpu=True`); tidak ada node pool chaos khusus; single shared cluster.
- **Namespaces**: `oc get ns payu-cicd payu-dev payu-sit payu-uat payu-preprod payu` -> NotFound untuk keenamnya; 0 namespace `payu-*`.
- **Operators/CRD**: `oc get csv -A` hanya operator dasar OCP (GitOps, Pipelines, ServiceMesh2, RHODS, Serverless, cert-manager) Succeeded; tidak ada CSV/CRD CNPG, AMQ Streams, AMQ Broker, RHBK, ESO, Vault, 3scale, Litmus/Krkn; 0 CRD chaos.
- **GitOps**: `oc get applications.argoproj.io,applicationsets.argoproj.io -n openshift-gitops` hanya app RHOAI `ic-*` + ApplicationSet `bootstrap`; 0 PayU ArgoCD Application/ApplicationSet.
- **Konsekuensi**: tidak ada environment valid untuk build/deploy/E2E/chaos; promosi dipause `[BLOCKED: ENV-BOOTSTRAP-001]` di `TODOS.md`. Overlay nonprod masih mem-pin domain sandbox147 (`apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com`) dan harus di-retarget ke domain sandbox2214 setelah operator bootstrap tersedia. Tidak ada manifest fabrikasi dan tidak ada mutasi cluster.

### Live bootstrap (sandbox2214, 2026-12-26)

Status live setelah bootstrap non-prod (menggantikan snapshot awal read-only di atas):

- **Vault/VSO promotion secrets (2026-12-27)**: promotion overlays `sit`/`uat`/`preprod`/`prod` render **zero static Secret** docs and 14 env-scoped `VaultStaticSecret` each (`payu/<env>/...`); Vault KV seeded by `scripts/seed_payu_vault_secrets.py` (live values preserved for non-prod, strong random generated for prod); 56 VSS `SecretSynced=True` live including 14 secrets in prod namespace `payu`; real cache CA/server/client TLS+PKCS12 material seeded; static secret files and ESO client-secret generators removed from promotion overlays. Bootstrap order per env: seed Vault (`scripts/seed_payu_vault_secrets.py --env <env>`) → apply `data`/`messaging`/`identity` overlays (VSS sync) → apply workloads overlay.

- **Version/domain**: OCP 4.22.27 (K8s v1.35.11), domain `apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com`; 9 node Ready (3 control-plane + 6 worker; MachineAutoscaler min 2/2/1 max 4 applied, GPU machineset scaled 0).
- **Namespaces/operators**: `payu-cicd`, `payu-dev`, `payu-sit`, `payu-uat`, `payu-preprod`, `payu`, `payu-sso`, `payu-api-management`, `payu-mesh-gateway`, `payu-mesh-telemetry` ada; CSV inti Succeeded (CNPG v1.31.0, ESO v1.3.1, AMQ Streams v3.2.2, AMQ Broker 7.14.2, RHBK v26.8.4, cert-manager v1.21.1, GitOps v1.21.12, 3scale, compliance, RHTAS, Service Mesh 3.4 v1.30.5, Kiali, RHACS); 0 PayU ArgoCD Application/ApplicationSet; 3 CRD Litmus chaos (nonprod only; 0 chaos resources in prod; pod-delete preprod Completed/Pass).
- **Data/messaging/identity**: CNPG `payu-database` 3/3 healthy di 5 env; 31 DB + bootstrap job Complete; Kafka/Artemis Ready; Keycloak Ready + realm `payu` `Done=True` + client secret sync Complete di 5 env (prod Keycloak 3/3, CNPG 3/3).
- **Workloads/mesh/E2E**: `payu-dev` 32/32, `payu-sit`/`payu-uat` 33/33, `payu-preprod` 35/35 deployment Ready; `payu` (prod) 30/30 Rollout Healthy (Keycloak 3/3, CNPG 3/3 RPO=0/PITR, cache mTLS, Kafka/Artemis Ready, mesh STRICT+Authz, routes gateway/app/sso on sandbox2214 domain); Service Mesh 3.4 Healthy + policy per-env + sidecar `istio-proxy`; `payu-sso/sso-dev` route + discovery 200; web `/api/health` 200 di 4 env; E2E suite 19/19 exit 0 dengan token authorization-code + PKCE `payu-web-app` (role-protected paths); sit/uat auth 6/6 + wallet 8/8.
- **CI/CD/transparency live**: Tekton Pipelines 1.25 (`pipelines-operator.yaml`, channel `pipelines-1.25`) TektonConfig Ready; RHTAS `Securesign securesign-ha` Ready via `rhtas-sandbox` overlay (Noobaa OBC, CNPG 3/3, Redis 3/3, TUF CephFS, Rekor/Fulcio/Trillian/CTLog/TSA 3x); `pipelines.yaml` transparency enabled; smoke TaskRun signed, Rekor logIndex 0/treeSize=1; RHACS M2M mapping via `scripts/configure-rhacs-m2m.sh` (audience `central.stackrox.io`); projected SA token exchange verified. Worker `us-east-2c` MachineSet scaled to 4 for rollout capacity.
- **Security/compliance live**: Kyverno 4 controller 2/2 HA (admission/background/cleanup/reports), 10 ClusterPolicies Ready, namespace CA bundle `config-trusted-cabundle` disuntik CNO, helm hook dihapus dari kustomize render; `require-cosign-signature` memakai public key `signing-secrets.yaml` + Enforce, 120 image digest (30×4 env) ditandatangani, positive signed pod admitted + digest mutation, unsigned denied, rollout `account-service` 4 env lolos. RHACS `payu-central` / `payu-secured-cluster` v5.0.2 Available=True (19 pod Running), RHSB-2026-022 VAP/Binding + `IGNORE_UNSAFE_RBAC=true`, NetworkPolicy stackrox; admission `Enabled/Fail` setelah `PolicyValidated=True` (negative privileged pod ditolak `policyeval.stackrox.io`, break-glass annotation), route serving cert SAN + CA sync via `scripts/sync-rhacs-serving-ca.sh`. Compliance scans di `openshift-operators`: CIS+Tailored `payu-cis` + PCI-DSS profiles bound (`autoApplyRemediations: false`), suite DONE NON-COMPLIANT (evidence recorded); APIServer `encryption.type=aesgcm` + `audit.profile=WriteRequestBodies` diterapkan.

## Execution Rules

1. Run every command through `rtk`.
2. Never commit or apply real secrets from Git. Create runtime secrets from Vault, External Secrets, or one-time `oc create secret` commands.
3. Render before apply. Every touched Kustomize root must pass `oc kustomize`.
   For an Argo-managed root, server dry-run may use
   `--field-manager=argocd-controller --force-conflicts` to validate the
   rendered schema without mutating live state; never use `--force-conflicts`
   on a real production apply.
4. Apply in dependency order: namespaces, operators, data/messaging, identity, API management shell, images, workloads.
5. Stop the deployment if any infrastructure CR reports `Ready=False`, `HasErrors=True`, CrashLoopBackOff, or recent Warning events.
6. `3scale/apimanager.yaml` targets externally managed backing stores/Vault; lab live uses `infrastructure/platform/api-management/3scale-sandbox` (CNPG HA + Redis Sentinel HA + VSO-managed prod secrets). Real production must provide externally managed HA MySQL/PostgreSQL/Redis and remove lab exemptions.
7. Automated GitOps sync (`syncPolicy.automated.prune: true` and `selfHeal: true`) applies to the target environment/platform/identity ApplicationSets once applied; sandbox147 (historical, 2026-12-18) had no Application/ApplicationSet objects and used direct overlay apply; live sandbox2214 (2026-12-26) non-prod is bootstrapped via direct overlay apply and has no Application/ApplicationSet objects; ApplicationSets remain the target mode. Production still requires its Argo sync window and approval gates; do not bypass them with direct `oc apply`.
8. ArgoCD Application objects are resolved with the explicit group `applications.argoproj.io` — `oc get application` resolves to the `app.k8s.io` shadow CRD (L-171).
9. LitmusChaos/Krkn execution plane: canonical pipeline gates target `infrastructure/platform/chaos/overlays/payu-sit` (Litmus, ChaosEngine `payu-sit-chaos`) and `infrastructure/platform/chaos/overlays/payu-preprod` (Kraken, Job `kraken-run`); `infrastructure/platform/security/litmus/` (operator bundle) + `infrastructure/platform/security/chaos/litmus/` and `infrastructure/platform/security/chaos/kraken/` remain legacy/template paths. **Zero chaos in production**: there are no ChaosEngine/Kraken manifests, no SCC grants, and no cluster-admin bindings for `payu` (also removed legacy `payu-cid`); `scripts/chaos-verify.sh` asserts this. Live Krkn in `payu-preprod` is limited to the namespace-scoped pod-disruption scenario pinned to `^payu-preprod$` / `app.kubernetes.io/name=account-service` (`kill: 1`); node/control-plane/etcd/apiserver/zone/time/PVC scenarios are deferred until a dedicated non-prod cluster/isolated node pool exists. RBAC: namespace Role/RoleBinding per env, SCC `use` via narrow `chaos-scc`, plus read-only cluster pod/namespace watch for Krkn + read-only `cluster-reader` for Cerberus. Tekton `litmus-chaos-gate`/`kraken-chaos-gate` assert the namespace allowlist and rendered-manifest scenario safety before `oc apply`. Images are digest-pinned via `mirror.gcr.io`; the registry must stay in `image.config.openshift.io/cluster` allowedRegistries.
10. SIT overlay targets a gateway Route (`gateway-sit.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com`, historical sandbox147 value; edge TLS) for DAST/fuzzing/E2E; OpenShift Route port uses `spec.port.targetPort` at top level (not nested under `to`, and no `name` field; L-172/173 lessons). Live sandbox2214 has SIT/UAT/preprod Routes (`gateway-sit.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com`, `app-sit.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com`, `sso-sit.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com`) and `payu` (prod) remains 0 workload.
11. HPA/PDB are production-only by base manifests. Non-prod overlays remove app HPA/PDB: `payu-dev`, `payu-sit`, and `payu-uat` delete all app HPA/PDB (replica 1 lab profile); `payu-preprod` deletes all except `partner-service-hpa` (min 3 / max 10) and `partner-service-pdb` (`minAvailable: 2`) per PARTNER-PROD-007. Verify with `rtk oc get hpa,pdb -n payu-<env>`. Production keeps the base HPA manifests and must be capacity-tested before promotion.

## Promotion Pipeline (SIT → UAT → preprod → prod)

`payu-deploy-gitops-pipeline` (Tekton, `payu-cicd`) is the sole promotion path:

```bash
tkn pipeline start payu-deploy-gitops-pipeline -n payu-cicd \
  -w name=source,claimName=tekton-workspace-pvc \
  -p service-name=<service> -p environment=<sit|uat|preprod|prod> \
  -p image-digest=<sha256-digest> -p push-changes=true \
  -p environment-base-url=<env-url> -p schema-url=<gateway>/q/openapi \
  --use-param-defaults
```

Gate sequence per environment (snapshot 2026-08-06):

| Environment | Gates | Status |
|:---|:---|:---|
| SIT | Argo sync-wait → ZAP baseline → Schemathesis → LitmusChaos → k6 smoke | ✅ green (pilot SUCCEEDED) |
| UAT | Argo sync-wait → Schemathesis → k6 smoke/load | validation pipeline completed; acceptance blocked by Vault KV/VSO + cache mTLS (snapshot; cache-mTLS item superseded loop 184 — standalone plain Hot Rod in all envs now) |
| PREPROD | Argo sync-wait → Kraken/Cerberus chaos | pending evidence run |
| PROD | Argo sync-wait → Argo Rollouts analysis | blocked: Rollouts/approval/storage/DR gates |

Prereqs for UAT/preprod/prod runs: healthy VaultStaticSecret per env, registry
`newName` entries, digest pinning (`image-digest`), and a real gate evidence
bundle. Presence of a VSS object is not enough; its Ready/Sync condition and
consumer pod behavior must be verified.

UAT evidence snapshot (`account-service-deploy-uat-rjj9s`, 2026-08-06): the
non-mutating validation run completed with Argo sync, ZAP, k6 smoke, and
Schemathesis (`44 passed`, `3809/3809` checks). It is not an acceptance result:
the required UAT `VaultStaticSecret` objects still report `SecretSynced=False`,
Vault KV paths under `secret/payu/uat/...` are absent, and gateway logs show
Hot Rod `certificate_unknown` against `payu-cache`. The cache client Secret must
be reseeded through the approved Vault procedure, then affected workloads must
be restarted and the UAT runtime gate rerun. Do not copy live credential values
into Git or create placeholder Secrets.

## Environment Map

| Environment | Namespace | Overlay |
|:---|:---|:---|
| Development | `payu-dev` | `infrastructure/workloads/overlays/payu-dev` |
| SIT | `payu-sit` | `infrastructure/workloads/overlays/payu-sit` |
| UAT | `payu-uat` | `infrastructure/workloads/overlays/payu-uat` |
| Preprod | `payu-preprod` | `infrastructure/workloads/overlays/payu-preprod` |
| Production | `payu` | `infrastructure/workloads/overlays/payu-prod` |

## Local Podman Development

`infrastructure/local/podman/podman-compose.yml` mirrors the `payu-dev` runtime contract for local work: single-node infrastructure, Kafka's local `29092` listener, and plain Infinispan Hot Rod/REST on `payu-cache:11222`. It intentionally does not copy production mTLS files or credentials.

```bash
rtk podman compose -f infrastructure/local/podman/podman-compose.yml up -d payu-database-rw payu-cache payu-kafka-kafka-bootstrap payu-broker-hdls-svc payu-keycloak-service
rtk podman compose -f infrastructure/local/podman/podman-compose.yml --profile apps up -d
```

For day-to-day development, use
`infrastructure/local/podman/containers/manage-podman.sh core|apps|all|smoke`.
The canonical local guide and host endpoint map are in
[`infrastructure/local/podman/README.md`](../../infrastructure/local/podman/README.md).

The cache config uses the distributed `payu` cache with non-XA pessimistic transactions. If the host has no Compose provider, install `podman-compose` or Docker Compose before running these commands; YAML/XML parsing alone does not start services.

Platform namespaces:

| Namespace | Purpose |
|:---|:---|
| `openshift-operators` | Cluster-wide operators |
| `openshift-gitops` / `openshift-gitops-operator` | Argo CD and GitOps operator |
| `payu-cicd` | Tekton pipelines and image build permissions |
| `payu-sso` | RHBK/Keycloak |
| `payu-api-management` | 3scale operator and API management |

## Preflight Checklist

Examples in this MOP target `payu-dev`. For another environment, replace the namespace and overlay path using the environment map above.

Verify cluster and permissions:

```bash
rtk oc whoami
rtk oc version
rtk oc auth can-i '*' '*' --all-namespaces
rtk oc get nodes
rtk oc get clusterversion
rtk oc get storageclass
rtk oc get route default-route -n openshift-image-registry
```

Take a pre-change snapshot:

```bash
rtk mkdir -p /tmp/payu-mop
rtk oc get nodes -o wide > /tmp/payu-mop/nodes.before.txt
rtk oc get pods -A > /tmp/payu-mop/pods.before.txt
rtk oc get events -A --sort-by=.lastTimestamp > /tmp/payu-mop/events.before.txt
rtk oc get csv -A > /tmp/payu-mop/csv.before.txt
```

Render all mandatory roots:

```bash
rtk oc kustomize infrastructure/foundation/namespaces >/tmp/payu-mop/namespaces.yaml
rtk oc kustomize infrastructure/foundation/cluster-operators >/tmp/payu-mop/operators.yaml
rtk oc kustomize infrastructure/platform/data/overlays/dev >/tmp/payu-mop/data.yaml
rtk oc kustomize infrastructure/platform/messaging/overlays/payu-dev >/tmp/payu-mop/messaging.yaml
rtk oc kustomize infrastructure/platform/amq-broker/base >/tmp/payu-mop/amq-broker.yaml
rtk oc kustomize infrastructure/platform/api-management >/tmp/payu-mop/api-management.yaml
rtk oc kustomize infrastructure/workloads/overlays/payu-dev >/tmp/payu-mop/workloads.yaml
```

Run server-side dry-run where CRDs already exist:

```bash
rtk oc apply --server-side --dry-run=server -k infrastructure/foundation/namespaces
rtk oc apply --server-side --dry-run=server -k infrastructure/foundation/cluster-operators
rtk oc apply --server-side --dry-run=server -k infrastructure/platform/api-management
```

## Procedure

### 1. Apply Foundation Namespaces

```bash
rtk oc apply -k infrastructure/foundation/namespaces
rtk oc get ns | rtk rg 'payu|gitops|operators'
```

Expected result:

- `payu-dev`, `payu-sit`, `payu-uat`, `payu-preprod`, `payu`, and `payu-cicd` exist.
- Platform namespaces for SSO, API management, and GitOps exist.
- Default-deny NetworkPolicies, LimitRanges, ResourceQuotas, and image-push RoleBindings exist.

### 2. Install Operators

```bash
rtk oc apply -k infrastructure/foundation/cluster-operators
rtk oc get subscriptions -A
rtk oc get csv -A
```

Wait for required operators:

```bash
rtk oc get csv -A | rtk rg 'cloudnative|datagrid|amq|3scale|keycloak|gitops|pipelines|vault|tempo|compliance'
```

Do not proceed until each required CSV is `Succeeded`. (CSV `pipelines` di grep ini adalah CSV preinstalled OCP — step ini tidak membuatnya; subscription-nya sengaja tidak dideklarasikan di `subscriptions.yaml`, lihat catatan deviasi fresh-cluster.)

### 3. Deploy Data, Kafka, and Cache

```bash
rtk oc apply -k infrastructure/platform/data/overlays/dev -n payu-dev
rtk oc apply -k infrastructure/platform/messaging/overlays/payu-dev -n payu-dev
```

Verify:

```bash
rtk oc get cluster.postgresql.cnpg.io -n payu-dev
rtk oc get kafka -n payu-dev
rtk oc get kafkatopic -n payu-dev
rtk oc get statefulset payu-cache -n payu-dev
rtk oc get pods -n payu-dev | rtk rg 'payu-database|payu-kafka|payu-cache'
rtk oc get events -n payu-dev --field-selector type=Warning --sort-by=.lastTimestamp | rtk tail -40
```

Expected result:

- CNPG `payu-database` has 3 instances Ready.
- Kafka `payu-kafka` reports `READY=True`.
- Declared application topics, including each required `.dlq`, report `Ready=True`; do not rely on Kafka auto-create for outbox destinations.
- Infinispan `payu-cache` standalone StatefulSet pods are Running with the custom XML configuration ConfigMap (`payu-cache-custom-config`) and the `payu` cache (text/plain) over the native Hot Rod endpoint (loop 184: no operator CR exists in any env).
- `payu-cache` service exposes Hot Rod port `11222`; dev/sit/uat/preprod use plain `payu-cache:11222`, while prod requires mTLS + Hot Rod EXTERNAL (PEM `server.pem`/`truststore.pem`, `truststore-realm`, `require-ssl-client-auth`). RESP/RESP-compat services are removed (ARCH-007).

### 4. Deploy AMQ Broker

```bash
rtk oc apply -k infrastructure/platform/amq-broker/base -n payu-dev
```

Verify:

```bash
rtk oc get activemqartemis -n payu-dev
rtk oc get svc -n payu-dev | rtk rg 'payu-broker|artemis'
rtk oc get pods -n payu-dev | rtk rg 'payu-broker'
rtk oc get events -n payu-dev --field-selector type=Warning --sort-by=.lastTimestamp | rtk tail -40
```

Expected result:

- `payu-broker` reports `READY=True`.
- `payu-broker-hdls-svc` and `artemis` service exist.
- STOMP, CORE, and AMQP are available on `61616`.

### 5. Create Runtime Secrets

Secrets are not part of the normal GitOps apply path. Create them from Vault or External Secrets in real environments.

Minimum workload secrets expected by current deployments:

| Secret | Namespace | Purpose |
|:---|:---|:---|
| `db-secrets` | workload namespace | DB username/password and Python async DB URLs |
| `dev-env-secrets` or env-specific equivalent | workload namespace | encryption salt, webhook secret, JWT secret material |
| `payu-broker-credentials-secret` | `payu-dev` | AMQ broker credentials |
| `payu-keycloak-admin` | `payu-sso` | RHBK bootstrap admin |
| `payu-keycloak-db` | `payu-sso` | RHBK database username/password |

Validation:

```bash
rtk oc get secret db-secrets dev-env-secrets payu-broker-credentials-secret -n payu-dev
rtk oc get secret payu-keycloak-admin payu-keycloak-db -n payu-sso
```

For production, do not apply `infrastructure/workloads/base/db-secrets.yaml` or `dev-env-secrets.yaml` as-is. Those files are development-only shapes and contain non-production values.

### 6. Deploy Identity

Apply the RHBK stack after CNPG and `payu-keycloak-db` are available:

```bash
rtk oc apply -k infrastructure/platform/identity/overlays/dev
```

Verify:

```bash
rtk oc get keycloak -n payu-sso
rtk oc get pods -n payu-sso
rtk oc get route -n payu-sso
rtk oc get keycloak -n payu-sso payu-keycloak -o jsonpath='{range .status.conditions[*]}{.type}={.status}{"\n"}{end}'
```

Expected result:

- `payu-keycloak-0` is `1/1 Running`.
- `Ready=True`.
- `HasErrors` is absent or `False`.
- The route resolves and returns a Keycloak response.

Current dev gate as of 2026-08-04: `payu-keycloak` reports `Ready=True`, `HasErrors=False`; keep the condition check in every environment.

### 7. Deploy API Management Shell

Install only the safe default API management resources:

```bash
rtk oc apply -k infrastructure/platform/api-management
rtk oc get subscriptions -n payu-api-management
rtk oc get pods -n payu-api-management
```

This root intentionally excludes:

- `3scale/apimanager.yaml`
- `3scale/payu-capabilities.yaml`

For the development cluster, deploy the runtime after ODF CephFS, shared
ingress, external PostgreSQL/Redis, and their connection secrets are ready.
External system PostgreSQL, system Redis, and backend Redis are mandatory
since 3scale 2.16:

```bash
rtk oc get storageclass ocs-storagecluster-cephfs
rtk oc wait --for=condition=Ready clustersecretstore/payu-vault --timeout=2m
rtk oc apply -k infrastructure/platform/api-management/3scale
rtk oc wait --for=condition=Ready externalsecret --all \
  -n payu-api-management --timeout=3m
rtk oc wait --for=condition=Available apimanager/payu-apimanager \
  -n payu-api-management --timeout=30m
rtk oc get pods,pvc,route -n payu-api-management
```

`system-seed.MASTER_DOMAIN` must be the `master` prefix, not an FQDN; 3scale
appends `spec.wildcardDomain`.

Production remains gated on dedicated external PostgreSQL/Redis and
Vault-managed secrets. Never reuse application databases or commit provider
tokens.

### 7b. Deploy Service Mesh 3.4 & mTLS (per environment)

```bash
oc apply -k infrastructure/platform/mesh        # control plane (sekali per cluster)
oc rollout status deployment/istiod -n istio-system
oc rollout status daemonset/istio-cni-node -n istio-cni
oc apply -k infrastructure/platform/mesh/overlays/payu-dev   # ganti env sesuai target
# restart deployment teranotasi injection agar sidecar (native) terpasang, lalu verifikasi
```

Posture kontrak overlay: `payu-dev` **STRICT** (+ exception PERMISSIVE port 8080
untuk service ber-Route langsung), `payu-sit` PERMISSIVE, UAT/preprod/prod
STRICT. Injection per-deployment (`sidecar.istio.io/inject`), bukan label
namespace. **Tidak ada** `PeerAuthentication` mesh-wide milik PayU di `istio-system`.
**Status live sandbox147 (2026-12-18)**: mesh PayU belum diterapkan ke `payu-dev` —
`oc get peerauthentication,authorizationpolicy -n payu-dev` kosong dan 0 pod
`payu-dev` memakai sidecar `istio-proxy`; `PeerAuthentication/default` STRICT di
`istio-system` bukan milik overlay PayU. Step ingress mesh belum di-apply di
sandbox147 (OCP 4.22.25); manifest host sudah direpoint ke
`api-dev.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com` (tidak perlu repoint
host lagi, runbook §7). Prosedur lengkap, urutan wajib (policy sebelum restart),
verifikasi perilaku mTLS, dan rollback: `docs/operations/SERVICE_MESH_MTLS_RUNBOOK.md`.

### 8. Deploy Shared Ingress & Cert-Manager TLS (`*.apps.fajjjar.my.id`)

> **Status live sandbox147 (2026-12-18)**: hanya IngressController `default` yang ada (`oc get ingresscontroller -n openshift-ingress-operator` → `default`; pods `router-default-*` Running, IngressClass `openshift-default`), tidak ada `shared-ingress`/`shared-ingress-cert` maupun route `*.apps.fajjjar.my.id`; route PayU dev memakai domain cluster `*.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com`. Prosedur shared-ingress/Route53 di bawah adalah target untuk cluster ber-domain `apps.fajjjar.my.id` (lihat `SHARED-DNS-001`), BUKAN status live sandbox147.

All application workloads and SSO routes use base domain `*.apps.fajjjar.my.id` (e.g. `web-app.apps.fajjjar.my.id`, `sso.apps.fajjjar.my.id`) only once the shared IngressController below is deployed for that domain.

1. **Shared IngressController**:
   - Location: `infrastructure/foundation/cluster-config/ingress/shared.yaml`
   - Target domain: `apps.fajjjar.my.id`
   - Default certificate secret: `shared-ingress-cert`

2. **AWS Route 53 Alias A-Record Configuration**:
   - Hosted Zone: `apps.fajjjar.my.id.` (`hostedZoneID: Z04089013J3OEZ617CSS4`)
   - Target NLB: `router-shared-ingress` LoadBalancer DNS (`HostedZoneId: Z26RNL4JYFTOTI`)
   - Records: Apex `apps.fajjjar.my.id` and Wildcard `*.apps.fajjjar.my.id` Alias A records mapped to `router-shared-ingress` NLB.

Apply shared IngressController and Cert-Manager TLS configuration:

```bash
# Apply shared IngressController
rtk oc apply -f infrastructure/foundation/cluster-config/ingress/shared.yaml

# Apply Cert-Manager production ClusterIssuer and Wildcard Certificate
rtk oc apply -k infrastructure/platform/security/cert-manager/

# Create Route 53 Wildcard and Apex Alias A-Records targeting shared Ingress NLB
aws route53 change-resource-record-sets --hosted-zone-id Z04089013J3OEZ617CSS4 --change-batch '{
  "Comment": "Add wildcard and apex alias A records for apps.fajjjar.my.id to shared ingress NLB",
  "Changes": [
    {
      "Action": "UPSERT",
      "ResourceRecordSet": {
        "Name": "*.apps.fajjjar.my.id.",
        "Type": "A",
        "AliasTarget": {
          "HostedZoneId": "Z26RNL4JYFTOTI",
          "DNSName": "a538a4695ab88463cb8376bb9891fea5-d3ccc74e421a7cc5.elb.us-east-1.amazonaws.com.",
          "EvaluateTargetHealth": false
        }
      }
    },
    {
      "Action": "UPSERT",
      "ResourceRecordSet": {
        "Name": "apps.fajjjar.my.id.",
        "Type": "A",
        "AliasTarget": {
          "HostedZoneId": "Z26RNL4JYFTOTI",
          "DNSName": "a538a4695ab88463cb8376bb9891fea5-d3ccc74e421a7cc5.elb.us-east-1.amazonaws.com.",
          "EvaluateTargetHealth": false
        }
      }
    }
  ]
}'
```

Verify IngressController, Cert-Manager, and Route 53 status:

```bash
rtk oc get crd ingresscontrollers.operator.openshift.io
rtk oc get ingresscontroller shared-ingress -n openshift-ingress-operator
rtk oc get clusterissuer letsencrypt-prod-issuer
rtk oc get certificate shared-ingress-cert -n openshift-ingress
aws route53 list-resource-record-sets --hosted-zone-id Z04089013J3OEZ617CSS4
```

Expected result:

- `ingresscontroller/shared-ingress` created in `openshift-ingress-operator` with 3 router replicas.
- `clusterissuer/letsencrypt-prod-issuer` reports `READY=True`.
- `certificate/shared-ingress-cert` issued in `openshift-ingress` for `apps.fajjjar.my.id` and `*.apps.fajjjar.my.id`.
- Route 53 `*.apps.fajjjar.my.id` and `apps.fajjjar.my.id` Alias A records target `router-shared-ingress` NLB.

### 9. Build and Push Images

For `payu-dev`, build the exact images referenced by the rendered overlay:

```bash
rtk env OVERLAY=infrastructure/workloads/overlays/payu-dev NAMESPACE=payu-dev scripts/build-push-ocp.sh
rtk oc get is -n payu-dev
rtk oc get istag -n payu-dev | rtk wc -l
```

Production rule:

- Image tags must match the SemVer release tag.
- Do not use `latest`.
- Promote immutable images between namespaces; do not rebuild different bytes with the same tag.

### 10. Deploy Workloads

Apply the environment overlay:

```bash
rtk oc apply -k infrastructure/workloads/overlays/payu-dev
rtk proxy bash -lc 'set -euo pipefail; for deploy in $(oc get deployment -n payu-dev -o name); do oc rollout status "$deploy" -n payu-dev --timeout=10m; done'
```

If the rollout command needs per-deployment handling:

```bash
rtk oc rollout status deployment/<service> -n payu-dev --timeout=10m
```

Verify:

```bash
rtk oc get deployments -n payu-dev
rtk oc get pods -n payu-dev
rtk oc get events -n payu-dev --field-selector type=Warning --sort-by=.lastTimestamp | rtk tail -80
rtk env NAMESPACE=payu-dev scripts/deployment/verify-deployment.sh
```

Expected result for current `payu-dev` (live sandbox147, 2026-12-18):

- 32/32 deployments Ready.
- 43/43 pods Running.
- No Warning events introduced after the preflight baseline; historical Warning events alone are not a rollout failure.
- Logs for changed services contain no `error`, `warn`, `exception`, `traceback`, `failed`, or `unavailable` matches after startup stabilization.

### 11. GitOps Handoff

Current GitOps state (live sandbox147, 2026-12-18):

- OpenShift GitOps operator is installed; `openshift-gitops` has no ArgoCD Application or ApplicationSet objects.
- Environments were bootstrapped by direct overlay apply (not ArgoCD): `payu-dev` 32/32 deployment Ready (Playwright chromium full gate 464/464), `payu-sit`/`payu-uat`/`payu-preprod` 33/33 deployment Ready respectively, and `payu` (prod) 30/30 Rollout Healthy (lab waiver 2026-12-27; `DEPLOY-ENV-001` closed).
- Query the explicit `applications.argoproj.io` group; the unqualified
  `application` shortcut can resolve to a shadow CRD.

Inspect generated Applications and drift before any approved bootstrap/change:

```bash
rtk oc get applications.argoproj.io -n openshift-gitops
rtk oc get applicationsets.argoproj.io -n openshift-gitops
rtk oc diff -k infrastructure/workloads/overlays/payu-dev
```

When ready, apply the GitOps app-of-apps:

```bash
rtk oc apply -k infrastructure/platform/cicd/argocd
rtk oc get applications.argoproj.io -n openshift-gitops
rtk oc get applicationsets.argoproj.io -n openshift-gitops
```

Do not disable automated `prune`/`selfHeal` to hide drift. Production sync also
depends on the AppProject window and approval policy.

## Post-Deployment Acceptance Criteria

Infrastructure:

```bash
rtk oc get nodes
rtk oc get csv -A
rtk oc get cluster.postgresql.cnpg.io -n payu-dev
rtk oc get kafka -n payu-dev
rtk oc get statefulset payu-cache -n payu-dev
rtk oc get activemqartemis -n payu-dev
rtk oc get keycloak -n payu-sso
```

Workloads:

```bash
rtk oc get deployments -n payu-dev
rtk oc get pods -n payu-dev
rtk oc get events -n payu-dev --field-selector type=Warning --sort-by=.lastTimestamp | rtk tail -80
```

Logs:

```bash
rtk proxy bash -lc 'set -euo pipefail; for deploy in $(oc get deploy -n payu-dev -o jsonpath="{range .items[*]}{.metadata.name}{\"\\n\"}{end}"); do echo "== $deploy =="; oc logs -n payu-dev deploy/$deploy --since=10m --all-containers=true | rg -i "error|warn|exception|traceback|failed|unavailable" || true; done'
```

Release evidence to save in the deployment ticket:

- Render commands and output file paths.
- `oc version`, `oc get nodes`, and `oc get csv -A`.
- Data/messaging/cache CR readiness.
- Workload deployment readiness.
- Recent warning events.
- Log scan result for changed services.
- Commit SHA and image tags deployed.

## Rollback Procedure

For workload deployment failure, prefer the promotion/rollback pipeline or a
Git revert:

```bash
rtk git revert <bad_commit_sha>
rtk oc get applications.argoproj.io payu-dev -n openshift-gitops
rtk oc rollout status deployment/<service> -n payu-dev --timeout=10m
rtk oc logs -n payu-dev deployment/<service> --since=10m --all-containers=true
```

For an immutable image rollback, use `payu-rollback-pipeline` with the
previous digest. Direct `oc rollout undo` may be used only as an emergency
diagnostic action and must be followed by the authoritative Git/pipeline
rollback.

For manifest drift:

```bash
rtk git revert <bad_commit_sha>
rtk oc apply -k infrastructure/workloads/overlays/payu-dev
```

For infrastructure CR failure:

1. Stop applying dependent layers.
2. Capture the CR, pod logs, and events.
3. Revert only the last applied manifest set.
4. Do not delete PVCs, CNPG clusters, Kafka clusters, or Keycloak CRs without an approved data-loss plan.

Evidence commands:

```bash
rtk oc get <kind> <name> -n <namespace> -o yaml > /tmp/payu-mop/<name>.failed.yaml
rtk oc describe <kind> <name> -n <namespace> > /tmp/payu-mop/<name>.describe.txt
rtk oc get events -n <namespace> --sort-by=.lastTimestamp > /tmp/payu-mop/<namespace>.events.failed.txt
```

## Abort Criteria

Abort and roll back if any of these conditions occur:

| Condition | Threshold |
|:---|:---|
| Infrastructure CR readiness | `Ready=False`, `Ready=Unknown`, or `HasErrors=True` after retry window |
| Workload rollout | Any deployment unavailable after 10 minutes |
| Pod restarts | More than 2 restarts on a changed deployment during rollout |
| Error rate | More than 1 percent on gateway/APIcast after release |
| P95 latency | More than 500 ms sustained for core payment routes |
| Data integrity | Any ledger, outbox, or migration error |
| Events | New persistent Warning events tied to changed resources |

## Redeploy-Safe Hardening (2026-08-01, L-188..L-192)

Destroy + redeploy ulang cluster **tidak boleh** mengulang error berikut (root cause sudah di-fix di manifest):

| Error lama | Root cause | Fix di manifest |
|:---|:---|:---|
| VSO CrashLoopBackOff `dial tcp 172.30.0.1:443: i/o timeout` (OPS-2026-08-01-03) | kyverno `generate-default-deny-networkpolicy` membuat `default-deny-all` di ns `vault-secrets-operator`; OVN-K tidak enforce rule egress rinci | `networkpolicy-vso-egress.yaml` egress `- {}` (allow-all), ingress tetap deny |
| vector→Loki DNS lookup timeout (OPS-2026-08-01-04) | sama, di `openshift-logging` | `cluster-logging.yaml` `allow-logging-platform-egress` egress `- {}` |
| `kraken.report` Read-only (OPS-2026-08-01-05) | CRI-O mount rootfs image `ro` walau `readOnlyRootFilesystem: false` | `chaos/kraken/runtime.yaml`: emptyDir `/home/krkn/kraken` + `/tmp` (init `fixperms` + container `kraken`) |
| ArgoCD sync `field is immutable` pada Job | Job spec immutable antar deploy | anotasi `argocd.argoproj.io/sync-options: Replace=true` di `outbox-bootstrap-job.yaml` + `post-deploy-db-grants.yaml` |
| bootstrap Job "Running 0/1" >3h | `psql` tanpa timeout + DB tak terjangkau | `PGCONNECT_TIMEOUT=10` + `-w` + per-DB skip (L-191) |

**Pola egress**: namespace platform/operator (`openshift-logging`, `vault-secrets-operator`, `payu-drill`) pakai NP dengan egress `- {}` + ingress zero-trust; namespace aplikasi PayU pakai pola `payu-dev` (allow-all egress). Jangan kembalikan ke rule egress rinci tanpa bukti `getent`/`curl` nyata (L-188).

### Vault DR drill (INFRA-026)

**Live evidence 2026-12-26: PASS** — snapshot `raft/20261226T234207Z.snap` dari bucket `payu-vault-snapshots-869675794759-9l5kc` di-restore ke instance scratch `payu-drill`; login Kubernetes auth `role=vault-admin` (token audience `vault`) berhasil dan `secret/payu/cicd/redhat-registry` ada di restored Vault. Namespace `payu-drill` + CRB sementara sudah dihapus.

MOP ringkas (`infrastructure/platform/security/vault/promotion/dr-drill.yaml`):

1. Salin secret dari `payu-vault` ke `payu-drill`: `vault-kms-credentials` dan `vault-snapshot-credentials` (bucket/region/KMS key sama dengan `aws-credentials.yaml`).
2. `oc apply -f infrastructure/platform/security/vault/promotion/dr-drill.yaml` — initContainer otomatis mengunduh snapshot terbaru dari S3 ke `/snapshot/drill.snap`.
3. `oc exec -n payu-drill vault-drill -c vault -- sh -c 'VAULT_ADDR=http://127.0.0.1:8200 vault operator init -recovery-shares=1 -recovery-threshold=1 -format=json ...'` (jangan `-key-shares`; awskms auto-unseal → 400, L-189), lalu `vault operator raft snapshot restore -force /snapshot/drill.snap` dengan root token sementara.
4. Verifikasi dengan JWT `oc create token vault-admin -n payu-vault --audience=vault` → `vault write -field=token auth/kubernetes/login role=vault-admin jwt=...` → `vault kv list -mount=secret payu/cicd`. Pod drill wajib punya `system:auth-delegator` (L-192); snapshot credentials wajib `kms:Decrypt` untuk membaca objek SSE-KMS. Ambil snapshot FRESH setelah perubahan auth sebelum drill.

## Troubleshooting Quick Checks

| Symptom | First checks |
|:---|:---|
| CNPG not Ready | `rtk oc describe cluster.postgresql.cnpg.io payu-database -n payu-dev`; check PVC and storage class |
| Kafka not Ready | `rtk oc describe kafka payu-kafka -n payu-dev`; check AMQ Streams CSV and broker pods |
| Cache connection fails | dev/sit/uat/preprod use plain `payu-cache.payu-<env>.svc.cluster.local:11222`; prod requires mTLS + Hot Rod EXTERNAL (`server.pem`/`truststore.pem`, `truststore-realm`, `require-ssl-client-auth`). Check Service endpoints, pod readiness, `payu-cache-server-tls`/`payu-cache-client-tls` secret keys, and `PAYU_CACHE_HOTROD_SASL_MECHANISM=EXTERNAL` on prod. |
| AMQ STOMP disconnects | Confirm broker acceptor includes `STOMP` on `61616` and clients send heartbeats |
| Keycloak route works but CR unhealthy | Check `Keycloak` conditions and RHBK operator logs in `payu-sso` |
| 3scale pods missing | Confirm only operator shell was applied; APIManager is gated by external secrets |
| Workload ImagePullBackOff | Confirm internal registry route, ImageStreamTags, and image pull permissions |
| GitOps does nothing | Check `oc get applications.argoproj.io -n openshift-gitops` and `oc get applicationsets.argoproj.io -n openshift-gitops`; then inspect controller logs |
| VSO CrashLoopBackOff / egress timeout | Cek NP `allow-vso-platform-egress` egress `- {}` (jangan rule rinci) + `oc get pods -n vault-secrets-operator` |
| Collector DNS lookup timeout | Cek `allow-logging-platform-egress` egress `- {}`; verifikasi `oc exec -n openshift-logging <collector> -- getent hosts loki-gateway-http.openshift-logging.svc` |
| Vector `403 Forbidden` ke loki gateway | Cek `oc get cm loki-gateway -n openshift-logging -o jsonpath='{.binaryData}'` — `lokistack-gateway.rego`/`rbac.yaml` kosong = bug loki-operator 6.5.1 (L-193); SAR `logcollector` harus `allowed`; butuh RH support/upgrade |
| Kraken job `kraken.report` error | Verifikasi emptyDir `/home/krkn/kraken` + `/tmp` ter-mount di pod (L-188) |

## Current Known Gates

| Key | Gate | Status |
|:---|:---|:---|
| `ENV-BOOTSTRAP-001` | Bootstrap cluster sandbox2214 (operator/data/messaging/identity/workloads/Service Mesh) | ✅ Closed 2026-12-26: non-prod bootstrapped (`payu-dev` 32/32, `payu-sit`/`payu-uat` 33/33, `payu-preprod` 35/35, CNPG 3/3, Keycloak/realm Ready, mesh Healthy); prod remains `PROD-READINESS` |
| `DEPLOY-010` | Deploy 3scale APIManager after external backing-store/Vault secrets exist | ✅ Closed 2026-12-27 (lab prod-ready): `APIManager payu-apimanager` in `payu-api-management` Available=True/Preflights=True; CNPG `payu-3scale-system-db` 3/3 healthy after NetworkPolicy `allow-cnpg-operator-to-3scale-db`; Redis Sentinel HA StatefulSet `redis-3scale-ha` 3 pods/3 PVCs (master `payu-3scale`, quorum 2, db0 85 + db1 1 keys) with 3scale rolled to sentinel env; 7 runtime secrets VSO-managed from Vault `secret/payu/prod/3scale/*` (policy `payu-3scale-prod`, role `payu-api-management`); backend/master `/status` 200. Real production external HA MySQL/PostgreSQL/Redis remains outside lab |
| `INFRA-021` | Clear RHBK `payu-keycloak` CR `HasErrors=True` service patch conflict | ✅ Closed 2026-08-04; live `Ready=True`, `HasErrors=False` |
| `SEC-020` | Remediate CIS platform failures | ✅ Closed 2026-12-27: suite `cis-compliance` DONE **COMPLIANT** (all 6 scans COMPLIANT, 0 FAIL, 43 MANUAL); APIServer `aesgcm` + audit `WriteRequestBodies`, master audit MachineConfig, allowed registries (MCP master+worker), all MachineSet EBS encrypted, Logging 6.6/LokiStack + ClusterLogForwarder audit forwarding verified. Documented TailoredProfile exemptions in `tailored-cis.yaml`: `ocp4-openshift-api-server-audit-log-path` (live openshift-apiserver configmap already sets `/var/log/openshift-apiserver/audit.log`; Compliance Operator content false negative) and PCI `ocp4-ocp-idp-no-htpasswd` (HTPasswd lab waiver 2026-12-27; real prod must use non-HTPasswd OIDC). |
| `LOG-6.6-001` | Deploy OpenShift Logging 6.6 + LokiStack + ClusterLogForwarder for audit forwarding | ✅ Closed 2026-12-26: Logging/Loki Operator 6.6.4 AllNamespaces, LokiStack `loki` Ready (1x.small, schema v13, gp3-csi, OBC-backed runtime secret), CLF `payu-log-forwarder` Ready forwarding `application`/`infrastructure`/`audit` (verified via gateway); collectors Running on every node (15/15 live) |
| `PLAT-RHACS-ADMISSION-001` | Promote RHACS admission Disabled/Ignore → Enabled/Fail after policy validation | ✅ Closed 2026-12-26: Central `PolicyValidated=True`, admission Enabled/Fail live, negative privileged pod denied, normal rollout OK |
| `PLAT-CIS-PCI-001` | Bind PCI-DSS profiles alongside CIS | ✅ Closed 2026-12-26: `scans.yaml` binds CIS + PCI profiles; compliance manifests aligned to `openshift-operators` |
| `PLAT-KYVERNO-HA-001` | Kyverno HA and signed-image enforcement live | ✅ Closed 2026-12-26: 4 controllers 2/2, 10 ClusterPolicies Ready, 120 signed digests, positive/negative admission + rollouts verified |
| `CICD-CHAIN-TLOG-001` | Tekton Chains transparency with live TAS/Rekor | ✅ Closed 2026-12-26: Tekton 1.25 + Securesign Ready; smoke TaskRun signed + Rekor logIndex 0 (treeSize 1) |
| `CICD-RHACS-TOKEN-001` | RHACS short-lived M2M identity live | ✅ Closed 2026-12-26: mapping added to Central config; projected token exchange verified Continuous Integration role; audience `central.stackrox.io` |
| `PROMO-2026-08` | Complete UAT final rerun and preprod Kraken evidence | ✅ Closed 2026-10-22; UAT shell E2E 18/18 + transfer 5000 COMPLETED + ledger pair; Kraken etcd-kill (10s recovery) + Cerberus go-signal; Litmus pod-delete Pass + probe 100%. Evidence → `CHANGELOG.md` `[Unreleased]` |
| `VAULT-HA-DR-001` | Provision Vault HA Raft + awskms auto-unseal + S3 snapshots/DR | ✅ Closed 2026-12-26: 3-node Raft live (`vault-1` leader after failover test), CCO CredentialsRequests active, snapshot CronJob Succeeded to S3 SSE-KMS, DR restore drill PASS, file audit enabled, root token revoked |
| `CICD-SECRET-001` | Vault-backed CI registry pull secret | ✅ Closed live 2026-12-27: `payu-cicd` VaultStaticSecrets `redhat-registry-pull`, `maven-settings`, `git-ssh-credentials` `SecretSynced` from `secret/payu/cicd/*`; 31 PipelineRuns bind `redhat-registry-pull`; trigger template uses Secret `maven-settings`; plaintext `ci-secrets.yaml` removed from HEAD; optional `ssh-privatekey` awaits Vault-seeded deploy key |
| `PROD-READINESS` | Argo Rollouts, production storage, Vault HA/DR, approvals, and signed-image admission evidence | ✅ Closed 2026-12-27 (lab waiver): `payu` bootstrapped live via direct overlay apply — 30/30 Rollout Healthy, Keycloak 3/3, CNPG 3/3 RPO=0/PITR, cache mTLS, Kafka/Artemis Ready, mesh STRICT+deny-all Authz with health/router exceptions, 3 routes admitted on sandbox2214 domain; Vault HA/DR, VSO secrets, ODF storage, Argo Rollouts `RolloutManager` HA 2/2, 30 signed image digests; CAB/CISO waived by user for lab (real-production approvals remain external) |
