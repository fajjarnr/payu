# Idempotency Starter Activation Audit (loop 43 — 2026-12-11)

Audit sebelum batch rebuild dengan starter api-commons yang diperbaiki
(loop 38: registrasi interceptor kini andal via `ObjectProvider`).
Metode hitung: kemunculan anotasi `@Idempotent` di `src/main` Java
(komentar dikecualikan). Total: **87 handler** (86 + 1 support loop 157), semuanya
`@Idempotent(required = true)` (57 polos + 30 dengan
`headerName = "X-Idempotency-Key"` eksplisit — default anotasi pun
`X-Idempotency-Key`); nol `required=false`, nol class-level, nol
meta-annotation. Scope: `@Idempotent` Spring saja — filter Quarkus
gateway dan idempotency opsional Python analytics di luar scope.

Mekanisme aktivasi per rebuild: pattern efektif =
`payu.idempotency.interceptor.path-pattern` (default tunggal
`/api/**`, `IdempotencyProperties.java:64`); rantai bean
repository→service→interceptor mensyaratkan bean
`DistributedAtomicCache` (cache-starter — dependensi compile
api-commons, sehingga terbawa transitif ke semua pemakai api-commons
termasuk loan-origination) dengan `matchIfMissing=true`.
Satu-satunya override pattern di repo: fx (`/v1/**`, loop 38).
Registrasi manual `WebConfig`: **tidak ada yang tersisa** (billing
dihapus loop 38). Gateway `IdempotencyFilter.FINANCIAL_PATHS`
menegakkan KEHADIRAN key (bukan format UUID) di sebagian besar path
finansial — komentarnya mengklaim mencakup semua handler
`@Idempotent`, tetapi daftarnya melewatkan `/api/v1/accounts/**`,
`/api/v1/promotions/**`, dan path bare partner
(`/v1/merchants`, `/merchants`, `/pay`).

## Matriks per service

| Service | Handler | Path dasar | Pattern efektif | Caller in-repo | Vonis |
| :--- | ---: | :--- | :--- | :--- | :--- |
| fx-service | 2 | `/v1/conversions` | `/v1/**` (override lokal) | web-app `FxService` UUID | **LIVE** (loop 38) |
| billing-service | 5 | `/api/v1/payments\|subscriptions\|topup` | `/api/**` | web-app `getFinancialMutationHeaders` UUID | **LIVE** (loop 38) |
| dispute-service | 8 | `/api/v1/disputes\|refunds` | `/api/**` | gateway presence; tak ada caller web langsung | **LIVE** (loop 39) |
| account-service | 5 | `/api/v1/accounts/**` | `/api/**` | beneficiaries: header UUID ✓; **register: TANPA header di 2 situs** (`onboarding-form.tsx:93`, `AccountService.ts:77`); budgets: tak ada caller mutasi in-repo | **NEEDS-CALLER-FIX** — onboarding `POST /accounts/register` akan 400 saat rebuild; tambah header UUID di kedua situs atau cabut `@Idempotent` dari `/register` dengan rasional |
| investment-service | 5 | `/api/v1/investments` | `/api/**` | web-app `getFinancialMutationHeaders` UUID di semua mutasi | ACTIVATES-CLEANLY |
| lending-service | 5 | `/api/v1/lending` | `/api/**` | web-app `idempotencyKeyFor` (UUID-shaped deterministik) | ACTIVATES-CLEANLY |
| loan-origination-process | 2 | `/api/v1/loan-origination` | `/api/**` | gateway presence ✓ | ACTIVATES-CLEANLY-PENDING-ENV-VERIFICATION — rantai bean aktif via cache-starter transitif dari api-commons; wiring HotRod per-env belum terbukti di sit/uat (overlay per-service sit/uat tak membawa komponen dev-cache; butuh render Argo + log registrasi) |
| promotion-service | 1 | `/api/v1/promotions/apply` | `/api/**` | tak ada caller in-repo; `@RequestHeader(required=true)` sudah menegakkan kehadiran hari ini | ACTIVATES-CLEANLY |
| transaction-service | 11 | `/api/v1/**` (disbursements, split-bills, scheduled-transfers, va, transactions) | `/api/**` | web-app UUID ✓; mobile komposit `{op}::{userId}::{uuid}` ✗; **callback BI-FAST `POST /disbursements/callback` tanpa header** (permitAll eksternal; simulator `WebhookDispatcher` hanya kirim Content-Type/timestamp/signature) ✗ | ACTIVATES-CLEANLY (web); mobile = precondition aktivasi mobile; callback = **NEEDS-CALLER-FIX/DECISION** sebelum rebuild (ajar caller kirim key, atau kecualikan callback dari `@Idempotent` — semantik dedupe callback milik state machine disbursement) |
| wallet-service | 34 | `/api/v1/**` + alias `/wallet-api/v1/pockets` | `/api/**` | web-app UUID ✓ (pockets pakai varian `/api/v1/wallets/pockets`); mobile pocket-transfer komposit ✗; **backend partner `WalletSettlementAdapter` kirim `snap-transfer-{referenceId}` / `snap-refund-{refundId}` non-UUID ✗** (`WalletSettlementAdapter.java:63,82` → `POST /api/v1/wallets/transfer[/reverse]`) | **NEEDS-CALLER-FIX** (backend) — settlement SNAP akan 400 saat rebuild wallet; selebihnya ACTIVATES-CLEANLY (web); alias `/wallet-api/**` inert tanpa caller |
| partner-service | 8 | `/v1/merchants\|/merchants`, `/v1/partners/**\|/partners/**`, `/v1/pay\|/pay`, SnapBi `/v1/partner/**` + `/v1.0/**` | `/api/**` (tak cocok satu pun) | eksternal (SNAP-BI integrator) — format key tak diketahui | **INERT — NEEDS-DECISION**: opsi pattern `/**` lokal vs starter multi-pattern vs configurer manual, plus konfirmasi format key integrator eksternal sebelum validasi UUID menyala |
| support-service | 1 | `/api/v1/support/tickets` | `/api/**` | web-app `getFinancialMutationHeaders` UUID per-call (loop 157) | **LIVE** (loop 157; body replay identik sejak loop 158) — `SupportTicketIdempotencyIT`: missing-key 400, duplicate replay create×1 dengan body sama, mismatch 409. Residu: header `Location` belum ter-replay (`IDEMPOTENCY-REPLAY-LOCATION-001`) |

Service tanpa handler `@Idempotent` (aktivasi no-op):
auth, backoffice, cms, compliance, integration, product-catalog,
statement.

## Catatan pemanggil

- **Web-app**: semua situs relevan mengirim key UUID-shaped —
  `crypto.randomUUID()` primer, `idempotencyKeyFor` deterministik
  berbentuk-UUID, `getFinancialMutationHeaders`. Residu yang
  diterima eksplisit: fallback terakhir `generateUUID`
  (`lib/utils.ts:36`, format `Date.now()-rand36`) tidak
  berbentuk-UUID dan akan 400 bila `crypto.randomUUID` tak tersedia
  (app HTTPS = secure context; risiko rendah, dicatat sebagai
  keputusan — pola fix fx loop 38 adalah bentuk perbaikannya bila
  ingin ditutup di `generateUUID` bersama).
- **Mobile** (`frontend/mobile/utils/idempotency.ts:57-64`):
  key komposit `{operation}::{userId}::{uuid}` dikirim sebagai
  `X-Idempotency-Key` (`services/api.ts:72`; caller transaction
  transfer/topup/qris + wallet pocket-transfer) — **gagal regex
  UUID** (`IdempotencyKey.java:34`) di interceptor mana pun yang
  aktif, termasuk billing yang sudah live hari ini; bukti mobile
  memang bukan caller live (deferred READY-061). Fix: kirim UUID
  polos di wire, simpan komposit hanya untuk storage lokal.
- **E2E scripts**: `uuidgen` ✓ (`fx-rates.sh`, `transaction-history.sh`).
- **Gateway**: presence-only di `FINANCIAL_PATHS` — key non-UUID
  lolos gateway lalu 400 di service setelah aktivasi; itulah
  tepatnya invarian yang dijaga tiket-tiket lanjutan di bawah.

## Tiket lanjutan (dibuka loop 43)

- `IDEMPOTENCY-PARTNER-PATH-001` — keputusan pattern + format key eksternal partner/SNAP.
- `IDEMPOTENCY-LOAN-ENV-001` — verifikasi wiring HotRod loan-origination sit/uat.
- `IDEMPOTENCY-CALLER-FIX-001` — header register onboarding (2 situs) + fallback `generateUUID` + identifikasi caller budgets.
- `IDEMPOTENCY-MOBILE-KEY-001` — mobile kirim UUID polos; precondition READY-061.

Bukti aktivasi live (log `Registering IdempotencyInterceptor…`)
hanya untuk fx, billing, dispute — service lain masih memakai
starter lama sampai rebuild masing-masing.

## Disposisi loop 44 (2026-12-11)

- `IDEMPOTENCY-CALLER-FIX-001` SELESAI kecuali budgets: onboarding register kirim header UUID di kedua situs; fallback terakhir `generateUUID` kini UUID-shaped; `WalletSettlementAdapter` derive UUID deterministik (`UUID.nameUUIDFromBytes` atas seed komposit — pola sama dengan `VaSimulatorService`); `@Idempotent` dicabut dari callback disbursement (dedupe milik IMP-5 state machine; kontrak webhook eksternal tanpa key). Residual terbuka: caller mutasi budgets tak teridentifikasi (tetap di tiket yang sama, disempitkan).
- Callback via gateway tetap terblokir dua lapis (401 AuthorizationFilter + 400 IdempotencyFilter) — jalur ter-deploy langsung ke service; tiket baru `IDEMPOTENCY-GATEWAY-CALLBACK-001`.

## Disposisi loop 45 (2026-12-11)

- `IDEMPOTENCY-LOAN-ENV-001` SELESAI: wiring HotRod per-service sit/uat untuk
  fx/billing/dispute/loan kini memakai patch env plain-cache yang sama
  (server-list/cache-name dari ConfigMap `service-endpoints`,
  `USE_SSL=false`); log live `servers: payu-cache:11222` di semua sel.
  Loan di-rebuild ke 1.18.76 — baris `Registering…` kini muncul di
  dev/sit/uat SETELAH fix starter `orderedStream()` (`getIfAvailable()`
  terbukti kosong di loan pada urutan bean-nya).
- Bukti aktivasi live kini: fx, billing, dispute, loan-origination-process
  (log registrasi terverifikasi ketiga env).
- Tiket baru `IDEMPOTENCY-ENV-AUDIT-001`: kelas defect yang sama di
  overlay per-service preprod (render 0 env cache) dan service sit live
  lain (wallet/auth/account/transaction terlog `localhost:11222`)
  — audit + patch sebelum batch rebuild; prod tetap gerbang
  PROD-READINESS.

## Disposisi loop 46 (2026-12-11)

- `IDEMPOTENCY-ENV-AUDIT-001` SELESAI: patch plain-cache di 46 overlay
  per-service (14× sit/uat + 18 preprod). Sit/uat live: 28/28
  `servers: payu-cache:11222`; baris `Registering…` tetap hanya
  partner+transaction (image starter baru) — 12 service lain menunggu
  rebuild batch (env kini benar, aktivasi interceptor menyusul image).
- Preprod: patch git-only; dijaga deny syncWindow proyek `payu-preprod`
  dan ConfigMap `service-endpoints` yang belum ada (0 pod). Inert sampai
  bootstrap preprod. Prod: tak disentuh (PROD-READINESS, bentuk mTLS).

## Disposisi loop 47 (2026-12-11)

- `IDEMPOTENCY-MOBILE-KEY-001` SELESAI: semua situs generate mobile
  (transfer/topup/qris/wallet/offline-queue) kini menghasilkan UUID polos;
  key komposit legacy di dua store (keystore + offline queue) dinormalkan
  di lapisan api saat kirim — tanpa migrasi, kedaluwarsa alami 24 jam.
- Mobile kini memenuhi kontrak wire starter di kelima situs; aktivasi
  penuh (READY-061) tetap terpisah.
