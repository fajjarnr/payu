# 📋 PayU — Product Backlog

> **Jira-style backlog.** Hanya berisi item yang BELUM selesai dan perlu tindakan.
> **Aturan Pengembang**: Langsung hapus (delete) task list dari file ini jika sudah selesai dikerjakan (tidak perlu menandainya sebagai `CLOSED`).
> Item yang sudah selesai dipindahkan ke [`CHANGELOG.md`](../../CHANGELOG.md).
>
> 📈 Deployment history & scorecard → [`PROGRESS.md`](./PROGRESS.md)
> 🏦 Arsitektur gateway & gap analysis → [`GATEWAY_ARCH.md`](./GATEWAY_ARCH.md)
> 📖 Navigasi lengkap dokumentasi → [`../INDEX.md`](../INDEX.md)
> 📋 Incident response → [`../operations/INCIDENT_RESPONSE.md`](../operations/INCIDENT_RESPONSE.md)
> 🤖 ChatOps → [`../operations/CHATOPS.md`](../operations/CHATOPS.md)
> 🔐 Pen test schedule → [`../security/PENTEST_SCHEDULE.md`](../security/PENTEST_SCHEDULE.md)

---

| **Last Release** | `v1.18.163` (2026-12-17) |
| **Core Banking MVP** | 🟡 OCP **4.22.27** (sandbox2214, domain `apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com`; live bootstrap non-prod 2026-12-26; 15 node Ready (3 control-plane + 12 worker); MachineAutoscaler min 3/2/1 max 4; GPU machineset scaled 0, no dedicated chaos node pool): **bootstrapped non-prod**: `payu-dev` 32/32, `payu-sit` 33/33, `payu-uat` 33/33, `payu-preprod` 35/35 deployment Ready; CNPG `payu-database` 3/3 healthy, Kafka/AMQ Broker/Keycloak Ready, realm `payu` `Done=True`; Service Mesh 3.4 (Istio/CNI v1.30.5) Healthy + sidecars; 3scale `APIManager` `Available=True` (routes edge/Redirect, prod still gated); OAuth Keycloak OIDC only (HTPasswd removed, timeout `10m0s`); FIO/CSO/SPO + FileIntegrity active; 0 PayU ArgoCD Application/ApplicationSet (direct overlay apply); 0 CRD chaos; Kyverno HA 4 controller 2/2 + signed-image admission Enforce (120 digest ditandatangani); RHACS Central/SecuredCluster Available + admission Enabled/Fail (policy validated); compliance CIS/PCI final 477 PASS/2 FAIL/43 MANUAL (all node scans COMPLIANT) + APIServer encryption aesgcm/audit WriteRequestBodies + Logging 6.6/LokiStack audit forwarding + registry allowlist/EBS encryption; `payu` (prod) 0 workload; promosi prod tetap gate `PROD-READINESS`. |
| **Backlog Aktif** | **0 OPEN internal + deferred/eksternal (2026-12-11)**: loop 44–49 menutup IDEMPOTENCY-CALLER-FIX-001 (kecuali residual budgets), IDEMPOTENCY-ENV-AUDIT-001, IDEMPOTENCY-MOBILE-KEY-001 + hardening skema cache dan drift dokumen (PROGRESS loop 44–49); loop 50–139 hardening lanjutan (harness reactor, karakterisasi starter, dead-code, fix CACHE-GETANDREFRESH-001 + CACHE-SWR-DOUBLEINVOKE-001 + CACHE-TOPIC-DEFAULT-001 + GRPC-TRACING-MDC-001; loop 139 SPLITBILL-NEVER-SEND-001; loop 140 menutup ANALYTICS-FLUSH-POLL-LOSS-001; loop 141 menutup ARCHIVE-ENUM-MISMATCH-001 (dibuka loop 138)). Sisa Platform Deploy Queue = keputusan/gate eksternal: PLAT-DRIFT-001 (sisa bootstrap prod), DEPLOY-010, SEC-020, PLAT-CIS-PCI-001, PLAT-DATAGRID-BASE-001, PLAT-RHACS-ADMISSION-001, CICD-CHAIN-TLOG-001, PROD-READINESS, ACCOUNT-TENANT-USERNAME-001, ACCOUNT-BLINDINDEX-REINDEX-001, IDEMPOTENCY-PARTNER-PATH-001, IDEMPOTENCY-CALLER-FIX-001 (residual budgets), IDEMPOTENCY-GATEWAY-CALLBACK-001, PRODUCT-DUPLICATE-409-001, LOGGING-WEBFLUX-MDC-001, LOGGING-TRACEID-MDC-001, RESTCLIENT-BEAN-NAME-001, SAGA-KAFKA-CONDITION-001, TENANT-DEFAULT-PREUPDATE-001, LOGGING-MASK-ORDER-001, API-LEGACY-SU-500-001, API-LEGACY-NULLCODE-001, API-RFC9457-ALLOW-001. Loop 167 LOGGING-JSON-MASK-GAP-001, loop 168 LOGGING-AUDIT-APPENDER-MASK-001, loop 169 LOGGING-QUARKUS-ECS-MASK-001 fixed (sisa permukaan log mentah: nol yang diketahui), loop 170 API-PORTAL-ARCHTEST-PATH-001 fixed (suite portal kembali hijau penuh). Loop 171 INTEGRATION-SOAPHTTP residual adapter coalesce fixed. Loop 172 TX-IT-DATASOURCE Stage-1 fixed (Stage-2 starter adoption tetap terbuka sebagai keputusan keseragaman). Loop 173 AUTH-LOCKOUT-ORPHAN-001 fixed (delete branch). Loop 174 residual atomisitas ticket support fixed (scope-ulang dari SUPPORT-TICKET-IDEMPOTENCY-001 yang sudah tutup loop 157). Loop 175 residual starter idempotency (failed-cache 24h + leak in-progress) fixed. Loop 176 TXN-FILTERED-JPQL-SLICE-001 fixed. Loop 177 AUTH-CONVERTER-002 fixed (premise-false; wiring eksplisit). Loop 178 AUTH-CONVERTER-003 fixed (hybrid cc-token + trusted service-account). Loop 179 MDC-KAFKA-RESTORE-001 fixed (snapshot interceptor). Loop 180 SPLITBILL-NEVER-SEND-001 fixed (deliberate no-op; wire-up = follow-up). Loop 181 CICD-JAVA-TEST-GATE-001 fixed (GOALS uns-skip; pilot PipelineRun live = langkah ops). Loop 182 OBS-LEGACY-COMPOSE-001 fixed (retire + static subset). Loop 183 CICD-PUSH-SCOPE-001 fixed (residual: prune live + keputusan promosi prod). Loop 184 PLAT-DATAGRID-BASE-001 fixed (delete-base; tiket CACHE-PROD-MTLS-MISMATCH-001 baru). Loop 185 CACHE-PROD-MTLS-MISMATCH-001 fixed (Option S strip; enablement = follow-up). Loop 186 CICD-RHACS-TOKEN-001 in-repo fixed (residual: Central config + live proof, urutan wajib). Deferred scope tidak berubah. |
| **Last Updated** | 2026-12-26: live bootstrap non-prod sandbox2214 selesai (OCP 4.22.27, 15 node Ready (3 control-plane + 12 worker; us-east-2a min 3; autoscaler may converge): operator/data/messaging/identity/workloads/Service Mesh 3.4 aktif; Kyverno HA + signed-image Enforce, RHACS admission Enabled/Fail, APIServer encryption/aesgcm + audit WriteRequestBodies aktif; Tekton 1.25 + TAS Securesign/Rekor Ready + Chains transparency aktif, RHACS m2m mapping verified; 3scale APIManager Available=True (5 routes edge/Redirect), OAuth Keycloak OIDC only, FIO/CSO/SPO + FileIntegrity active, VSO + Vault HA/DR live (3-node Raft awskms auto-unseal, S3 SSE-KMS snapshot, DR restore drill PASS, root token revoked), VaultStaticSecret `redhat-registry-pull` synced from Vault KV; compliance scan final 477 PASS/2 FAIL/43 MANUAL (all four node scans CIS/PCI COMPLIANT; master audit MachineConfig rolled, allowedRegistriesForImport + registrySources.allowedRegistries configured (MCP master+worker Updated True), all MachineSets EBS encrypted, Logging 6.6/LokiStack audit forwarding Ready, RHACS matcher initialized + registry.redhat.io integration, image-scan smoke Succeeded; only remaining fail API audit-log-path scanner false negative); `payu-dev` 32/32, `payu-sit`/`payu-uat` 33/33, `payu-preprod` 35/35 deployment Ready; CNPG 3/3 healthy; realm `payu` imported + client secrets synced; snapshot 2026-12-18 di bawah adalah historis. |

> **Snapshot historis sandbox147 (2026-12-18)**: OCP 4.22.25, 8 node Ready, worker MCP `Updated=True 5/5`, `payu-dev` 32/32 deployment Ready (web-app live `1.18.164`), Playwright E2E 464/464 hijau di 4.22.25 pada web-app `1.18.163`, `payu-sit`/`payu-uat`/`payu-preprod` 33/33 deployment Ready, CNPG 3/3 healthy. Snapshot ini berlaku untuk cluster sandbox147 dan bukan status cluster aktif sandbox2214.

## 🎯 Grill FLOWS.md — Global Bank/E-Wallet Best Practice (2026-08-28)

> **Sumber grill**: `docs/product/FLOWS.md` (41 flow aktual + 10 IMP) vs **industri global** — Stripe/Adyen idempotency & HMAC (Context7 `/stripe/stripe-node` `StripeIdempotencyError` + `/websites/adyen` `idempotency-key` ≤64 UUID + HMAC SHA256), Plaid webhook JWT ES256 `request_body_sha256` (Context7 `/websites/plaid_api`), PSD2 RTS Art 5 Dynamic Linking + FAPI 2.0 WYSIWYS, POJK 11/POJK.03/2022 MFA, PADG BI 24/7 & PBI 23/6 BI-FAST, ISO 20022 `pacs.008→pacs.002→camt.053`, FATF R10/R16 risk-based, PCI-DSS 4.0, UU PDP 27/2022 + Next.js BFF `httpOnly+secure+sameSite` (Context7 `/vercel/next.js`). Verifikasi **internet**: web_search diblok provider DC-IP — fallback Context7 terverifikasi (Stripe 64k snippets, Adyen 74k, Plaid 6.3k). Verifikasi **code**: CodeGraph `WalletGrpcAdapter.transferBalance` atomic 1-hop, `JournalEntry.isBalanced()`, `StatementService` `balance_after`, `NotificationService` fallback, `VelocityGuard`+`RiskEvaluationPort`, `Argon2PasswordEncoder(16,32,1,4096,3)` — bandingkan gap `FLOWS.md:1938` IMP-1,2,5 DONE 1.10.53 vs IMP-3,4,6,7,8,9,10 masih **TARGET**.

> **Kesimpulan grill**: PayU **MVP Core 70% global-compliant** — transfer atomic, lifecycle idempotency natural key, OIDC PKCE BFF, escrow & reconciliation sudah bank-like. **Belum 100% bank-grade production** sampai 7 TARGET tertutup — prioritas keamanan dana (IMP-7,8,10) → integritas buku (IMP-9,6) → akurasi audit (IMP-3) → reliability (IMP-4). Detail per-IMP di backlog P1 di bawah — implementasi wajib refer ADR terkait.

---

## ⏸️ Deferred Scope

| Key | Item |
| READY-061 | Mobile app (seluruh `frontend/mobile`) — ditunda dari MVP/production gate sampai diaktifkan product owner. Jangan kerjakan upgrade/bug/test mobile. |
| PROD-035 | Mobile idempotency durability (SecureStore 2048B limit) — deferred bersama mobile |
| PROD-038 | Mobile money precision (JS `number` untuk amount) — deferred bersama mobile |
| LLM-HARDEN-001 | LLM/RAG + guardrails ([ADR-0067](../adr/0067-llm-integration-for-payu-services-standard.md) DEFERRED NO-GO, B4.6 2026-08-24) — no code; re-evaluasi saat GPU quota `payu-mlops` + demand tervalidasi + pgvector approved. |
| AUTH-REALM-ROLES-002 | Client `payu-mobile` belum membawa scope `roles` — assign scope yang sama saat mobile diaktifkan kembali (READY-061). `payu-gateway` dikecualikan: client-nya tak pernah menerima token user (flow mati; gateway memvalidasi `realm_access` dari token web yang melintas). `payu-backend` dikecualikan permanen: client service, role user realm tidak boleh menunggangi token service. Ref: AUTH-REALM-ROLES-001 (L-520). |
| AUTH-REALM-ROLES-003 | Seed journey-user sit/uat belum lengkap: user KC ada, tapi account-service tak punya user/account/wallet dan atribut KC `accountId` kosong — dashboard sit memakai path `account-<sub>` fallback dan wallet/analytics 403. Lengkapi seed (V113-equivalent per-env + atribut `accountId`) agar data dashboard sit/uat termuat. Ref: L-520. |
| AUTH-CONVERTER-001 | Batch rebuild Tekton 18 consumer terhubung security-starter untuk mengambil fix case-insensitive `derivePermissions` (KeycloakJwtAuthoritiesConverter) — saat ini code-only di repo, belum live di image service mana pun. Verifikasi per-service: token principal ADMIN menerima turunan permission (`hasAuthority('read:*')` 200). |
| PITR-DRILL-001 | **CNPG PITR live + drill PASS sandbox2214 (2026-12-27)**: barman-cloud plugin `enabled: true` di base + upgrade operator **v0.16.0** (instance-sidecar restore hooks untuk CNPG 1.31) + ObjectStore per env ke S3 `payu-database-backups-869675794759-9l5kc` (SSE-KMS, prefix per env); CCO CredentialsRequest `payu-db-backup-*` me-mint `payu-backup-s3`; ScheduledBackup volumeSnapshot + plugin barman harian (`payu-database-barman-daily`) aktif di dev/sit/uat/preprod (manifest prod siap); manual plugin backup completed dev `20261227T000316` dan sit/uat/preprod `20261227T000957`; restore drill non-destruktif `scripts/backup-dr/dr-cnpg-pitr-restore.sh --env dev --target-time 2026-12-27T00:06:00Z` **PASS** (36 database, `pg_is_in_recovery=f`, `payu_wallet` ada). Sisa: quorum `synchronous_commit`/RPO=0. | ADR-0031 |
| PLAT-ENV-ISOLATION-001 | ✅ **Closed live 2026-12-27**: promotion overlays (sit/uat/preprod/prod) render zero static Secret docs and 14 env-scoped VaultStaticSecret each (`payu/<env>/...`), 56 VSS `SecretSynced=True` live; static secrets and ESO client-secret generators removed; Vault KV seeded from live values (prod strong random) by `scripts/seed_payu_vault_secrets.py`; NetworkPolicy `allow-payu-namespaces-to-postgres` now selects real CNPG pods (`app.kubernetes.io/name: postgresql`, `cnpg.io/cluster: payu-database`). Ref: L-530. |
| PLAT-KYVERNO-HA-001 | ✅ **Live verified 2026-12-26**: namespace `kyverno`, 4 controller 2/2 Ready (admission/background/cleanup/reports), 10 ClusterPolicies Ready; kustomize hook-free (`$patch: delete` 7 hook Job/Pod) + ConfigMap trusted CA disuntik CNO; `require-cosign-signature` aligned ke `signing-secrets.yaml` + Enforce; 120 digest image non-prod ditandatangani, positive/negative admission + rollout 4 env terverifikasi. Ref: L-530. |
| CICD-SECRET-001 | Provisioning secret registry Tekton di OCP 5.0.4 belum terdefinisi: 31 PipelineRun bind `secretName: dockerconfig`, `vault-ci-credentials.yaml` mendefinisikan VaultStaticSecret `redhat-registry-pull` (butuh Vault/VSO — absen di cluster ini), dan tak ada manifest Secret plain untuk keduanya; secret terikat run lain (signing-secrets, git-ssh-credentials, maven-settings) juga absen live. Keputusan: bind run ke output VaultStaticSecret setelah Vault/VSO live (trigger objektif), atau definisikan Secret manifest `dockerconfig`. Test buildah kini mem-pin binding `dockerconfig` seluruh PipelineRun (universal assert, loop 12); rename massal 31 run ke `redhat-registry-pull` adalah bagian penyelesaian tiket ini. **Sandbox 2026-12-26**: Vault HA live; VaultStaticSecret `payu-cicd/redhat-registry-pull` `SecretSynced/Healthy/Ready` from Vault KV `secret/payu/cicd/redhat-registry` (hash matches cluster pull-secret; no static secret in Git); runtime seed superseded by Vault-backed sync. Ref: L-531. |
| CICD-PUSH-SCOPE-001 | ✅ **Scope diperbaiki (loop 183)**: binding `system:image-builder` di `payu` dihapus dari manifest + `"prod"` dihapus dari `when` promote-image (`deploy-pipeline.yaml`, `rollback-pipeline.yaml`) — kedua sisi bersama karena satu sisi saja drift (binding tanpa when = privilege mati; when tanpa binding = step Forbidden). Test kontrak kini mem-pin daftar 4 namespace non-prod + when-values + operator kedua pipeline. **Residual terbuka**: (1) prune live terverifikasi 2026-12-18 di sandbox147 — `oc get rolebinding -n payu` tidak memuat `payu-cicd-pipeline-image-builder` (hanya binding default `system:image-builders`); (2) keputusan director: promosi prod otomatis vs manual `oc tag` permanen (runbook kini mewajibkan mirror manual SEBELUM writeback — tanpa itu Argo sync pin tak ter-pull). Ref: L-702. |
| CICD-PYTEST-DEPS-001 | ✅ **Fixed di spec (loop 17–18)**: task Tekton `pytest` (satu copy kanonik `tasks/pytest-task.yaml:42`) kini menginstall `pytest pytest-html faker aiosqlite pytest-cov` — faker untuk factories analytics+kyc, aiosqlite wajib oleh engine fixture async SQLite kyc (analytics hanya URL — tak pernah ter-trigger), pytest-cov agar addopts `--cov` terparse di image Tekton (gap pre-existing). Tak satu pun masuk requirements runtime. Bukti lokal: analytics 209P/1S dan kyc penuh **161P/1S cov 82.57%** (venv py312; conftest kyc men-stub paddle/torch sehingga suite runnable tanpa model berat); **bukti in-cluster menunggu controller Tekton terpasang** (TaskRun di ubi9/python-311 belum terverifikasi). Ref: L-536, L-537. |
| CICD-RHACS-TOKEN-001 | ✅ **Closed live 2026-12-26** — Central M2M mapping added to existing `KUBE_SERVICE_ACCOUNT` config via `scripts/configure-rhacs-m2m.sh` (issuer `https://kubernetes.default.svc`, audience `central.stackrox.io`, SA `payu-cicd/rhacs-ci` → role `Continuous Integration`); token exchange verified roles/access; projected SA token (600s) menggantikan secret long-lived di ketiga task RHACS (kedua copy tasks/+catalog/ byte-identical), scan kini strict (swallow dihapus; check mempertahankan capture status+result yang fail-closed), SA `rhacs-ci` kanonik tunggal di `catalog/` ter-bind ke 34 PipelineRun contoh + subject RBAC argocd/litmus/image-builder (prod tetap tanpa binding, loop 183), ExternalSecret `roxctl-api-token` dihapus. **Historical loop-186 residual (closed live 2026-12-26; RHACS enforces one config per issuer so the config-controller config is extended instead of a declarative secret):** (1) konten Central `rhacs-m2m-config` (issuer+audience `rhacs-ci`+subject SA → role Continuous Integration) WAJIB live SEBELUM tree tekton disinkronkan — bila tidak, scan strict fail-close semua pipeline (401); (2) bukti live: satu per-service PipelineRun hijau end-to-end + satu manual deployment-check TaskRun; (3) revoke Vault `payu/acs/roxctl-api-token` + konfirmasi ESO menghapus Secret live. Ref: L-705. |
| OBS-LEGACY-COMPOSE-001 | ✅ **Fixed (loop 182)**: suite legacy `test_monitoring_alerting.py` (24 test: 22 live-stack terhadap root `docker-compose.yml` yang sudah terhapus + 2 skip permanen) dipensiunkan — retarget podman mustahil karena `podman-compose.yml` tak mendefinisikan kelima service monitoring (membutuhkannya = membangun stack baru; trigger tiket tak terpenuhi). Subset statis unik dipertahankan di `test_local_monitoring_config.py` (7 pin: 16 job prometheus legacy ⊆ suksesor, grup alert, loki retention, datasource grafana, alertmanager route/receivers, promtail, provisioning dashboards). Drop eksplisit: assertion `retention.time` (flag CLI container, tak ada di yml suksesor) + assertion live-stack (target tak ada). Catatan jujur: config lokal kini orphan (tak di-mount compose mana pun) — pin mengunci artefak, bukan stack berjalan. Ref: L-534, L-701. |
| TX-IT-DATASOURCE-001 | ✅ **Transaction + wallet + auth + billing fixed (loop 20–23)**. **Residual Stage-1 ✅ (loop 172)**: harness IT investment diselaraskan pola loop 20–24 (shared `InvestmentTestConfig` try @ServiceConnection + mock JwtDecoder; `InvestmentIntegrationTest` tak lagi ContainerInitializer manual) — mode dockerless 6 skipped hijau; mode kontainer BELUM terverifikasi di host tanpa runtime. **Stage-2 terbuka (keputusan keseragaman, bukan defek)**: adopsi `datasource-starter` ke profil prod investment = migrasi config prod tersendiri (pom + tulis ulang application.yml & 6 profil env dari blok ganda plain+dead-`primary` ke `spring.datasource.primary.hikari.*`, unifikasi kontrak env `DATABASE_*` vs `DB_*`); binding plain-props saat ini fungsional setara (Boot autoconfig; profil `container` yang ter-deploy memang menonaktifkan starter). Ref: L-542, L-691. |
| ANALYTICS-IDEMPOTENCY-001 | ✅ **Fixed (loop 17)**: kedua handler (robo-advisory, fraud-score) kini capture body sekali dan meneruskannya ke lookup **dan** store (sebelumnya store tanpa body → key divergen, cache tak pernah hit untuk body non-kosong); test kontrak membuktikan kesetaraan request_body kedua panggilan. Ref: L-536. |
| ANALYTICS-COVERAGE-001 | ✅ **Fixed (loop 17)**: `--cov=src` → `--cov=app` di analytics+kyc pyproject (twin config) — terukur dari root repo maupun service dir (konteks Tekton); `fail-under=80` utuh. Akar masalah: source path relatif-cwd pada invokasi root. Ref: L-536. |
| INVESTMENT-BUY-CONFLICT-001 | P3 (deferred) | Duplikat konkuren POST finansial dengan `X-Idempotency-Key` sama ditolak interceptor 409 in-progress alih-alih menunggu lalu me-replay respons tersimpan: pembelian deposit sukses di backend (log "Deposit purchased successfully", reservasi wallet ter-commit, `totalBalance` naik) tetapi klien menerima 409 sehingga UI menampilkan error alih-alih toast sukses. Teramati identik pada provisioning akun investasi (POST create membalas 409 kosong padahal akun tercipta ACTIVE). Perbaikan di idempotency-starter berdampak fleet-wide untuk semua POST finansial — keputusan desain tersendiri (window tunggu, replay, single-flight per key). Sementara itu `investment-flow.spec.ts` mengkarakterisasi lewat efek backend (`/me` delta) dan wajib mengembalikan assertion toast `buySuccess` saat tiket ini selesai. Ref: L-742. |
| RLS-DECLARED-QUERY-TX-001 | P2 (deferred) | Risiko fleet sekelas LENDING-ACTIVE-PREAPPROVAL-EMPTY-001 (fixed 2026-12-13, lending-service:1.18.134): declared repository query methods (derived maupun `@Query` — 119 situs `@Query` di 46 file main sources, nol beranotasi `@Transactional` di level repository) yang dipanggil dari batas non-transaksional berjalan autocommit pada stack Boot 4/Spring Data 4, sehingga `TenantDataSource` melewati binding `SET LOCAL app.tenant_id` dan FORCE RLS mengembalikan nol baris secara diam-diam. **Slice lending SELESAI 2026-12-13** (lending-service:1.18.136): seluruh jalur declared-query lending diaudit — tiga situs tersisa diperbaiki (getPayLaterByUserId live 404→200, getRepaymentScheduleByLoanId, adapter credit-score menutup getCreditScoreByUserId + read di checkPreApproval) dengan satu IT RED→GREEN. **Slice wallet SELESAI 2026-12-13** (wallet-service:1.18.135): audit per-metode seluruh service wallet menemukan hanya SplitPaymentService yang non-transaksional — dua bacaan adapter diperbaiki (idempotency-key, status sweep) plus scoping SYSTEM pada reconcile scheduler; ditemukan dan diperbaiki dua bug bertumpuk tambahan di jalur yang sama (domain membuang @Version sehingga save reconcile selalu gagal detached; jurnal split memasang UUID preset + tidak mengisi balance_after NOT NULL sehingga setiap eksekusi berakhir RECONCILIATION_REQUIRED) dengan satu IT RED→GREEN; satu temuan audit tambahan (merge saveExecution mengosongkan tenant_id) diperbaiki sebelum deploy. Sisa fleet di luar lending+wallet tetap terbuka. **Update audit 2026-12-13 (L-770)**: account-service TERBUKTI BEKERJA live (`isAccountOwner` pada endpoint budgets 200 untuk pemilik sah; statement log menunjukkan binding per-query jalan — mekanisme pasti perbedaan runtime vs lending belum terisolasi, konfigurasi JPA identik); partner-service `findByClientId` non-SYSTEM tidak punya pemanggil produksi (jalur auth memakai varian SYSTEM yang sudah benar); billing/support/dispute/transaction memiliki jalur tersangka statis (billing getPaymentByReference, support list tickets, transaction SELESAI 2026-12-13 sebagai slice ketiga (transaction-service:1.18.159): adapter reference/idempotency reads + scheduler SYSTEM sweep reads (scheduled-transfer, reconciliation) + archival nightly (SYSTEM scan, sumber-tenant arsip, retry-safe) + split-bill/scheduled getters readOnly; empat bug laten archival ikut terangkat (version detached, @GeneratedValue-vs-assigned-id, metadata TEXT-vs-JSONB, JdbcTemplate ANY binding) — PaymentExpiryScheduler tetap limitasi terdokumentasi (tx panjang tunggal + validasi PreUpdate listener memblokir SYSTEM span); billing SELESAI 2026-12-13 sebagai slice keempat (billing-service:1.18.135): PaymentService NOT_SUPPORTED idempotency/referensi/reconcile + sweep subscription Option B (SYSTEM read + TransactionTemplate per-subscription) + jalur Kafka processScheduledCharge; kolom charged_at yang tak pernah dibuat migrasi apa pun ikut ditambah via V11 (charging subscription mati total sebelumnya); dispute SELESAI audit 2026-12-13 TANPA perubahan produksi (disposition L-773): ketiga service class-level `@Transactional` sehingga seluruh declared reads (refunds/disputes FORCE RLS) selalu dalam tx; tak ada pemanggil non-transaksional, scheduler, listener, atau NOT_SUPPORTED di modul; tabel chargebacks non-RLS; diff entitas-vs-DDL bersih dan profil test `ddl-auto: validate` sudah menangkap kolom fantom saat IT integration berjalan. support SELESAI 2026-12-13 sebagai slice kelima (support-service:1.18.75): `list()` tiket selalu kosong karena derived queries autocommit tanpa tx; `create()` meng-hardcode tenant `'payu'` sehingga INSERT melanggar WITH CHECK untuk pemanggil konteks-default (writer kini memakai `TenantContext.getTenantId()` kanonik). Dengan ini seluruh service FORCE RLS terdisposisi: lending/wallet/transaction/billing/support diperbaiki, dispute/account/partner terbukti sehat/tak-berpemanggil. Tersisa terbuka: propagasi tenant gRPC untuk panggilan tokenless asal scheduler (header tenant dibuang di gate autentikasi server + warn log; tiket GRPC-TENANT-PROPAGATION-001 ditutup wave-2 2026-12-13, L-775/L-776), dan **deploy PaymentExpiryScheduler redesign (transaction-service:1.18.161) tertunda**: kode selesai + IT hijau + audit APPROVE (L-777) tetapi token admin oc sandbox404 kedaluwarsa tanpa file kredensial di host — butuh login ulang showroom lalu build+push+rollout 1.18.161. Misteri varians runtime declared-query ANTAR-SERVICE SELESAI diinvestigasi 2026-12-13 (L-778): differentiator adalah `spring.datasource.hikari.auto-commit=false` di container yml account (pool non-autocommit → binder menembak tanpa tx Spring); assertion Hibernate bukan penyebabnya; pinning fleet-wide ditolak (write non-tx akan di-rollback diam-diam saat koneksi kembali ke pool) — anotasi eksplisit tetap idiom kanonik. Audit lanjutan: petakan pemanggil non-transaksional untuk declared queries pada tabel RLS per service, perbaiki per-situs (idiom repo: `@Transactional(readOnly=true)` di adapter/service) dan/atau tambah aturan ArchUnit (persistence adapter/service yang memanggil declared repo queries wajib transaksional), dengan tes Testcontainers non-superuser per situs yang diperbaiki (pola `LoanPreApprovalActiveQueryRlsTest`). Ref: L-765, L-768, L-769, L-770, L-771, L-772, L-773, L-774, L-777, L-778. |
| A11Y-BACKOFFICE-CONTRAST-001 | P2 (deferred) | Axe `color-contrast` serious pada build ter-deploy 1.18.161 di `/backoffice`: teks sider/menu fg `#82a491` di atas `#054d28` rasio 3.65:1 dan 2.93:1 (syarat 4.5:1), target `.ant-layout-sider-children`, `.ant-menu`, judul grup menu. Perbaikan milik stream poles tema/DashboardLayout (token menu/sider) — verifikasi ulang `a11y-audit.spec.ts` setelah deploy poles mereka; spek sengaja dibiarkan merah pada satu tes ini tanpa filter rule sampai hijau terbukti. Ref: L-756. |

---

## 🔴 Active Tickets

- **[BLOCKED: DEPLOY-ENV-001]** payu-dev → payu promotion gate — update 2026-12-17: **Playwright E2E full gate HIJAU 464/464 (13.5m, exit 0)** terhadap `payu-dev` (web-app `1.18.163`, restarts=0, `/api/health` 200 gateway UP); OCP 4.22.25 (upgrade chain 4.18.59→4.22.25 selesai) worker MCP `Updated=True 5/5`, 8 node Ready; `payu-dev` 32/32 deployment Ready; full gate hijau ulang **464/464 (13.5m)** di OCP 4.22.25 setelah sinkronisasi Keycloak client `payu-web-app`/`payu-backend` ke nilai `payu-keycloak-client-secrets` (L-813). Perbaikan: runtime OIDC issuer (`/api/config/public` + `useRuntimeOidcIssuer`), metadata title + penanda `data-hydrated="login|onboarding"` menggantikan title sebagai sinyal hidrasi, web-app 2Gi/CPU1/`NODE_OPTIONS=--max-old-space-size=1536`/probe timeout 5s (OOM heap ±489MB), locator E2E link/keyboard menunggu heading, fixture menunggu penanda hidrasi, dev config `X-E2E-Test: true`; CNPG dev overlay `barman-cloud enabled:false` sampai secret `payu-backup-s3` tersedia (L-812; instance-1 pulih Running, `ContinuousArchiving=True`, primary `-3`; CNPG reconcile restart primary tanpa switchover Ready 2/3 saat audit). **Sisa blocker promosi ke `payu` (production)**: namespace/backing-store prod belum dibootstrap dan MOP prod hard gates belum terpenuhi (CAB/CISO approval, Argo Rollouts canary + AnalysisTemplate, RHACS signature/provenance/SBOM, Vault HA/backup, Argo sync window); repo tidak memiliki suite/config Cypress (gate E2E repo = Playwright). Unblock: penuhi gate produksi eksternal lalu bootstrap/promote `payu` sesuai `INFRASTRUCTURE_DEPLOYMENT_PROD.md`.

## 🎯 Backlog Aksi (urut per priority — hanya OPEN)

### P1 — Quality & Reliability (In-Scope MVP) — Global Bank/E-Wallet Hardening (Grill FLOWS.md 2026-08-28)

> Grill FLOWS.md 2026-08-28 ✅ **ALL 7/7 P1 CLOSED 1.18.60-1.18.62** — IMP-7,8,10 (keamanan dana) → IMP-9,6 (integritas buku) → IMP-3 (audit) → IMP-4 (reliability) — 100% bank-grade global-compliant. Sisa `FLOWS.md#IMP-3,4,6,9,10` `TARGET→DONE` via verify existing `StatementService`/`NotificationService`/`VelocityGuard`/`WalletService`/`ProcessQrisPayment` (ponytail defer per-tier/CoA/camt.053 after metrics). Detail per-IMP di `CHANGELOG.md` `1.18.60-1.18.62`.

No open P1 — 7/7 CLOSED 1.18.60 (007) + 1.18.61 (008) + 1.18.62 (003,004,006,009,010) → `CHANGELOG.md` `1.18.62`.

### P2 — Defer (Out-of-Scope MVP, ADR-0023)

No open P2 — 8 items CLOSED 2026-08-12 (CB-008/011/017/022/024/025/031/036) → `CHANGELOG.md` `1.10.63`.

No open P3 — 3/3 CLOSED 1.18.63 (GLOBAL-WEBHOOK) + 1.18.64 (GLOBAL-RECON + GLOBAL-BFF) → `CHANGELOG.md` `1.18.64` — extended hardening 100%.

| Key | Domain | Item                                         | ADR Ref |
| :-- | :----- | :------------------------------------------- | :------ |
| —   | —      | _Legacy P3 kosong — items sebelumnya CLOSED_ | —       |

## 🔗 TokoBapak PayU Integration — Audit 2026-08-30 (Sisa OPEN)

No open — **5/5 CLOSED 1.18.77** (PAYU-TB-001..005 TokoBapak SNAP-BI E2E `partner-service` `tokobapak-mvp` `ACC_TOKOBAPAK_ESCROW`/`ACC_SELLER_*` seed `V23`/`V122` + `Keycloak tokobapak-mvp` + `SnapBiTokoBapakContractTest` 5/5 `4002501/4002502/2002500` idempoten `uq_snap_payment_partner_ref` + `payu_client.go` HMAC-SHA512 `SignForB2B`/`SignWithToken` `source/beneficiaryAccountNo` + `PAYU_BASE_URL http://payu-partner-service:8080` `payu-network` + `TOKOBAPAK_SNAPBI.md` HMAC `±300s` `4012504/4012506`) → `CHANGELOG.md` `1.18.77` — **TokoBapak BELUM → BISA bayar via PayU**.

## 🏦 Partner Service Production Readiness Gate

Status `partner-service` hanya Production Ready setelah seluruh gate memiliki bukti live. `PARTNER-001..006` CLOSED (2026-08-08).

No open gate — PARTNER-PROD-007..011 ✅ Selesai 1.18.9–1.18.21 → `CHANGELOG.md`.

> Local APIcast (profile `api-management`) tidak bisa authless — public edge butuh APIManager (cluster-level).

---

## 🚀 Platform Deploy Queue

| PLAT-DRIFT-001 | P3 | Env convergence | ✅ **dev/sit/uat converged di OCP 5.0.4** (bootstrap MOP selesai 2026-12-09/10: operator→data→messaging→identity→images→workloads→GitOps→mesh; sit/uat 33/33, dev 32 deployment + KEDA). Sisa: bootstrap `payu-preprod` (namespace saja) + prod (namespace + backing-store + approval `PROD-READINESS`). **Errata 2026-12-18**: `payu-preprod` sudah live 33/33 deployment Ready; sisa bootstrap `payu` (prod) + approval `PROD-READINESS`. Riwayat cluster lama 4.22 di PROGRESS. Errata 2026-12-13: pernyataan converged/live di atas berlaku untuk cluster OCP 5.0.4 pada 2026-12-09/10; pada cluster sandbox404 saat ini hanya `payu-dev` yang ter-deploy (sit/uat/preprod namespace-only) — sisa bootstrap baris ini tetap terbuka untuk cluster aktual. Errata 2026-12-17: pada cluster sandbox147 (OCP 4.18.59) belum ada namespace `payu-*` sama sekali — bootstrap MOP belum dijalankan. Errata 2026-12-17 (upgrade selesai): cluster sandbox147 upgrade ke OCP 4.19.58 selesai (MCP master 3/3 + worker 5/5 updated, 8 node Ready) tetapi masih belum ada namespace `payu-*` — bootstrap MOP belum dijalankan. Errata 2026-12-17 (bootstrap parsial): bootstrap MOP sudah dimulai — 8 namespace `payu-*` dan operator inti (CNPG/AMQ Streams/AMQ Broker/keycloak/ESO/3scale/compliance) `Succeeded`; data/messaging overlay dev diterapkan (CNPG setting up, AMQ Broker Ready=True); belum ada workload PayU live. Errata 2026-12-17 (dev live, E2E gate blocked): `payu-dev` 32/32 deployment Ready (health 200 gateway UP, SSO realm `payu` imported, Flyway account v27/wallet v39); Playwright chromium 216 passed / 17 failed / 231 not run (timeout 900s); belum ada workload PayU di `payu`/sit/uat/preprod; promosi `payu` terblokir E2E + hard gate produksi. Errata 2026-12-26: cluster aktif adalah sandbox2214 (OCP 4.18.59) dengan 0 namespace `payu-*` dan 0 operator PayU; seluruh pernyataan dev/sit/uat/preprod live di atas adalah snapshot historis sandbox147 (2026-12-18) dan tidak berlaku. Errata 2026-12-26 (live bootstrap selesai): sandbox2214 OCP 4.22.27, 9 node Ready (3 control-plane + 6 worker), non-prod 4 env bootstrapped (dev 32/32, sit/uat 33/33, preprod 35/35, CNPG 3/3, Keycloak/realm Ready, mesh Healthy, Kyverno/RHACS/compliance live); sisa bootstrap/approval `payu` (prod) + `PROD-READINESS`. |
| DEPLOY-010 | — | 3scale APIManager **live sandbox (`Available=True`)** via `3scale-sandbox` overlay + bootstrap script; prod deployment still gated on Vault-managed secrets and external HA DB/Redis | `docs/operations/INFRASTRUCTURE_DEPLOYMENT.md#Current Known Gates` |
| SEC-020 | — | Remediate CIS platform failures | 🟢 Live 2026-12-26: suite `cis-compliance` di `openshift-operators` DONE NON-COMPLIANT (**477 PASS / 2 FAIL / 43 MANUAL**); semua node scan CIS/PCI **COMPLIANT**; `master-audit-rules-machineconfig.yaml` + MCP master rollout, `allowedRegistriesForImport` + `registrySources.allowedRegistries` (MCP master+worker `Updated=True`), semua MachineSet root EBS encrypted, Logging 6.6/LokiStack + `ClusterLogForwarder` audit forwarding Ready dan log `application`/`infrastructure`/`audit` terverifikasi; satu-satunya fail tersisa `openshift-api-server-audit-log-path` (live configmap sudah set `/var/log/openshift-apiserver/audit.log`; false negative scanner rule, CIS+PCI duplicate); APIServer `encryption.type=aesgcm` + `audit.profile=WriteRequestBodies` applied; residual gates eksternal di `INFRASTRUCTURE_DEPLOYMENT.md#Current Known Gates` |
| PLAT-CIS-PCI-001 | ✅ **Closed 2026-12-26**: `scans.yaml` + tailored profile diselaraskan ke `openshift-operators`; suite live mem-bind `ocp4-cis-node`, `payu-cis`, `ocp4-pci-dss-4-0`, `ocp4-pci-dss-node-4-0` (`autoApplyRemediations: false`); hasil scan tercatat di PROGRESS/CHANGELOG, residual CIS/PCI di SEC-020. Ref: L-527. |
| PLAT-DATAGRID-BASE-001 | ✅ **Fixed (loop 184, delete-base/standalone-only)**: CR Infinispan operator + network-policy-nya dihapus dari `data/base` (tak pernah ter-render env mana pun — webhook operator panic di cluster; standalone StatefulSet adalah topologi nyata kelima env sejak migrasi disengaja 2026-08), dead CR patches di uat/preprod/prod dibersihkan (loop-9 luput), header 5× standalone + dev overlay + MOP + README cache-starter dikoreksi ke realita standalone. Test kontrak kini mem-pin: kelima env + base + common render tanpa CR operator. Residual terkait: CACHE-PROD-MTLS-MISMATCH-001. Ref: L-528, L-703. |
| CACHE-PROD-MTLS-MISMATCH-001 | ✅ **Fixed (loop 185, Option S strip)**: prod kini plain Hot Rod di kedua jalur render (root `prod-plain-cache` transplantasi sit + 18 per-service loop46+strip) — kontrak test baru mem-pin USE_SSL=false literal, nol env auth/trust/key, nol volume TLS (by name), server-list hadir. **Sign-off interim tercatat**: plain-in-prod diterima sebagai state interim paritas empat env lain + selaras anotasi `plain-2026-08-04` yang sudah terdeklarasi; promosi prod tetap ter-gate PROD-READINESS sampai enablement mTLS (tiket berikut) atau penerimaan risiko tertulis director. Ref: L-704. |
| CACHE-PROD-MTLS-ENABLEMENT-001 | P3 | Enablement mTLS cache prod (follow-up loop 185): Vault HA + VSO live dan **real CA/server/client TLS + PKCS12 material sudah di-seed ke Vault** (`cache/server-tls`, `cache/client-tls`, `cache/client-ca`; VSS `payu-cache-server-tls`/`payu-cache-client-tls`/`payu-cache-client-ca` synced) untuk sit/uat/preprod/prod. Remaining: resurrect Infinispan CR, server TLS/auth di `infinispan.xml`, flip prod workloads dari plain Hot Rod (`USE_SSL=false`) ke mTLS setelah operator webhook path aman. Tanpa ini prod tetap plain Hot Rod (interim loop 185). |
| PLAT-RHACS-ADMISSION-001 | ✅ **Closed live 2026-12-26**: Central `payu-central`/SecuredCluster `payu-secured-cluster` v5.0.2 `Available=True`; Central `PolicyValidated=True` hanya PayU privileged-container policy yang punya enforcement actions (scope sit/uat/preprod/payu), 0 default policy enforcement; admission `Disabled/Ignore` → `Enabled/Fail` diterapkan live, negative privileged pod ditolak `policyeval.stackrox.io` (break-glass annotation), rollout normal sit sukses; manifest + test di-flip bersama. Terkait SEC-020. Ref: L-529. |
| CICD-CHAIN-TLOG-001 | ✅ **Closed live 2026-12-26**: Tekton Pipelines 1.25 (`pipelines-operator.yaml` channel pipelines-1.25) + RHTAS `Securesign` (`trusted-artifact-signer`) Ready via `rhtas-sandbox` overlay (Noobaa OBC attestations + CNPG 3/3 + Redis 3/3 + TUF CephFS + Rekor/Fulcio/Trillian/CTLog/TSA 3x); `pipelines.yaml` `transparency.enabled: "true"` applied; smoke TaskRun `chains-smoke` Succeeded with `chains.tekton.dev/signed=true`, transparency URL Rekor `logIndex=0`, Rekor treeSize=1. Strict verification gap closed at provenance/rekor level; SLSA L3 hermetic/reproducible remains target/partial. Ref: L-529. |
| PROD-READINESS | — | Argo Rollouts, production storage, Vault HA/DR, approvals, and signed-image admission evidence | 🟡 Partial 2026-12-27: Vault HA/DR closed; VSO-backed promotion secrets ready (14 VSS + 14 secrets in `payu`, strong generated values incl Keycloak admin); 30/30 prod overlay image digests + cosign `.sig` tags pre-staged in `payu` ImageStreams; all prod overlays server dry-run OK; signed-image admission Enforce evidence live; ODF production storage live; **Argo Rollouts controller live** via GitOps `RolloutManager` `payu-rollouts` (HA 2/2 Ready, Red Hat `argo-rollouts-rhel9` image) and prod overlay renders 29 blue-green `Rollout` + `AnalysisTemplate payu-rollout-health` + Rollout-target HPAs (server dry-run OK; controller/AnalysisTemplate/NetworkPolicy verified); remaining CAB/CISO approval + prod bootstrap decision. `docs/operations/INFRASTRUCTURE_DEPLOYMENT.md#Current Known Gates` |
| ACCOUNT-TENANT-USERNAME-001 | — | Username masih global-unique (V1, tak pernah di-drop) → `existsByUsername` adalah oracle eksistensi lintas-tenant dan menghalangi username sama di tenant lain. Per-tenant username butuh Flyway composite `(tenant_id, username)` + predikat eksplisit seperti blind-index (loop 25). Keputusan produk: apakah username memang identifier platform-global? Ref: L-544 (F2). |
| ACCOUNT-BLINDINDEX-REINDEX-001 | — | Backfill `email_hash`/`phone_number_hash` (users, V105) dan `nik_hash` (profiles, V115) untuk baris legacy NULL-hash via aplikasi (plaintext ter-dekripsi → HMAC → update): migrasi SQL tak bisa menghitung HMAC. Wajib sebelum data prod diterapkan ke constraint; sampai itu, baris legacy tak ter-cover unique index parsial maupun cek service (loop 28 C9). |
| IDEMPOTENCY-PARTNER-PATH-001 | — | partner-service: semua 8 handler `@Idempotent` di luar `/api/**` (inert). Putuskan pattern (`/**` lokal vs starter multi-pattern vs configurer manual) + konfirmasi format `X-Idempotency-Key` integrator SNAP-BI eksternal sebelum validasi UUID menyala. Matriks: `docs/roadmap/IDEMPOTENCY_AUDIT.md` (loop 43). |
| IDEMPOTENCY-CALLER-FIX-001 | — | Residual loop 44: caller mutasi budgets (`BudgetController` POST/PUT `@Idempotent`) belum teridentifikasi — web-app read-only, mutasi di "account-service console" eksternal. Identifikasi caller + pastikan kirim UUID key sebelum account-service rebuild dengan starter baru. (Bagian lain tiket ini selesai loop 44: header register onboarding, fallback `generateUUID`, derive UUID `WalletSettlementAdapter`, pencabutan `@Idempotent` callback disbursement.) |
| IDEMPOTENCY-GATEWAY-CALLBACK-001 | — | Callback eksternal via gateway terblokir dua lapis untuk `/api/v1/disbursements/callback`, `/api/v1/payments/va/callback`, `/api/v1/transactions/interbank/callback`: AuthorizationFilter 401 (tak ada di `PUBLIC_ENDPOINTS`) + IdempotencyFilter 400 (prefix finansial tanpa pengecualian callback). Jalur ter-deploy kini langsung ke transaction-service (ClusterIP + HMAC `CallbackSignatureFilter`). Putuskan bila ingress eksternal via gateway dimaksudkan: pengecualian callback di kedua filter (+ response-filter) selaras pola SNAP token. |
| PRODUCT-DUPLICATE-409-001 | — | Duplikasi product code saat ini 400 (`IllegalArgumentException`); semantik REST yang sewajarnya 409 CONFLICT belum diputuskan. Putuskan kontrak (400 dipertahankan vs ConflictException→409) sebelum mengimplementasikan (loop 33 C5). |
| LOGGING-WEBFLUX-MDC-001 | — | MDC WebFlux twin hanya sinkron: `CorrelationIdWebFilter`/`TraceIdWebFilter` memakai `doFirst`/`doFinally` pada thread subscribing — pipeline async (thread-switch di dalam chain) kehilangan MDC di handler dan membocorkannya di thread subscribing (`doFinally` remove di thread yang salah). Javadoc lama filter mengklaim sebaliknya ("MDC in each signal via contextWrite + deferContextual") — sudah dikoreksi jujur loop 63, perilaku async-nya sendiri belum diperbaiki. Dormant hari ini (tidak ada service deduksi REACTIVE — semua pembawa WebFlux compile-scope juga membawa servlet starter). Fix bila diaktivasi: propagasi MDC per-signal sejati (operator kontekstual baca-tulis per sinyal / ThreadLocalAccessor) + tes async; evaluasi ulang saat ada service WebFlux murni pertama. Observasi karakterisasi loop 63. |

## 📋 Open Findings — Sisa OPEN Only (FIXED → CHANGELOG/PROGRESS)

### Audit 2026-10-09 — Live Web-App CRUD + Infra Sweep (REMEDIATED 2026-10-09)

> Run: sweep 24 rute customer + 9 rute backoffice via `https://payu-dev.apps.fajjjar.my.id`, probe ~35 endpoint read, eksekusi mutasi nyata, spot-check 5 database, scan log 24h 26 service. 15/16 tiket FIXED + deployed (`web-app 1.18.127`, backend `1.18.126` — detail + bukti di `CHANGELOG.md [Unreleased]`); sisa 1 tiket = env imperative (tx Redis, promo topic) → konvergen git via `PLAT-DRIFT-001` (Platform Deploy Queue).

| Key            | Pri | Temuan                                                                                                                                                                               | Bukti                                                                                                                                                                                                           | Sisa                                                                                                                      |
| :------------- | :-- | :----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | :-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | :------------------------------------------------------------------------------------------------------------------------ |

**Catatan keputusan (tanpa tiket):** `ACCT-BAL-001` — `payu_account.accounts.balance` tidak punya writer runtime (hanya seed `V113`); keputusan: **wallet-service adalah satu-satunya sumber saldo**, kolom lama dibiarkan dormant (dipertahankan untuk pelaporan historis). `PORTAL-LOG-001` — access log Quarkus dinyalakan; 0 baris = api-portal tidak menerima trafik (terbukti idle, bukan buta).

> Aturan: section ini hanya untuk temuan yang masih OPEN. Seluruh temuan ✅ FIXED/CLOSED sudah dipindah ke `CHANGELOG.md` `1.12.0`/`1.13.0`/`1.13.70` dan `PROGRESS.md`. Jangan tambahkan baris duplikat yang sudah ada di Backlog Aksi / Platform Deploy Queue.

### Audit 2026-10-09 — Ponytail Dead-Code Sweep (EXECUTED, commit `941041f8c`)

> Run: whole-repo ponytail-audit (delete/stdlib/native/reuse/yagni/shrink) — grep konsumen termasuk test, fixture, dan referensi dinamis. Eksekusi "hapus yang aman": **-3.080 baris, +6, 0 perubahan perilaku**. Bukti: `tsc --noEmit` 0 error; vitest 1126 lulus / 23 gagal = baseline pre-existing identik (42 test hilang = file mati yang dihapus); `next build` compiled successfully.

| Key      | Pri | Temuan                                                                                                                                                                                                                                                                                                    | Aksi                                         | Bukti                                                                                |
| :------- | :-- | :-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | :------------------------------------------- | :----------------------------------------------------------------------------------- |
| PONY-001 | P3  | 5 komponen dashboard + barrel `components/dashboard/index.ts` tak direferensikan (BudgetTracking, SpendingInsights, FinancialHealthScore, InvestmentPerformance, StatsCharts) — dashboard asli hanya render BalanceCard/QuickActions/TransferActivity                                                     | ✅ DELETED (+5 file test)                    | grep consumer = 0; `DashboardPage.test.tsx` mem-mock barrel stale (mock dibersihkan) |
| PONY-002 | P3  | Hook mati `useBudgets` (0 consumer) dan `useAntdMessage` (digantikan `lib/notify`, 24 consumer)                                                                                                                                                                                                           | ✅ DELETED (+barrel `hooks/index.ts` + test) | grep 0 consumer                                                                      |
| PONY-003 | P3  | `mutation-config.ts`: 4 const internal (`defaultRetryDelay`, `financial/nonFinancial/readOnlyMutationConfig`) diekspor tanpa perlu                                                                                                                                                                        | ✅ SHRINK — export dilepas                   | hanya `MutationPresets` publik                                                       |
| PONY-004 | P3  | `a11y.tsx` `visuallyHidden` + `useA11yAnnouncer` tanpa consumer                                                                                                                                                                                                                                           | ✅ DELETED (+properti `a11yUtils` dibuang)   | `a11yUtils` sendiri tetap (FeedbackWidget pakai `useFocusTrap`)                      |
| PONY-005 | P3  | 3 alias icon mati (`BellRing`, `Inbox`, `Send`) dari 127 alias                                                                                                                                                                                                                                            | ✅ DELETED (127→124)                         | grep boundary word                                                                   |
| PONY-006 | P3  | `validateUUID` tanpa consumer; `generateUUID` hanya internal                                                                                                                                                                                                                                              | ✅ DELETED / SHRINK                          | `assertUUID` yang dipakai service                                                    |
| PONY-007 | P3  | ~~25 type export mati di `src/services/*.ts`~~ — **FALSE POSITIVE**: audit awal memakai regex yang mengabaikan referensi ter-qualify (`WalletService.UpdateCardRequest`) dan pemakaian dalam-file; script sempat hapus, `tsc` langsung error 5, `src/services/` di-restore, audit ulang = **0 type mati** | ❌ TIDAK DIHAPUS (dibatalkan)                | `git checkout -- src/services/`; script ulang dengan pola benar → nol                |
| PONY-008 | P3  | `backend/shared/python-logging/` tanpa consumer in-repo                                                                                                                                                                                                                                                   | ✅ DELETED                                   | tak ada FastAPI service yang depend                                                  |
| PONY-009 | P3  | ~~`useWebSocket`/`useAnalyticsWebSocket`~~ (degrade ke REST karena WS server belum ada)                                                                                                                                                                                                                        | ✅ SELESAI 2026-10-13 lewat `WEB-OS-008` — hooks kini tersambung ke server live (bukan dead code; consumer nyata) | `analytics/page.tsx` Live Update badge + REST fallback |
| PONY-010 | P3  | `shared/flyway/migrations/` sebagai "Source:" origin untuk migration per-service                                                                                                                                                                                                                          | ⏳ TETAP (dokumentasi, bukan dead code)      | comment origin di auth/billing/fx/…                                                  |

**Catatan:** koreksi utama audit repo-wide = jangan andalkan regex tunggal; `tsc` adalah jaring terakhir sebelum hapus type/export (dua kali menyelamatkan: qualified-ref + same-file usage).

### Audit Arsitektur 2026-08-13 — Sisa Sistematis

No open findings.

### Audit 2026-08-16 — Deep Quality (sisa OPEN)

No open findings.

### Audit 2026-08-18 — Web ↔ Gateway ↔ Backend Cross-Layer (hanya OPEN)

No open findings — GW-ROUTING-003/BE-BIO-001 + BE-SUPP-001 CLOSED 1.13.69 → `CHANGELOG.md` `1.13.69`.

### Audit 2026-08-17 — Backend + Web (38 findings CLOSED 2026-08-18 → CHANGELOG `1.12.0`)

No open findings — 38/38 FIXED 1.12.0.

### Audit 2026-08-18 — DX Engineering (hanya OPEN)

No open findings — `DX-TS-BRANDED-001` + `GW-CONCUR-001` CLOSED 1.13.8 → `CHANGELOG.md` `1.13.8`.

### Audit 2026-08-21 — Quality Engineer Swarm (Backend + Web-App)

No open findings — 20/20 CLOSED 1.13.70 → `CHANGELOG.md` `1.13.70` (swarm 5 agents + codegraph + Context7, P0 clear, sisa ponytail deferred di P1 harden).

### Audit 2026-08-25 — CI/CD & Platform Health (hanya OPEN)

No open findings — `ARGOCD-SYNC-001` `data-*` `OutOfSync Healthy` + `Unknown` during rotation **CLOSED 1.18.53** `verify-argocd-sync.sh` PASS → `CHANGELOG.md` `1.18.53`.

Catatan sesi 2026-08-25: failure PipelineRun lama di `payu-cicd` (gateway-service-build-w8n7r/d78wt, web-app-build-56jr4/qpn4t, transaction-service-build-rpn86/76564) sudah disulih run hijau (`gateway-service-build-hq6pw`, `web-app-build-c7z4h` — tag 1.18.46, 15/15 tasks) dan dihapus dari cluster; akar masalahnya diperbaiki di `672b247c9` + `1b6133d4e`. Tidak perlu entri terpisah.

### Audit 2026-08-26 — Web Login & Onboarding (sisa OPEN saja; FIXED → CHANGELOG 1.18.47)

No open findings — `SSO-DPOP-003` `payu-web-app` `dpop=false` `BFF` proof deferred **CLOSED 1.18.55** `verify-dpop.sh` PASS `payu-mobile` `dpop=true` kept → `CHANGELOG.md` `1.18.55`.

Catatan sesi 2026-08-26: audit + fix + E2E — login 3/3 stabil → dashboard; register UI→API **201** (NIK valid, data unik); CSP nonce onboarding 0/33 → 29/30; build Tekton web-app/gateway/account **15/15** `1.18.47`; spec kontrol `forgot-password`+`not-found` 2/2 PASS. Incident node mati `ip-10-0-88-91` (8 VolumeAttachment orphan → Multi-Attach, DB Pending) disulihkan dengan menghapus VA stale. Detail lengkap fix: `CHANGELOG.md` 1.18.47.

### Audit 2026-08-26 — Pipeline Performance & Drift Dokumen↔Pipeline (grill; CLOSED 1.18.48 pilot transaction/wallet/va-simulator verified, sisa PERF-004 DEFERRED)

> Sumber: grill sesi 2026-08-26. Bukti utama = breakdown per-TaskRun `transaction-service-build-tjwmq` (dev build 18m8s): maven 5m48s + k6 4m9s + rantai scan 3m22s + zap/k6 5m7s. Keputusan grill: changeset perf-only (gate set invariant), hybrid rollout, target lulus p50 ≤10m & p95 ≤12m pada ≥3 run tanpa gate ter-skip. ADR-0072 menyusul saat implementasi.

| Key | Pri | Temuan | Bukti | Sisa |
| CICD-PERF-004 | P3 | **Kapasitas batch** — kontensi terbukti (3 build bersamaan = 36–60m vs 18m single-run) tapi profil beban akan berubah total pasca CICD-PERF-001 (download dependency = bottleneck dominan hari ini) | Batch 2026-08-24 21:25 wallet/va-simulator/support; cluster 4 worker | DEFERRED dengan pemicu objektif: pasca-pilot, uji ulang batch 3 build; bila p95 >15m → eval concurrency policy dulu, baru tambah worker |

### Audit 2026-09-11 — Identity Drift SIT/UAT

No open findings — `IDN-001/002/003` + `KAFKA-UAT-001` CLOSED (SIT+UAT bootstrapped, bukti live) → `CHANGELOG.md` `[Unreleased]`.

---

## 🛡️ DEVSECOPS-017 — Production-Ready Architecture

Success criteria: setiap mandatory control di `architecture/DEVSECOPS_ARCHITECTURE.md` punya repository tests + bukti live cluster.

Seluruh mandatory control `[x]` **CLOSED 1.18.30–1.18.34** — bukti live + deferred notes (KMS BYOK, DR drill penuh) di `CHANGELOG.md` + `PROGRESS.md`.

---

## 🏛️ Architecture Decision Records (ADR) Governance & Backlog

> Hasil audit strategis (`principal-architect`): Penyelarasan status ADR, gap implementasi, ADR baru, dan anti-pattern.

### 1. 🔄 ADR Status Alignment & Maintenance (Drift Dokumen)

Drift audit sweep 2026-08-24 (70 ADR vs repo): 3 klaim bukti dikoreksi — beres. Index [`docs/adr/README.md`](../adr/README.md) current.

### 2. 🔴 ADR yang Sudah Ada tapi Belum / Sebagian Diimplementasikan

No open gap — seluruh ADR-GAP (003..009, 015, 019, 028W, 029, 030E, 032W, 047, 048, 054C, 056) **CLOSED 1.18.9–1.18.40** + `ADR-GAP-0014/0016/0069/0071` **CLOSED 1.18.56–1.18.59** → `CHANGELOG.md` `1.18.59`.

### 3. 📝 Backlog ADR Baru yang Perlu Dibuat

Semua ADR backlog sudah dibuat & terindeks — ADR-0067 **Deferred** (NO-GO B4.6), ADR-0068 **Accepted** (live 1.18.15, verified 1.18.40). Tidak ada ADR pending.

### 4. ⚠️ Kesenjangan Best Practice & Anti-Pattern yang Memerlukan Remediasi

No open gap — remediasi best-practice tuntas via harden items **CLOSED 1.18.19–1.18.40** → `CHANGELOG.md`.

### Deep Dive: Queue, Message Broker, Notification (2026-10-07)

#### Kafka Topics & Consumers

| Topic                              | Producer                                           | Consumer Group                   | Purpose                                 |
| ---------------------------------- | -------------------------------------------------- | -------------------------------- | --------------------------------------- |
| `payu.account.user-created.v1`     | `KafkaUserEventPublisherAdapter` (account-service) | `wallet-service-group`           | User registration → wallet provisioning |
| `payu.account.user-updated.v1`     | `KafkaUserEventPublisherAdapter` (account-service) | —                                | User profile update                     |
| `payu.dispute.refund-requested.v1` | dispute-service                                    | `wallet-service-refund-reversal` | Refund reversal execution               |
| `payu.promotion.notification.v1`   | `KafkaNotificationAdapter` (promotion-service)     | —                                | Cashback notification                   |

**Outbox Pattern**: Semua event publish via `OutboxService.createEvent()` — atomic business + event. `MdcKafkaConsumerInterceptor` untuk correlation ID propagation.

#### Notification Service Architecture

```
NotificationResource (REST API)
  ├── GET /user/{userId} — list notifications
  ├── GET /{id} — get by ID
  ├── POST /{id}/read — mark as read
  └── POST /send — send notification

NotificationService
  ├── Idempotency check (IDEMP-003)
  ├── attemptSendWithFallback()
  │   ├── SmsSender (fail-closed default)
  │   ├── PushSender (fail-closed default)
  │   └── EmailSender (Quarkus Mailer)
  └── handleFailedNotification()
      ├── Exponential backoff retry (2, 4, 8 min)
      └── Max retry → FAILED
```

**Sender Chain**: SMS → Push → Email. Fail-closed default (provider `NONE` → return false). Recipient masking via `RecipientMasker`.

#### WebSocket & Real-Time

| Component                          | Status       | Catatan                                          |
| ---------------------------------- | ------------ | ------------------------------------------------ |
| `useWebSocket` hook (frontend)     | ✅ Ada       | Exponential backoff, reconnect max 10            |
| `useAnalyticsWebSocket` (frontend) | ✅ Ada       | Listen `BALANCE_UPDATE` events                   |
| WebSocket server                   | ✅ Ada       | `GET /ws/analytics/{accountId}` analytics-service (`websocket.py`) + BFF `POST /api/ws-ticket` HMAC — WEB-OS-008 CLOSED 2026-10-13 (`PROGRESS.md`); `/ws/notifications` tetap tidak ada (REST fallback) |
| Analytics broadcast                | ✅ Ada       | Pipeline `WALLET_BALANCE_CHANGED` (kafka_consumer → connection_manager) broadcast ke koneksi WS live |

#### Redis & Queue

| Usage               | Service                               | Catatan                          |
| ------------------- | ------------------------------------- | -------------------------------- |
| Velocity check      | `VelocityGuard` (transaction-service) | Redis Lua ZSET sliding window (10m/24h) + daily amount (ADR-0030) |
| Session cache       | `authStore`                           | Zustand in-memory (no persist)   |
| API rate limiting   | `gateway-service`                     | Hot Rod sliding-window `RateLimitFilter` (custom; bucket4j hanya disebut komentar konfigurasi) |
| Scheduled transfers | `ScheduledTransferService`            | DB scheduler (bukan Redis queue) |

#### Gateway Route Gaps

| Route                   | Status          | Impact                                          |
| ----------------------- | --------------- | ----------------------------------------------- |
| `/api/v1/notifications` | ✅ Registered   | Notification API reachable (verified 200)       |
| `/ws/analytics`         | ✅ Registered   | Real-time analytics live via Route TLS `analytics-ws` + `NEXT_PUBLIC_WS_URL` (WEB-OS-008, 2026-10-13) |
| `/ws/notifications`     | ❌ No WS server | Real-time notifications unavailable (REST fallback) |
| `/api/v1/transactions`  | ✅ Registered   | Transfer works                                  |
| `/api/v1/wallets`       | ✅ Registered   | Wallet works                                    |

**Summary**: Dev auth restored (SSO-DEV-KC-001, NOTIF-PRINCIPAL-001 closed) — 44/44 pods Ready, live e2e login-flow 14/14 + notifications 6/6, web-app vitest 1173/1174. The "notification API not exposed via gateway" claim (WEB-OS-006/007/009) was wrong: routing was always present; 401/403/500 traced to the Keycloak-host drift and the principal-claim mismatch. Only WEB-OS-008 (WebSocket server) remains, as a product decision.

> **Koreksi 2026-12-09**: klaim "Only WEB-OS-008 remains" + baris WS ❌ di atas adalah snapshot 2026-10-07; WEB-OS-008 CLOSED 2026-10-13 (`PROGRESS.md#WEB-OS-008`, kode `websocket.py` + test). Sisa halaman `/analytics` memetakan payload `wallet_balance` ke kartu = enhancement produk, bukan tiket terbuka.

### Audit 2026-10-20: E2E payu-dev fresh cluster

No open findings — `GRPC-AUTH-001` CLOSED (auth fix `1.18.132` + `recipient_account_id` backfill `1.18.138`, locator `[data-testid="amount-input"]`) → `CHANGELOG.md` `[Unreleased]`.
