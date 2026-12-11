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

| **Last Release** | `v1.18.150` (2026-12-10) |
| **Core Banking MVP** | 🟢 OCP **5.0.4**: `payu-dev` + `payu-sit` + `payu-uat` live (32/33 deployment per env, CNPG 3/3 + Kafka Ready, mesh STRICT dev/uat PERMISSIVE sit, Argo per-service Synced); `payu-preprod` namespace saja (bootstrap pending); prod belum (gate eksternal). PITR archiving live 3 env + drill restore sukses dev; quorum RPO=0 deferred. KEDA dev live (CMA 2.19). |
| **Backlog Aktif** | **0 OPEN internal + deferred/eksternal (2026-12-11)**: loop 44–49 menutup IDEMPOTENCY-CALLER-FIX-001 (kecuali residual budgets), IDEMPOTENCY-ENV-AUDIT-001, IDEMPOTENCY-MOBILE-KEY-001 + hardening skema cache dan drift dokumen (PROGRESS loop 44–49); loop 50–99 hardening lanjutan (harness reactor, karakterisasi starter, dead-code, fix CACHE-GETANDREFRESH-001 + CACHE-SWR-DOUBLEINVOKE-001 + CACHE-TOPIC-DEFAULT-001 + GRPC-TRACING-MDC-001). Sisa Platform Deploy Queue = keputusan/gate eksternal: PLAT-DRIFT-001 (sisa bootstrap preprod/prod), DEPLOY-010, SEC-020, PLAT-CIS-PCI-001, PLAT-DATAGRID-BASE-001, PLAT-RHACS-ADMISSION-001, CICD-CHAIN-TLOG-001, PROD-READINESS, ACCOUNT-TENANT-USERNAME-001, ACCOUNT-BLINDINDEX-REINDEX-001, IDEMPOTENCY-PARTNER-PATH-001, IDEMPOTENCY-CALLER-FIX-001 (residual budgets), IDEMPOTENCY-GATEWAY-CALLBACK-001, PRODUCT-DUPLICATE-409-001, LOGGING-WEBFLUX-MDC-001, LOGGING-TRACEID-MDC-001, RESTCLIENT-BEAN-NAME-001, SAGA-KAFKA-CONDITION-001, TENANT-DEFAULT-PREUPDATE-001, LOGGING-MASK-ORDER-001, API-LEGACY-SU-500-001, API-LEGACY-NULLCODE-001, API-RFC9457-ALLOW-001. Deferred scope tidak berubah. |
| **Last Updated** | 2026-12-11 — loop 44–49 (penutupan idempotency caller/env/mobile + hardening); header ini disinkronkan ke antrean di bawah. Section historis bertanggal di bawah tidak diubah. |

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
| AUTH-CONVERTER-002 | auth-service bypass converter starter: `SecurityConfig` memakai chain sendiri dengan customizer JWT kosong sehingga realm roles tak pernah menjadi authority (endpoint `hasRole('ADMIN')` tak akan pernah cocok dari token realm) — pre-existing, perlu keputusan desain terpisah (wire starter converter atau dokumentasikan pengecualian). |
| PITR-DRILL-001 | Drill lintas-arsip **SUDAH terbukti dev** (2026-12-10, barman plugin 0.14.0 — L-519); sisa deferred = quorum `synchronous_commit` (RPO=0) menunggu CNPG 1.31 masuk channel stable katalog; pantau `ContinuousArchiving` dev/sit/uat; jangan restore in-place pada cluster live untuk drill. | ADR-0031 |
| PLAT-ENV-ISOLATION-001 | Render non-dev (sit/uat/preprod/prod): (b) OTEL endpoint gateway ✅ own-ns (loop 11, inert — collector tak ada live di ns mana pun; shortname base api-portal tetap dead), (c) quota annotation ✅ per-env + NP namespaceSelector ✅ own-ns (loop 11); **podSelector `payu-postgres` intent tetap terbuka** (match zero pods live — label aktual `postgresql`; aktivasi = security change terpisah). (a) **blocking promosi prod** — Secret `dev-env-secrets` nilai DEV (JWT/encryption/HMAC) ter-render semua env & dikonsumsi via `secretKeyRef` oleh 26 deployment (13 deployment dengan required refs/14 entry — hapus tanpa pengganti mematahkan startup gateway/web-app); `payu-secrets` per-env belum punya WS/REFUND keys; 5 static dummy secrets lain per env ikut scope. Trigger: ESO/Vault secrets per-env live + migrasi data blind-index/encryption. Test `test_promoted_workloads_do_not_render_dev_env_secret` merah by design sebagai gate. Ref: L-530. |
| PLAT-KYVERNO-HA-001 | ✅ **Replicas Kyverno = 2 untuk keempat controller** (`values.yaml`, loop 11 — keputusan sizing loop ini menggantikan deferral L-523). Residual eksplisit: Kyverno **belum ter-deploy live** di 5.0.4 (tak ada namespace/app), PDB ter-render otomatis oleh chart pada replicas>1 (terverifikasi `helm template`) — HA belum terverifikasi live; test hijau = nilai values, bukan HA terbukti. Ref: L-530. |
| CICD-SECRET-001 | Provisioning secret registry Tekton di OCP 5.0.4 belum terdefinisi: 31 PipelineRun bind `secretName: dockerconfig`, `vault-ci-credentials.yaml` mendefinisikan VaultStaticSecret `redhat-registry-pull` (butuh Vault/VSO — absen di cluster ini), dan tak ada manifest Secret plain untuk keduanya; secret terikat run lain (signing-secrets, git-ssh-credentials, maven-settings) juga absen live. Keputusan: bind run ke output VaultStaticSecret setelah Vault/VSO live (trigger objektif), atau definisikan Secret manifest `dockerconfig`. Test buildah kini mem-pin binding `dockerconfig` seluruh PipelineRun (universal assert, loop 12); rename massal 31 run ke `redhat-registry-pull` adalah bagian penyelesaian tiket ini. Ref: L-531. |
| CICD-JAVA-TEST-GATE-001 | Pipeline Java per-service tidak menjalankan unit test: 27 pipeline mem-package dengan `-DskipTests` di GOALS task compile (maven-java25) tanpa test task; pipeline kanonik deprecated juga memuatnya. Keputusan: tambah test task vs uns-skip GOALS compile (biaya build + kegagalan saat ini tersembunyi) — perhatikan copy task di `tasks/` dan `catalog/`. Test `test_build_pipeline_runs_tests_and_blocks_vulnerable_images` tetap merah by design. Ref: L-526. |
| CICD-PUSH-SCOPE-001 | `system:image-builder` ter-bind di semua namespace env (dev/sit/uat/preprod/prod) via `cicd-image-push-rolebindings.yaml`, bukan hanya dev seperti intent test — builder bisa push langsung ke prod namespace melewati promosi. Binding non-dev terbukti dipakai automated digest promotion (`promote-image-task` push ke ns target; sukses dev→sit tercatat) sehingga dev-only penuh mematahkan jalur itu. Bentuk fix yang direkomendasikan (keputusan director): hapus hanya binding `payu` (prod) **dan** hapus `"prod"` dari values `when` promote-image di `deploy-pipeline.yaml` + `rollback-pipeline.yaml` (guard `push-changes=true` saja tidak cukup — tanpa binding, step prod akan Forbidden) — promosi prod fallback ke `oc tag` manusia, sit/uat/preprod tetap — lalu re-pin test ke set 4-namespace non-prod dan rescope tiket ini ke keputusan promosi prod. Test builder-SA tetap merah by design sebagai gate. Ref: L-531. |
| CICD-PYTEST-DEPS-001 | ✅ **Fixed di spec (loop 17–18)**: task Tekton `pytest` (satu copy kanonik `tasks/pytest-task.yaml:42`) kini menginstall `pytest pytest-html faker aiosqlite pytest-cov` — faker untuk factories analytics+kyc, aiosqlite wajib oleh engine fixture async SQLite kyc (analytics hanya URL — tak pernah ter-trigger), pytest-cov agar addopts `--cov` terparse di image Tekton (gap pre-existing). Tak satu pun masuk requirements runtime. Bukti lokal: analytics 209P/1S dan kyc penuh **161P/1S cov 82.57%** (venv py312; conftest kyc men-stub paddle/torch sehingga suite runnable tanpa model berat); **bukti in-cluster menunggu controller Tekton terpasang** (TaskRun di ubi9/python-311 belum terverifikasi). Ref: L-536, L-537. |
| CICD-RHACS-TOKEN-001 | Task RHACS Tekton masih mount secret long-lived `roxctl-api-token` (volume di ketiga task `tasks/rhacs-tasks.yaml:78,160,230` + copy identik `catalog/`) padahal header mengklaim projected SA token 10-menit (`:4-5`) — tak ada volume projected, tak ada manifest ServiceAccount `rhacs-ci`, tak ada PipelineRun bind SA, dan konten secret Central `rhacs-m2m-config` (dinyatakan `acs/rhacs.yaml:11-17`) tak ada di repo. Fix harus utuh: SA manifest + projected volumes ×3 (audience `rhacs-ci`, 600s) di kedua copy + binding PipelineRun + konten/role-mapping Central; sekalian putuskan swallow `set +e`/“continuing” (`:51,64`) yang lolos dari assert test. Test `test_rhacs_ci_tasks_use_short_lived_projected_identity` tetap merah by design. Ref: L-528. |
| OBS-LEGACY-COMPOSE-001 | Suite `test_monitoring_alerting.py` adalah suite integrasi docker-compose legacy (fixture menjalankan `docker-compose up/down` untuk `docker-compose.yml` di root — file & binary tak ada; 22 ERROR terlihat by design): stack lokal kini podman (`infrastructure/local/podman/podman-compose.yml`) dan observability produksi di OCP (LokiStack). Keputusan: retire suite atau retarget fixture ke podman-compose + `podman ps` (tests juga memanggil `docker ps --filter name=payu-*`). Trigger: suite monitoring lokal dibutuhkan lagi. Ref: L-534. |
| TX-IT-DATASOURCE-001 | ✅ **Transaction + wallet + auth + billing fixed (loop 20–23)**. **Residual**: investment outbox manual-config saja (plain-prop variant — pom investment juga tanpa datasource-starter) — terapkan pola yang sama. Ref: L-542. |
| AUTH-LOCKOUT-ORPHAN-001 | Lockout auth yatim: sejak LOGIN-003 (`be378b84e`) otoritas lockout adalah Keycloak `bruteForceProtected` (realm import), sedangkan jalur `RiskEvaluationService.recordFailedAttempt/evaluateRisk/clearFailedAttempts` tak punya pemanggil prod (hanya `isAccountActive` yang terpakai) dan nol test — keputusan: (a) IT membuktikan KC bruteForceProtected mengunci akun (set di test realm), atau (b) hapus jalur yatim. Jangan unit-test threshold 5 pada logika mati. Ref: L-541. |
| ANALYTICS-IDEMPOTENCY-001 | ✅ **Fixed (loop 17)**: kedua handler (robo-advisory, fraud-score) kini capture body sekali dan meneruskannya ke lookup **dan** store (sebelumnya store tanpa body → key divergen, cache tak pernah hit untuk body non-kosong); test kontrak membuktikan kesetaraan request_body kedua panggilan. Ref: L-536. |
| ANALYTICS-COVERAGE-001 | ✅ **Fixed (loop 17)**: `--cov=src` → `--cov=app` di analytics+kyc pyproject (twin config) — terukur dari root repo maupun service dir (konteks Tekton); `fail-under=80` utuh. Akar masalah: source path relatif-cwd pada invokasi root. Ref: L-536. |

---

## 🔴 Active Tickets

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

| PLAT-DRIFT-001 | P3 | Env convergence | ✅ **dev/sit/uat converged di OCP 5.0.4** (bootstrap MOP selesai 2026-12-09/10: operator→data→messaging→identity→images→workloads→GitOps→mesh; sit/uat 33/33, dev 32 deployment + KEDA). Sisa: bootstrap `payu-preprod` (namespace saja) + prod (namespace + backing-store + approval `PROD-READINESS`). Riwayat cluster lama 4.22 di PROGRESS. |
| DEPLOY-010 | — | Deploy 3scale APIManager after external backing-store/Vault secrets exist | `docs/operations/INFRASTRUCTURE_DEPLOYMENT.md#Current Known Gates` |
| SEC-020 | — | Remediate CIS platform failures | `docs/operations/INFRASTRUCTURE_DEPLOYMENT.md#Current Known Gates` |
| PLAT-CIS-PCI-001 | Profil PCI-DSS (`ocp4-pci-dss-4-0`, `ocp4-pci-dss-node-4-0`) sudah tidak ter-bind sejak restrukturisasi `scans.yaml` (8948b5237) — binding kini hanya CIS + TailoredProfile `payu-cis`. Keputusan: re-bind profil PCI atau terima cakupan CIS-only secara eksplisit (dashboard PCI Wazuh bukan pengganti). Terkait SEC-020. Ref: L-527. |
| PLAT-DATAGRID-BASE-001 | CR Infinispan operator di `data/base/datagrid.yaml` (mTLS, memory 512Mi) tidak di-render env overlay mana pun (dev/sit/uat/preprod/prod semua standalone; satu-satunya konsumen `../../base` = `overlays/common` tanpa konsumen), sementara header dev/sit mengklaim promoted memakai CR mTLS — klaim palsu. Keputusan: wire-base (env mana yang operator-managed?) vs delete-base/standalone-only + perbaiki header & MOP. Ref: L-528. |
| PLAT-RHACS-ADMISSION-001 | Promosikan admission RHACS `Disabled/Ignore` → `Enabled/Fail` setelah bukti validasi policy di dev/sit (aturan promosi tertulis di `acs/rhacs.yaml:100-101`, audit-first `02e916bfe`). Commit promosi WAJIB membalik manifest + rename/re-pin test `test_rhacs_admission_is_audit_first_until_policy_validation` dalam satu perubahan — pin loop-10 adalah drift guard, bukan approval. Terkait SEC-020. Ref: L-529. |
| CICD-CHAIN-TLOG-001 | Aktifkan Tekton Chains transparency (`pipelines.yaml` `transparency.enabled:false` sejak `2743a9f2d` — tanpa host Rekor menyebabkan InternalError) setelah TAS/Rekor ter-deploy & terjangkau di URL ter-pin `rekor-server.trusted-artifact-signer.svc` dalam bootstrap 5.0.4; enablement satu commit dengan deployment-nya. Strict verification gap: DEVSECOPS_ARCHITECTURE.md:699. Ref: L-529. |
| PROD-READINESS | — | Argo Rollouts, production storage, Vault HA/DR, approvals, and signed-image admission evidence | `docs/operations/INFRASTRUCTURE_DEPLOYMENT.md#Current Known Gates` |
| ACCOUNT-TENANT-USERNAME-001 | — | Username masih global-unique (V1, tak pernah di-drop) → `existsByUsername` adalah oracle eksistensi lintas-tenant dan menghalangi username sama di tenant lain. Per-tenant username butuh Flyway composite `(tenant_id, username)` + predikat eksplisit seperti blind-index (loop 25). Keputusan produk: apakah username memang identifier platform-global? Ref: L-544 (F2). |
| ACCOUNT-BLINDINDEX-REINDEX-001 | — | Backfill `email_hash`/`phone_number_hash` (users, V105) dan `nik_hash` (profiles, V115) untuk baris legacy NULL-hash via aplikasi (plaintext ter-dekripsi → HMAC → update): migrasi SQL tak bisa menghitung HMAC. Wajib sebelum data prod diterapkan ke constraint; sampai itu, baris legacy tak ter-cover unique index parsial maupun cek service (loop 28 C9). |
| IDEMPOTENCY-PARTNER-PATH-001 | — | partner-service: semua 8 handler `@Idempotent` di luar `/api/**` (inert). Putuskan pattern (`/**` lokal vs starter multi-pattern vs configurer manual) + konfirmasi format `X-Idempotency-Key` integrator SNAP-BI eksternal sebelum validasi UUID menyala. Matriks: `docs/roadmap/IDEMPOTENCY_AUDIT.md` (loop 43). |
| IDEMPOTENCY-CALLER-FIX-001 | — | Residual loop 44: caller mutasi budgets (`BudgetController` POST/PUT `@Idempotent`) belum teridentifikasi — web-app read-only, mutasi di "account-service console" eksternal. Identifikasi caller + pastikan kirim UUID key sebelum account-service rebuild dengan starter baru. (Bagian lain tiket ini selesai loop 44: header register onboarding, fallback `generateUUID`, derive UUID `WalletSettlementAdapter`, pencabutan `@Idempotent` callback disbursement.) |
| IDEMPOTENCY-GATEWAY-CALLBACK-001 | — | Callback eksternal via gateway terblokir dua lapis untuk `/api/v1/disbursements/callback`, `/api/v1/payments/va/callback`, `/api/v1/transactions/interbank/callback`: AuthorizationFilter 401 (tak ada di `PUBLIC_ENDPOINTS`) + IdempotencyFilter 400 (prefix finansial tanpa pengecualian callback). Jalur ter-deploy kini langsung ke transaction-service (ClusterIP + HMAC `CallbackSignatureFilter`). Putuskan bila ingress eksternal via gateway dimaksudkan: pengecualian callback di kedua filter (+ response-filter) selaras pola SNAP token. |
| PRODUCT-DUPLICATE-409-001 | — | Duplikasi product code saat ini 400 (`IllegalArgumentException`); semantik REST yang sewajarnya 409 CONFLICT belum diputuskan. Putuskan kontrak (400 dipertahankan vs ConflictException→409) sebelum mengimplementasikan (loop 33 C5). |
| LOGGING-WEBFLUX-MDC-001 | — | MDC WebFlux twin hanya sinkron: `CorrelationIdWebFilter`/`TraceIdWebFilter` memakai `doFirst`/`doFinally` pada thread subscribing — pipeline async (thread-switch di dalam chain) kehilangan MDC di handler dan membocorkannya di thread subscribing (`doFinally` remove di thread yang salah). Javadoc lama filter mengklaim sebaliknya ("MDC in each signal via contextWrite + deferContextual") — sudah dikoreksi jujur loop 63, perilaku async-nya sendiri belum diperbaiki. Dormant hari ini (tidak ada service deduksi REACTIVE — semua pembawa WebFlux compile-scope juga membawa servlet starter). Fix bila diaktivasi: propagasi MDC per-signal sejati (operator kontekstual baca-tulis per sinyal / ThreadLocalAccessor) + tes async; evaluasi ulang saat ada service WebFlux murni pertama. Observasi karakterisasi loop 63. |
| LOGGING-TRACEID-MDC-001 | — | Kontrak restore-vs-remove MDC `TraceIdFilter` (servlet + twin WebFlux): kedua filter menghapus `trace_id`/`span_id`/`trace_flags` tanpa syarat di `finally`/`doFinally` — nilai preset yang bukan milik filter ikut terhapus (filter terdaftar HIGHEST_PRECEDENCE+1 sehingga dampak kini terbatas; remove tanpa syarat juga leak-protektif di thread pool). Dipin sebagai suspected-defect `TraceIdFilterTest.invalidSpanRemovesPresetMdcKeysPinnedAsIs` (loop 64; twin belum teruji untuk kasus preset). Putuskan kontraknya: restore nilai sebelumnya (pola benar yang sudah ada di repo: `MdcKafkaListenerHelper` save/restore `finally`) vs remove tanpa syarat yang disadari — terapkan konsisten ke kedua filter trace (+ audit bentuk sama di `CorrelationIdFilter`). Observasi karakterisasi loop 64. |
| RESTCLIENT-BEAN-NAME-001 | — | Nama bean default client rest-client-starter divergen dari kondisi back-off-nya: method `payuDefaultRestClient` (`RestClientAutoConfiguration:76`) memakai `@ConditionalOnMissingBean(name="payuRestClient")` (:75) — nama yang tak pernah cocok dengan nama bean yang dihasilkan. Akibat: konsumen yang mendefinisikan bean bernama `payuDefaultRestClient` bertabrakan nama (bukan back-off), dan perlindungan yang dimaksud kondisi tak pernah terpicu untuk bean ini. Dipin as-is `RestClientAutoConfigurationTest.defaultsRegisterAllBeansWithPropertyDrivenRegistryConfigs` (`hasBean("payuDefaultRestClient")` + `doesNotHaveBean("payuRestClient")`, loop 66). Fix: samakan nama kondisi dengan nama method (breaking-change potensial bagi konsumen yang bergantung pada nama saat ini — nilai saat batch rebuild starter berikutnya). Observasi karakterisasi loop 66. |
| SAGA-KAFKA-CONDITION-001 | — | Kondisi vestigial `@ConditionalOnClass(KafkaTemplate)` pada bean `sagaEventPublisher` (`SagaAutoConfiguration:65`): publisher sejak AUDIT-048 hanya menerbitkan via `OutboxService` dan tak pernah menyentuh KafkaTemplate; spring-kafka adalah dependensi compile tanpa syarat sehingga kondisi selalu benar. Dead weight yang kini terpin refleksi loop 67 — hapus kondisi (dan pin-nya) saat cleanup starter berikutnya. Observasi karakterisasi loop 67. |
| TENANT-DEFAULT-PREUPDATE-001 | — | Validasi `@PreUpdate` tenant terlewati pada konteks eksplisit-default: `TenantContext.isSet()` mengembalikan false untuk tenant `"default"` yang diset eksplisit (kontrak terdokumentasi "not default"), sehingga `TenantEntityListener.validateTenantOnUpdate` keluar lebih awal dan entitas tenant lain lolos tanpa SecurityException — tak terbedakan dari konteks unset (bypass by-design untuk jalur background). Dipin `TenantContextTest.explicitDefaultReportsNotSet` + `TenantEntityListenerTest.unsetContextSkipsValidation` (loop 70). Pemicu: sebelum mengandalkan `@PreUpdate` sebagai penjaga tulis lintas-tenant; fix menuntut pelacakan explicit-set terpisah di `TenantContext` (bukan tweak `isSet`) + audit konsumen `isSet` (hari ini: log debug TenantFilter, kosmetik AuditAspect, immune TenantDataSource/PartnerService; kontrol primer tetap filter Hibernate + RLS). Observasi karakterisasi loop 70. |
| LOGGING-MASK-ORDER-001 | — | Urutan pola masking `LogbackMaskingFilter` membuat pola kartu tak terjangkau dan format ber-separator lolos: NIK (16 digit) dan phone (15 digit) mengonsumsi run digit kontinu sebelum CARD sempat jalan — input kartu 16-digit ter-mask sebagai NIK, Amex 15-digit sebagai phone — dan kartu/telepon ber-dash/spasi (`4111-1111-…`, `4111 1111 …`) lolos **tanpa masking sama sekali** (pola CARD/PHONE menuntut digit kontinu; SSN tak cocok). Dipin `LogbackMaskingFilterTest` (loop 71; kelas ini hanya jalur TEXT_CONSOLE dev/lokal — jalur JSON prod/staging memakai decorator Logstash, nilai keparahannya terbatas pada profil itu). Fix saat sentuh masking berikutnya: urutkan CARD sebelum NIK/phone dan izinkan separator opsional; nilai ulang ekspektasi pin urutan pada kasus kartu/Amex/run-20-digit. Observasi karakterisasi loop 71. |
| API-LEGACY-SU-500-001 | — | `GlobalExceptionHandler` legacy memetakan `ServiceUnavailableException` ke 500 (fallthrough `determineHttpStatus`) sedangkan twin Rfc9457 memetakannya ke 503 — divergensi status antar-handler untuk exception yang sama. Dipin `GlobalExceptionHandlerTest.serviceUnavailableFallsThroughTo500InLegacyHandler` (loop 75). Putuskan saat handler legacy disentuh berikutnya (samakan ke 503 atau dokumentasikan sebagai perilaku legacy yang disengaja); flip pin pada keputusan itu. Observasi karakterisasi loop 75. |
| API-LEGACY-NULLCODE-001 | — | `determineHttpStatus` melempar NPE untuk `BusinessException` dengan code null (`code.contains` tanpa guard) di **kedua twin**: Spring `GlobalExceptionHandler` (twin Rfc9457 mengembalikan 500) DAN Quarkus `GlobalExceptionMapper` (rantai `:112-118`). Twin Quarkus juga punya lubang terkait: kedua jalur 422 (`:110` InsufficientFunds instanceof, `:114` pola `_BUS_`) memanggil `Response.Status.fromStatusCode(422)` yang mengembalikan **null** (tak ada konstanta 422 di `jakarta.ws.rs.core.Response.Status`) lalu masuk ke `Response.status(null)` — perilaku delegate-defined. Sengaja TIDAK dipin (Spring loop 75; Quarkus loop 78 — probe null-code dan kedua probe 422 dikecualikan dari matriks, jangan jadikan outcome-nya kontrak). Fix saat handler disentuh: null-guard sebelum rantai `contains` (samakan twin Rfc9457) + jalur 422 pakai status numerik eksplisit yang tak bisa null. Observasi gate loop 75 + loop 78. |
| API-RFC9457-ALLOW-001 | — | `Rfc9457GlobalExceptionHandler.handleMethodNotSupported` tidak memasang header `Allow` (dipin `ProblemDetailTest.miscHandlers` loop 75: Allow null), sedangkan handler legacy memasangnya dari `getSupportedHttpMethods()` — klien Rfc9457 kehilangan daftar method yang diizinkan melampaui teks detail. Samakan saat handler disentuh berikutnya (header dari supported methods, `"unknown"` bila null seperti legacy). Observasi karakterisasi loop 75. |
| RESILIENCE-METRICS-LATE-REGISTRATION-001 | — | `ResilienceMetrics.initialize()` hanya mendaftarkan gauges+listeners untuk circuit breaker yang ada saat snapshot; tanpa handler entry-added (berbeda dari `ResilienceAspect` `onEntryAdded`), breaker yang dibuat sesudahnya tak punya gauges/transitions/alerts, sementara getter live (`getCircuitBreakerStates`/`isHealthy`) tetap melihatnya — divergensi observabilitas. Dipin `ResilienceMetricsTest.lateAddedCircuitBreakerHasNoGaugesButLiveGettersSeeIt` (loop 79). Fix saat metrics disentuh: registry `getAllCircuitBreakers` listener/`onEntryAdded` (atau registrasi lazy saat gauge dibaca). Observasi karakterisasi loop 79. |
| RESILIENCE-FINOP-ALIAS-001 | — | Atribut `@FinancialOperation` (`name`, `circuitBreaker`/`bulkhead`/`retry`/`timeLimiter`, `fallbackMethod`, `idempotent`, `critical`) dekoratif: tanpa `@AliasFor`, meta-anotasi resilience4j dengan literal `name="financial"` selalu menang sehingga contoh Javadoc `@FinancialOperation(name="transfer", ...)` tidak pernah berlaku (breaker selalu bernama `financial`). Dipin `ResilienceAnnotationsTest` (loop 79). Fix saat anotasi disentuh: `@AliasFor` per meta-anotasi atau hapus atribut yang tak terpakai + perbaiki Javadoc. Observasi gate loop 79. |
| WEBHOOK-COMPUTESIG-NULL-001 | — | `WebhookVerifier.computeSignature` melempar NPE (secret null, `secret.getBytes` tak ter-catch) dan `IllegalArgumentException` (secret kosong, `SecretKeySpec`) yang tak tertangkap — hanya reachable via panggilan langsung `computeSignature`; `verify`/`verifyWithoutTimestamp` meng-guard null/kosong lebih dulu. Sengaja TIDAK dipin loop 80 (jangan jadikan NPE kontrak). Fix saat verifier disentuh: validasi input di `computeSignature` (lempar `WebhookSecurityException`). Observasi gate loop 80. |
| WEBHOOK-PROFILE-CASE-001 | — | `WebhookConfig.validateSecret` menguji profil prod-like dengan `contains` case-sensitive atas {prod, container, staging, production} — `SPRING_PROFILES_ACTIVE=PROD` (uppercase) lolos dari gate fail-closed secret default. Dipin `WebhookConfigTest.profileMatchIsCaseSensitiveUppercaseProdBypasses` (loop 80, gated env-absent). Fix saat config disentuh: lower-case sebelum `contains`. Observasi gate loop 80. |
| WEBHOOK-RETRYABLE-IGNORED-001 | — | `WebhookProcessor.processWithRetry` tak pernah membaca `WebhookProcessingException.isRetryable()` — exception non-retryable pun tetap di-retry sampai `maxAttempts` habis pada jalur generic catch. Observasi gate loop 80 (perilaku tak dipin; retry-exhaustion terpin untuk `IllegalStateException` biasa). Fix saat processor disentuh: hentikan retry lebih awal bila exception adalah `WebhookProcessingException` dengan `isRetryable()==false`. |
| QUARKUS-MONEY-STRING-AMOUNT-001 | — | `MoneyDeserializer` (Quarkus) untuk object dengan amount string (`{"amount":"7.5"}`) diam-diam menghasilkan **ZERO**: `TextNode.decimalValue()` tidak mem-parse teks melainkan mengembalikan ZERO, tanpa exception — korupsi uang senyap pada jalur deserialisasi. Dipin `MoneyJacksonTest.stringAmountSilentlyDeserializesToZeroQuirk` (loop 81). Fix saat deserializer disentuh: parse eksplisit untuk node tekstual (`new BigDecimal(node.asText())` + IAE bila invalid) atau tolak amount non-number. Observasi loop 81. |
| QUARKUS-MONEY-IDR-NEGATIVE-001 | — | `MoneySerializer.formatIndonesianCurrency` (Quarkus) salah format untuk amount negatif yang jumlah digitnya kelipatan 3: `-100` → `Rp -.100,...` dan `-500000` → `Rp -.500.000,...` (dot yang disisipkan loop grouping jatuh sebelum tanda minus). Bug format-only (nilai JSON amount tetap benar), TIDAK dipin loop 81 — hanya vektor non-kelipatan-3 (`-1500000`) yang benar dan terpin. Fix saat serializer disentuh: pisahkan tanda dari digit sebelum grouping. Observasi gate loop 81. |
| QUARKUS-VALIDAMOUNT-PARITY-001 | — | `@ValidAmount` Quarkus divergen dari twin Spring: Quarkus memakai komposisi murni `@DecimalMin("0.01")`+`@Digits(15,4)` dengan `validatedBy={}` dan `message()` default "Invalid amount" yang tak pernah muncul (pelanggaran membawa pesan meta-constraint), tanpa atribut `min`/`max`/`currency` dan tanpa `AmountValidator` yang dimiliki twin Spring (default min 1000, max 250000000, currency IDR). Dipin rangkap-tiga `ValidAnnotationsTest.validAmountComposesDecimalMinAndDigitsBehindEmptyValidatedBy` (loop 83). Putuskan paritas saat anotasi disentuh: port validator+atribut Spring ke Quarkus, atau dokumentasikan perbedaan sebagai disengaja. Observasi gate loop 83. |
| CACHE-DS-ENABLED-HIKARI-001 | — | Jalur pool aktif `DataSourceConfiguration.primaryDataSource`/`readReplicaDataSource` (cache-starter) tak tercover: keduanya berakhir di `new HikariDataSource(config)` yang hard-fail tanpa PostgreSQL terjangkau (tak ada knob initialization-fail-timeout di `DataSourceProperties`, tak ada H2/driver/testcontainers-postgresql di test classpath cache-starter) sehingga pemetaan props→pool (poolName, readOnly, guard leak-threshold >0) tak terdeteksi bila tertukar. Loop 84 hanya mem-pin jalur replica-nonaktif (null) + struktur bean. Cover lewat IT Testcontainers PostgreSQL `disabledWithoutDocker` terpisah (mirror security-starter `TenantDataSourceRlsTest` + deps testcontainers-postgresql & driver PG test-scope) yang mengasertakan poolName/readOnly/leak-guard. Observasi gate loop 84. |
| SAGA-ANNOTATION-UNREAD-001 | — | `@SagaOrchestration` dan atribut `@EnableSaga` (basePackages/enablePersistence/enableMonitoring/enableCompensation) nol konsumen di saga-starter main — `SagaAutoConfiguration` mengikat `SagaProperties`, bukan atribut anotasi; ketujuh atribut SagaOrchestration dekoratif (pola sama seperti RESILIENCE-FINOP-ALIAS-001). Dipin `SagaAnnotationsTest` (loop 84). Putuskan saat anotasi disentuh: baca atribut di auto-configuration/aspect, atau hapus atribut tak terpakai. Observasi gate loop 84. |
| GRPC-TRACING-DISABLE-STARTUP-001 | — | `payu.grpc.interceptors.tracing.enabled=false` mematahkan startup konteks: bean `grpcClientInterceptors` mengambil parameter wajib `@Qualifier("grpcTracingClientInterceptor")` sementara bean tracing-nya sendiri mati oleh property yang sama (kontras auth yang `required=false`). Dipin `GrpcStarterAutoConfigurationTest.tracingDisabledFailsStartupOnRequiredQualifierQuirk` (loop 85, gagal dengan stack trace memuat nama bean). Fix saat auto-config disentuh: jadikan qualifier tracing `required=false` + null-skip seperti auth, atau provider method perhatikan absensi. Observasi gate loop 85. |
| GRPC-TLS-LOGONLY-001 | — | Cabang TLS `grpcServerBuilder` hanya men-log "gRPC server TLS enabled" tanpa memasang transport security apa pun ke builder (plain Netty builder); `certificatePath`/`privateKeyPath` di props tak pernah dibaca di mana pun — log menyesatkan soal keamanan. Dipin hanya sebagai non-failure + builder-present `GrpcStarterAutoConfigurationTest.tlsEnabledPropertyOnlyLogsBuilderStillCreatedQuirk` (loop 85). Fix saat server disentuh: wire SslContextBuilder dari cert paths, atau turunkan log ke pernyataan delegasi Istio. Observasi gate loop 85. |
| ARCHUNIT-ALLRULES-DIVERGENCE-001 | — | `HexagonalArchitectureRules.allRules()` divergen dari binding base class `HexagonalArchitectureTest`: allRules memakai factory strict `useCasesShouldBeTransactional()` (bukan state-modifying) dan hanya 8 entri tanpa `httpClientsOnlyInClientAdapters()` yang diikat base di field ke-9; test existing hanya mengasertakan `>= 5` sehingga celah tak terlihat. Dipin per-field di `HexagonalArchitectureBaseTest` (loop 86) tanpa mengasertakan kesetaraan base↔allRules. Samakan saat rules disentuh: allRules harus memuat httpClients + factory yang sama dengan base, atau dokumentasikan perbedaan sebagai disengaja. Observasi gate loop 86. |
| DPOP-OPPORTUNISTIC-GENERIC-001 | — | Cabang opportunistic `DPoPFilter` hanya menangkap `DPoPValidationException` — RuntimeException generik dari validator (mis. cast claim tak terjaga / cache put di validator) menyebar telanjang keluar filter tanpa respons 401, tak seperti cabang refresh (400) dan required (401 plain) yang menangkap generik. Dipin `DPoPFilterTest.opportunisticGenericExceptionPropagatesUnwrapped` (loop 88, isSameAs + status/header tak tersentuh). Fix saat filter disentuh: samakan catch generik cabang opportunistic dengan cabang required (401 plain + metric). Observasi gate loop 88. |
| IPWHITELIST-MALFORMED-IP-001 | — | `IpWhitelistFilter.matchesCidr` melempar `ArrayIndexOutOfBoundsException` untuk client IP pendek yang oktet awalnya cocok dengan rule /16 atau /24 (mis. XFF `10.0` vs `10.0.0.0/24`): akses `ipOctets[1]/[2]` tak terjaga — filter menyebar exception (500) alih-alih abort 403. Reachable produksi via header XFF yang dikendalikan klien. Dipin `IpWhitelistFilterUnitTest.shortIpAgainstCidr24ThrowsArrayIndexOutOfBoundsQuirk` (loop 89). Fix saat filter disentuh: validasi jumlah oktet di matchesCidr (invalid → false). Observasi gate loop 89. |
| CORS-PREFIX-BOUNDARY-001 | P2 | `CorsFilter.isOriginAllowed` untuk entri trailing-`*` memakai `startsWith(prefix)` mentah tanpa boundary: origin konfigurasi `https://payu.fajjjar.my.id*` ikut cocok dengan `https://payu.fajjjar.my.id.evil.com` — bypass allowlist origin bila domain penyerang memakai prefix korban. Dipin `CorsFilterUnitTest.trailingStarPrefixMatchWithoutBoundaryQuirk` (loop 90). Fix saat filter disentuh: validasi boundary (origin berikutnya harus persis sama atau diawali `/`/`:`+port sesudah prefix host), atau ganti semantik wildcard ke subdomain-aware. Observasi gate loop 90. |
| COMPRESS-CHARSET-001 | P3 | `ResponseCompressionFilter` mengompresi entity String via `getBytes()` charset platform, sementara Content-Type terdeklarasi bisa charset lain — String non-ASCII bisa terkompresi sebagai byte yang tidak konsisten dengan header. Dipin hanya jalur ASCII/byte[] (loop 90). Fix saat filter disentuh: `getBytes(StandardCharsets.UTF_8)` eksplisit selaras charset media type. Observasi gate loop 90. |
| ACCEPT-ENCODING-SUBSTRING-001 | P3 | Pencocokan Accept-Encoding memakai `contains("gzip")` substring: token seperti `xgzip` ikut mengompresi dan `GZIP` uppercase tidak; parsing token Accept-Encoding yang benar belum dilakukan. Dipin `ResponseCompressionFilterUnitTest.missingGzipAcceptEncodingSkipsAndSubstringQuirkProceeds` (loop 90). Fix saat filter disentuh: parse token per koma dengan trim + case-insensitive. Observasi gate loop 90. |
| COMPRESSION-CONFIG-DEAD-001 | P3 | `GatewayConfig.CompressionConfig.algorithms()/level()/mimeTypes()` tak pernah dibaca `ResponseCompressionFilter` (hanya enabled/minSize; tipe kompresibel hardcoded, level gzip default) — config `mime-types` di application.yaml adalah config mati yang menyesatkan operator. Diamati loop 90 (hanya enabled/minSize yang di-stub di test). Fix saat filter disentuh: wire ketiga field atau hapus dari config. Observasi gate loop 90. |
| REQUEST-TRANSFORM-NULL-001 | P3 | `RequestTransformationFilter` tak menjaga map null dari `transformRequestHeaders` (`entrySet` NPE) maupun value-list null di dalamnya — saat ini tak reachable karena TransformationContext selalu menginisialisasi HashMap non-null, tetapi kontrak service yang berubah menjadi null akan mengubah kegagalan menjadi 500 per request. Loop 90 sengaja **tidak** mem-pin NPE (artefak mock). Fix saat filter disentuh: null-guard murah di titik pakai. Observasi gate loop 90. |
| REQUEST-TRANSFORM-DEAD-CONFIG-001 | P3 | Field `@Inject GatewayConfig config` di `RequestTransformationFilter` tak pernah dibaca di mana pun dalam file (enabled hardcoded `true` di @PostConstruct init) — injeksi mati yang menyesatkan operator soal toggle. Dipin implisit loop 90 (test lolos dengan field null). Fix saat filter disentuh: hormati config enabled atau hapus field. Observasi gate loop 90. |
| RESPONSE-TRANSFORM-HEADER-PROPAGATION-001 | P2 | `transformHeaders` di `ResponseTransformationFilter` tak punya try/catch: exception service menyebar keluar filter dan membatalkan respons, sementara jalur body menelan semua exception — asimetri fail-crash vs fail-open dalam satu filter dekorasi. Dipin `ResponseTransformationFilterUnitTest.headerServiceThrowPropagatesAndBodyNeverRuns` (loop 91, instance eksak + mask tak pernah jalan). Fix saat filter disentuh: guard jalur header seperti body (log warn) — pin ini harus berubah pada fix itu. Observasi gate loop 91. |
| RESPONSE-TRANSFORM-MEDIATYPE-SUBSTRING-001 | P3 | Gate media-type transformasi respons (`contains("json")`) adalah substring mentah: `application/jsonx` ikut termasking; idiom sama ada di `RequestTransformationService` dan `ResponseMaskingFilter` — parsing media type yang benar belum dilakukan di mana pun. Dipin loop 91 (`jsonx` mencapai maskResponseBody). Fix saat filter disentuh: bandingkan subtype ter-parse, bukan substring. Observasi gate loop 91. |
| RESPONSE-TRANSFORM-DEAD-CONFIG-001 | P3 | Field `@Inject GatewayConfig config` di `ResponseTransformationFilter` tak pernah dibaca (enabled hardcoded true di init) — twin dari REQUEST-TRANSFORM-DEAD-CONFIG-001. Dipin implisit loop 91 (test lolos dengan field null). Fix saat filter disentuh: hormati config enabled atau hapus field. Observasi gate loop 91. |
| TIMEWINDOW-NULL-ARG-001 | P3 | `TimeWindow.contains(null)` dan `of(null)` melempar NPE telanjang sementara konstruktor kompak secara eksplisit meng-IAE-guard null start/end — inkonsistensi dalam satu kelas. Dipin type-only loop 91. Fix saat record disentuh: guard null eksplisit di contains/of atau dokumentasikan kontrak non-null. Observasi gate loop 91. |
| TIMEWINDOW-UNUSED-001 | P3 | Record `TimeWindow` gateway nol konsumen produksi (hanya import yatim di `PartnerRateLimitService` yang tak pernah mereferensikan tipenya; window rate-limit dimodelkan sebagai kunci Redis TTL). Dipin sebagai karakterisasi dormant loop 91 (`TimeWindowTest`, javadoc jujur soal dormansi). Putuskan saat rate-limit disentuh: wire tipe ini ke sliding window sungguhan atau hapus kelas + import yatim. Observasi gate loop 91. |
| DEEPLINK-NEGATIVE-EXPIRY-001 | P3 | `DeeplinkService.generateDeeplink` menerima `expiryMinutes` negatif tanpa validasi (hanya null-check ke default 60) — menghasilkan deeplink yang sudah kedaluwarsa sejak lahir melalui `POST /api/v1/deeplinks` tanpa @Valid. Dipin bracketed `DeeplinkServiceTest.negativeExpiryAcceptedAsIsBracketed` (loop 92). Fix saat service disentuh: clamp/validasi expiryMinutes > 0 di service atau DTO. Observasi gate loop 92. |
| PAYMETHOD-CONTEXT-IGNORED-001 | P3 | `PaymentContext.currency/userId/partnerId` tak pernah dibaca `PaymentMethodService` — konteks USD pun tetap mengembalikan daftar berfee IDR, dan metadata PAYLATER selalu `"kycRequired":"true"` bahkan saat eligible. Dipin loop 92 (`currencyContextIgnoredFeesStayIdr` + matriks KYC). Putuskan saat service disentuh: hormati currency konteks atau hapus field dari record. Observasi gate loop 92. |
| APIKEY-METADATA-COLON-SPLIT-001 | — | `storeMetadata` menulis `"userId:createdIso:expiresIso"` tetapi komponen waktu ISO (`Instant.toString()`) sendiri mengandung `:` — `getApiKeyMetadata` yang split pada `:` selalu memotong instant menjadi fragmen tak terparse (`DateTimeParseException`) lalu recover ke null: metadata API key **tidak pernah berhasil dibaca** pada format produksinya sendiri. Dipin `ApiKeyRotationServiceTest.metadataProductionFormatAlwaysRecoversNull` (loop 93). Fix saat service disentuh: delimiter aman (mis. `|`) atau split dari kanan dengan limit yang benar, plus migrasi format tersimpan. Observasi gate loop 93. |
| ANALYTICS-ERRORCOUNT-FROZEN-001 | P3 | `ApiMetrics.record(duration)` tak pernah memperbarui `errorCount` — hanya konstruktor yang menetapkan dari statusCode pertama (`>=400 ? 1 : 0`). Endpoint yang lahir 200 lalu selalu 500 tetap melaporkan errorRate 0%; yang lahir 500 lalu membaik terencerkan salah. Dipin dua arah loop 94 (`metricsErrorCountFrozenFirstOkThenErrorsStayZero`, `metricsErrorCountFrozenFirstErrorDilutes`). Fix saat service disentuh: `record` menerima statusCode dan menaikkan errorCount untuk >=400. Observasi gate loop 94. |
| ANALYTICS-STATUS-IGNORED-KEY-001 | P3 | `buildMetricsKey(path, method, statusCode)` mengabaikan statusCode (`method:path` saja) — semua status melebur satu bucket per endpoint; `bufferSize` pun menghitung panggilan, bukan kunci, sehingga flush batchSize terpicu oleh record berulang pada kunci yang sama. `getMetrics` bahkan mengandalkan pengabaian ini (memanggil dengan status 0). Dipin loop 94. Putuskan saat service disentuh: sertakan dimensi status di key atau dokumentasikan agregasi lintas-status secara eksplisit. Observasi gate loop 94. |
| ANALYTICS-JSON-LOCALE-001 | P3 | `ApiAnalyticsService.toJson` memakai `String.format("%.2f")` tanpa Locale — di locale desimal-koma avgTime ter-render `12,50`, JSON tidak valid secara numerik. Dipin loop 94 dengan fragment bebas-locale + regex `avgTime`. Fix saat service disentuh: `String.format(Locale.ROOT, ...)` (dan parseMetricsJson dummy `Map.of("raw", json)` sebaiknya diganti parser sungguhan sekalian). Observasi gate loop 94. |
| RATEPLAN-STATUS-MAPOF-NPE-001 | P2 | `PartnerRatePlanResource.checkPartnerRateLimitStatus` membangun body 200 dengan `Map.of(... "limitingWindow", result.limitingWindow() ...)` — `Map.of` menolak nilai null, dan bentuk normal untuk partner yang **diizinkan** (`RateLimitCheck.allowAll()` maupun cabang allowed `checkAllWindows`) memiliki `limitingWindow == null`. Akibatnya endpoint status melempar NPE untuk setiap partner yang tidak kena limit; hanya jalur denied yang berhasil. Dipin `PartnerRatePlanResourceTest.checkStatusAllowAllShapeNpesOnNullLimitingWindow` (loop 96). Fix saat resource disentuh: pakai `HashMap`/`LinkedHashMap` (atau omit kunci saat null) di kedua peta status+limits. Observasi gate loop 96. |
| RATEPLAN-ASSIGN-NULLMSG-NPE-001 | P3 | `PartnerRatePlanResource.assignRatePlan` recovery kegagalan membangun `Map.of("error", e.getMessage())` — exception tanpa pesan membuat recovery sendiri NPE, yang lolos sebagai `CompositeException` (kegagalan asli + NPE) alih-alih respons 400. Dipin loop 96 (`assignMessagelessFailureEscapesAsNpe`, assert any-cause NPE). Fix bersama RATEPLAN-STATUS-MAPOF-NPE-001 (satu pola perbaikan peta). Observasi gate loop 96. |
| SIMULATOR-ERROR-JSON-ESCAPE-001 | P2 | `SimulatorGatewayResource.proxy` recovery membangun entity error dengan interpolasi mentah `throwable.getMessage()` ke dalam string JSON — pesan berisi kutip/backslash menghasilkan JSON tidak valid pada respons 503. Dipin hanya untuk pesan benign (`SimulatorGatewayResourceTest.upstreamFailureRecovers503ExactEntityWithMessage`, loop 97); breakout-nya sendiri sengaja TIDAK dipin sebagai perilaku diharapkan. Fix saat resource disentuh: entity terstruktur (Map/record) atau escape JSON yang benar. Observasi gate loop 97. |
| SIMULATOR-HEADERS-NULL-GUARD-001 | P3 | `SimulatorGatewayResource.proxy` memanggil `headers.getHeaderString(...)` tanpa null-guard (berbeda dengan `GatewayDispatchService` yang menjaga null) — NPE bila headers null. Tak terjangkau dari container (@Context selalu ada) sehingga dikecualikan dari pin loop 97 per kebijakan loop94. Fix murah saat disentuh: guard null seperti dispatch. Observasi gate loop 97. |
| CHECKOUT-PAGE-AMOUNT-NPE-001 | P3 | `CheckoutResource.checkoutPage` memanggil `session.amount().toPlainString()` di dalam try yang hanya menangkap IllegalArgumentException — sesi yang dibuat dengan amount null (createCheckoutToken menyimpan amount verbatim tanpa validasi apa pun) membuat halaman checkout melempar NPE alih-alih 404/400. Dipin type-only loop 97 (`checkoutPageNullAmountNpesAndPropagates`). Fix saat resource disentuh: validasi amount di create (DTO @NotNull/@Positive) atau tangani null amount di page. Observasi gate loop 97. |
| CHECKOUT-PAYLOAD-NULL-001 | P3 | `CheckoutResource.completeCheckout` memanggil `payload.get(...)` tanpa null-check — payload null (body kosong?) akan NPE sinkron. Reachability container (RESTEasy: null vs 400) tak terbukti di plain-unit sehingga dikecualikan dari pin loop 97. Verifikasi via IT dengan body kosong; bila null mencapai method, kembalikan 400 `paymentMethod is required`. Observasi gate loop 97. |
| DEEPLINK-NULL-REQUEST-001 | P3 | `DeeplinkResource.generateDeeplink` memanggil accessor `request.action()/token()` pada baris log sebelum service — request null NPE sinkron di situ (service sendiri juga NPE mandiri). Reachability container untuk POST body kosong tak terbukti di plain-unit sehingga dikecualikan dari pin loop 98 per kebijakan loop94/97. Verifikasi via IT dengan body kosong; bila null mencapai method, kembalikan 400. Observasi gate loop 98. |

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
| Velocity check      | `VelocityGuard` (transaction-service) | Redis INCR + EXPIRE              |
| Session cache       | `authStore`                           | Zustand in-memory (no persist)   |
| API rate limiting   | `gateway-service`                     | Bucket4j                         |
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
