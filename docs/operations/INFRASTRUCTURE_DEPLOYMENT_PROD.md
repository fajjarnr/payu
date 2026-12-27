# PayU Production Deployment Runbook

`payu` adalah production namespace. Baca [shared MOP](INFRASTRUCTURE_DEPLOYMENT.md) dan [DevSecOps architecture](../architecture/DEVSECOPS_ARCHITECTURE.md). Tidak ada langkah di file ini yang memberi izin bypass.

> **Lab waiver + live bootstrap (2026-12-27)**: untuk project lab ini user
> secara eksplisit menyatakan CAB/CISO approval tidak diperlukan dan
> meminta best practices tetap diterapkan. `payu` sudah di-bootstrap live
> via direct overlay apply (0 PayU ArgoCD Application/ApplicationSet):
> `data`/`messaging`/`identity`/`workloads`/mesh prod applied; 30/30
> blue-green `Rollout` Healthy, Keycloak 3/3 Ready + realm `payu` imported,
> CNPG 3/3 healthy (`synchronous_commit=on`, `ANY 1` quorum, PITR), cache
> mTLS, Kafka/Artemis Ready, 3 routes admitted on sandbox2214 domain, mesh
> STRICT + deny-all Authz + health/router/rollout exceptions. Hard gates di
> bawah tetap kontrak untuk rilis produksi bank nyata di luar waiver lab ini.

## Release blocked until hard gates pass

Production **belum release-ready** bila salah satu berikut belum terbukti:

- CAB dan CISO approval, maintenance window, owner/on-call, change ticket, dan
  rollback digest tersedia.
- Image dipromosikan dari preprod berdasarkan digest; RHACS admission menerima
  signature, provenance, SBOM, dan registry policy.
- Vault HA/auto-unseal/backup, VSO sync, secret rotation, storage, monitoring,
  audit log, dan restore evidence sehat.
- Workload production memakai Argo Rollouts `Rollout` + `AnalysisTemplate`
  dengan blue/green atau canary dan automatic rollback. Plain `Deployment`
  bukan bukti canary production.
- Argo sync window terbuka. AppProject production tetap menolak sync di luar
  window; jangan bypass dengan direct `oc apply`.

## Environment contract

| Item | Kontrak target |
|:---|:---|
| Namespace | `payu` |
| Workload | `infrastructure/workloads/overlays/payu-prod` |
| Data | `infrastructure/platform/data/overlays/prod` |
| Messaging | `infrastructure/platform/messaging/overlays/prod` |
| Argo Applications | Target `data-prod`, `messaging-prod`, `identity-prod`, `payu-prod`; lab live: 0 PayU ArgoCD apps (direct overlay apply, sama dengan non-prod) |
| Strategy | Argo Rollouts blue/green first; canary only with metrics evidence |
| Security | mTLS/zero-trust, RHACS admission, Vault/VSO, backup/audit |
| Storage | Approved production class only; lab Ceph/RBD/GP3 is not production evidence |

## As-built 1.18.0 (2026-08-23) — status lab, bukan release-ready

> **Update live sandbox2214 (2026-12-27)**: namespace `payu` sudah di-bootstrap
> live via direct overlay apply di bawah lab waiver user: 30/30 Rollout
> Healthy, Keycloak 3/3, CNPG 3/3 RPO=0/PITR, cache mTLS, Kafka/Artemis,
> mesh STRICT+Authz, routes sandbox2214; 0 PayU ArgoCD apps. Paragraf di bawah
> tetap snapshot historis.
>
> **Errata 2026-12-18 (sandbox147)**: klaim "Namespace `payu` hidup ... 31 workload Running" di paragraf bawah adalah snapshot cluster lama 2026-08-23, BUKAN status live. Live sandbox147 (OCP 4.22.25) memiliki namespace `payu` Active dengan **0 deployment**, `oc get applications,applicationsets -n openshift-gitops` kosong, dan backing-store/Vault/GitOps produksi belum di-bootstrap (`DEPLOY-ENV-001`). Perintah contoh berdomain `gateway.apps.fajjjar.my.id` di bawah adalah target domain fajjjar, tidak live di sandbox147 (hanya IngressController `default`, domain cluster `*.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com`).

Namespace `payu` **hidup** (snapshot historis 2026-08-23) dengan profil lab identik
[SIT §As-built](INFRASTRUCTURE_DEPLOYMENT_SIT.md): secret plain (bukan VSS),
Infinispan standalone plaintext, Kafka :9092, SSO bersama dev, plain Deployment
(belum Rollouts), RHACS admission belum Enforce. 31 workload Running — ini
bukti bring-up mekanik (`account-service-promote-prod-4l2nd` hijau), BUKAN
memenuhi hard gates di bawah. Semua persyaratan release tetap berlaku.

## Read-only readiness audit

```bash
rtk oc whoami
rtk oc get clusterversion
rtk oc get applications.argoproj.io data-prod messaging-prod identity-prod payu-prod -n openshift-gitops
rtk oc get appproject payu -n openshift-gitops
rtk oc get applications.argoproj.io payu-prod -n openshift-gitops -o jsonpath='{.spec.syncPolicy}{"\n"}'
rtk oc get secret payu-database-app payu-database-superuser -n payu
rtk oc get networkpolicy -n payu
rtk oc get crd rollouts.argoproj.io analysistemplates.argoproj.io
rtk oc get rollout,analysisrun -n payu
rtk oc get storageclass
rtk oc apply --server-side --dry-run=server --field-manager=argocd-controller --force-conflicts -k infrastructure/platform/data/overlays/prod
rtk oc apply --server-side --dry-run=server --field-manager=argocd-controller --force-conflicts -k infrastructure/platform/messaging/overlays/prod
rtk oc apply --server-side --dry-run=server --field-manager=argocd-controller --force-conflicts -k infrastructure/workloads/overlays/payu-prod
```

Jika CRD Rollouts/AnalysisTemplate belum ada, atau Application production
`Missing`, audit berhenti. Jangan menjalankan pipeline production hanya untuk
“mencoba”. Current repo/lab evidence memang belum memenuhi gate ini.

## Controlled promotion

Hanya setelah approval tertulis, readiness audit hijau, dan sync window terbuka:

**Langkah wajib loop 183 (CICD-PUSH-SCOPE-001) — mirror manual SEBELUM pipeline:**
task `promote-image` kini dilewati untuk `prod` (`when` hanya sit/uat/preprod;
manifest Git tak lagi me-bind SA pipeline ke `system:image-builder` di
namespace `payu` — binding live di cluster nyata wajib dihapus manual
`oc delete rolebinding payu-cicd-pipeline-image-builder -n payu` sampai
prune itu dijalankan, karena `oc apply -k` tidak memangkas dokumen yang
dihapus dari manifest),
tetapi `gitops-writeback` tetap jalan dan mem-pin digest ke
`overlays/payu-prod`. Tanpa langkah ini Argo akan sync deploy yang
ImagePullBackOff. Operator dengan hak image-builder di `payu` wajib
terlebih dahulu mirror/tag digest ke imagestream prod:

```bash
oc tag payu-preprod/<service>@<preprod-sha256-digest> payu/<service>:sha256-<hex>
```

(`oc image mirror` dari registry setara juga sah.) Baru setelah tag
`sha256-<hex>` ada di `payu`, jalankan pipeline di bawah.

```bash
rtk tkn pipeline start payu-deploy-gitops-pipeline -n payu-cicd \
  -w name=source,claimName=tekton-workspace-pvc \
  -p service-name=<service> -p environment=prod \
  -p image-digest=<preprod-sha256-digest> -p push-changes=true \
  -p environment-base-url=https://gateway.apps.fajjjar.my.id \
  -p schema-url=https://gateway.apps.fajjjar.my.id/q/openapi.json
```

`push-changes=false` wajib ditolak untuk production oleh pipeline. Jangan
memaksa Argo sync, mengubah image tag langsung, atau melakukan `oc apply` ke
`payu` sebagai shortcut.

## Acceptance and evidence

```bash
rtk tkn pipelinerun list -n payu-cicd -l type=deploy,environment=prod
rtk oc get applications.argoproj.io data-prod payu-prod -n openshift-gitops
rtk oc get rollout -n payu
rtk oc get analysisrun -n payu
rtk oc get pods -n payu
rtk oc get events -n payu --field-selector type=Warning --sort-by=.lastTimestamp | rtk tail -80
```

Promote traffic hanya jika Rollout analysis sehat pada setiap step, error/latency
SLO memenuhi threshold, RHACS tidak menghasilkan violation, dan observability
menunjukkan no regression. Simpan Argo history, Rollout/AnalysisRun, RHACS,
digest/signature/provenance/SBOM, approvals, monitoring link, dan operator log.

## Live update (2026-12-27)

- **Argo Rollouts siap (controller + strategy)**: OpenShift GitOps
  `RolloutManager payu-rollouts` live di `openshift-gitops` (`phase=Available`,
  `rolloutController=Available`, HA 2/2 pods Running, image Red Hat
  `argo-rollouts-rhel9` by digest); prod overlay `payu-prod` merender 29
  `Rollout` blue-green (post-promotion `AnalysisTemplate payu-rollout-health`
  dengan automatic rollback pada failure, `autoPromotionEnabled: false` untuk
  approval manual, HPA menargetkan Rollout scale subresource) plus
  `NetworkPolicy allow-rollout-analysis-ingress`; overlay mesh prod dilengkapi
  `PeerAuthentication` port 8080 PERMISSIVE + `AuthorizationPolicy`
  health-probe + direct-route exceptions. Semua leaf/prod overlay applied live
  2026-12-27; `payu` 30/30 Rollout Healthy, 0 PayU ArgoCD apps.
- **CNPG RPO=0 siap**: `postgresql.synchronous` native CNPG 1.31 (`any`/1/
  `required`/`failoverQuorum: true`) + `synchronous_commit: on` di base dan
  ha-patch; live di dev/sit/uat/preprod/prod (3/3 healthy, GUC `ANY 1 (...)`,
  `pg_stat_replication.sync_state=quorum`); prod `payu-database` healthy 3/3.
- **Cache mTLS siap**: `infinispan-standalone.yaml` prod memakai TLS
  `server.pem`/`truststore.pem` (CA + client cert) + `truststore-realm` +
  `require-ssl-client-auth`; Vault `cache/{server-tls,client-tls,client-ca}`
  berisi `client.crt` dan PKCS12 truststore kompatibel Java (keytool), dan
  `cache-mtls` component mengaktifkan `USE_SSL=true` +
  `SASL_MECHANISM=EXTERNAL` + volume TLS di 24 workload Rollout prod (root +
  leaf). Scratch HotRod mTLS PUT/GET PASS; prod cache live 1/1 Running with
  `MANAGED_ENV=TRUE` + writable `/opt/infinispan/server/log` under Kyverno
  read-only rootfs; all 30 prod Rollouts Healthy.
- **Vault/VSO secrets siap**: 14 VaultStaticSecret per promotion env
  (`data`/`messaging`/`identity`/`workloads`) live `SecretSynced=True` dan 14
  Secret VSO-managed sudah ada di namespace `payu` (nilai prod di-generate kuat
  ke Vault, bukan dari Git; termasuk Keycloak admin); static secret files dan
  ESO client-secret generator dihapus dari overlay promosi. Prod Keycloak 3/3
  Ready, realm `payu` imported, sync jobs Complete; prod `payu-keycloak-db`
  password aligned to CNPG owner secret; lab waiver 2026-12-27 applied.
- **Image prod live**: 30/30 digest overlay prod dan 30 cosign `.sig` tag
  sudah di-mirror/di-stage dari `payu-preprod` ke ImageStream `payu`; seluruh
  prod overlay (`data`/`messaging`/`identity`/`workloads`/mesh) applied live
  dan lolos Kyverno signed-image admission.
- Verification (live 2026-12-27): `payu` 30/30 Rollout Healthy, 45 pods
  (31 2/2 Running + 13 1/1 Running + 1 Completed), Keycloak 3/3 Ready,
  CNPG 3/3 RPO=0, 3 routes admitted (`gateway-prod`, `app-prod`,
  `sso-prod` on `apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com`),
  `/api/health` 200, gateway `/q/health` 200, `/api/v1/accounts` 401,
  SSO discovery 200; OAuth HTPasswd provider restored (lab decision).

## Abort and rollback

Abort otomatis/manual bila analysis gagal, SLO breach, signature/policy gagal,
VSO/Vault unhealthy, data migration error, atau audit evidence incomplete.

Gunakan Rollout abort/rollback yang didefinisikan manifest, atau rollback
pipeline/Git revert ke digest known-good. Catatan loop 183: rollback pipeline
juga melewati `promote-image` untuk prod — bila digest target belum pernah
di-mirror ke `payu` di bawah tag `sha256-<hex>`, mirror manual dulu
(perintah sama seperti Controlled promotion) sebelum writeback mem-pin-nya.
Preserve failed ReplicaSet, logs,
and evidence sampai incident review selesai. Jangan menghapus PVC, CNPG,
Kafka, cache, atau stateful CR production.
