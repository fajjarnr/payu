# 🏦 PayU Gateway Architecture — Integration Guide

> **Dokumen ini menjelaskan arsitektur PayU sebagai Bank/Payment Gateway**
> yang akan diintegrasikan dengan project-project eksternal (TokoBapak, Nobar, Dolan, Sinau, Maca).
>
> Untuk bug yang perlu diperbaiki → [`TODOS.md`](./TODOS.md)
> Untuk deployment history & scorecard → [`PROGRESS.md`](./PROGRESS.md)

---

## 🎯 Visi: PayU sebagai Payment Gateway

PayU bukan hanya digital banking standalone — ini adalah **payment infrastructure**
yang akan melayani multiple project eksternal:

| Project       | Tipe                                              | Kebutuhan PayU                                                                                                                             |
| :------------ | :------------------------------------------------ | :----------------------------------------------------------------------------------------------------------------------------------------- |
| **TokoBapak** | E-commerce (a la Tokopedia)                       | Checkout payment, escrow, settlement ke merchant, refund/dispute                                                                           |
| **Nobar**     | Streaming subscription (a la Netflix)             | Recurring billing, auto-debit bulanan, grace period                                                                                        |
| **Dolan**     | Travel & booking (a la Traveloka/Booking/Airbnb)  | Booking payment, split payment (flight+hotel), partial refund, multi-currency (international travel), escrow host payout (Airbnb model)    |
| **Sinau**     | Online learning (a la Udemy)                      | Course purchase (one-time), subscription plan (monthly/yearly), instructor payout/settlement, promo/coupon redemption, installment payment |
| **Maca**      | Digital publishing (a la Gramedia/Packt/O'Reilly) | E-book purchase, subscription (library access), author royalty settlement, bundle pricing, in-app purchase                                 |
| _(future)_    | Projekt lain                                      | API key, sandbox, SNAP-BI compliant endpoint                                                                                               |

---

## 🔁 Revisi Evaluasi: Service yang Awalnya Dikira Overkill

Dengan konteks sebagai payment gateway, beberapa service yang sempat dievaluasi
sebagai "terlalu kompleks" justru menjadi **essential**:

| Service                     | Alasan Dievaluasi Overkill | Kenapa Justru Penting                                                                                                                                                 | Keputusan                                                                    |
| :-------------------------- | :------------------------- | :-------------------------------------------------------------------------------------------------------------------------------------------------------------------- | :--------------------------------------------------------------------------- |
| `partner-service` + SNAP-BI | Tanpa BI test environment  | SNAP-BI adalah standar integrasi resmi BI Indonesia untuk semua mitra                                                                                                 | ✅ **PERTAHANKAN — fix bugs**                                                |
| `api-portal-service`        | "Tidak ada user portal"    | Tim dev TokoBapak/Nobar/Dolan/Sinau/Maca butuh sandbox untuk test sebelum production                                                                                  | ✅ **PERTAHANKAN — fix in-memory**                                           |
| `compliance-service`        | "Tidak ada regulator"      | OJK mensyaratkan AML audit trail untuk payment processor                                                                                                              | ✅ **PERTAHANKAN — fix model mismatch**                                      |
| `shared/saga-starter`       | "Enterprise overkill"      | Escrow TokoBapak (buyer→PayU→merchant) butuh saga compensation                                                                                                        | ✅ **PERTAHANKAN**                                                           |
| `fx-service`                | "IDR only cukup"           | Dolan **pasti butuh FX** untuk booking hotel/flight internasional. TokoBapak juga jika ada merchant luar negeri. Maca untuk pembelian e-book publisher internasional. | ✅ **PERTAHANKAN & PRIORITASKAN — fix estimate endpoint, connect ke wallet** |
| `shared/cache-starter`      | "Spring @Cacheable cukup"  | Gateway serve multiple clients — performance multi-layer justified                                                                                                    | ✅ **PERTAHANKAN — fix stale-while-revalidate**                              |

---

## 🔴 Yang Tetap Direkomendasikan Dihapus/Disederhanakan

Meski konteks berubah, beberapa fitur tetap tidak relevan untuk payment gateway:

| ID           | Fitur                           | Service              | Alasan                                                                                                                                                      | Rekomendasi                                                                                                 |
| :----------- | :------------------------------ | :------------------- | :---------------------------------------------------------------------------------------------------------------------------------------------------------- | :---------------------------------------------------------------------------------------------------------- |
| ~~SIMP-001~~ | ✅ **A/B Testing Service**         | ~~`ab-testing-service`~~ | ~~Payment gateway tidak perlu A/B test infrastrukturnya sendiri. TokoBapak/Nobar yang akan A/B test — bukan PayU. Struktur data juga broken (XBUG-003).~~ **COMPLETED**: Seluruh direktori `backend/ab-testing-service/` dihapus termasuk referensi modul di `backend/pom.xml` dan agregasi OpenAPI api-portal (CHANGELOG SIMP-001); ketiadaan modul kini dipin kontrak `tests/infrastructure/test_gateway_arch_doc_contract.py` (loop 195). | ~~Hapus. Pakai feature flags via config/env var.~~ Selesai — feature flags via config/env var bila dibutuhkan. |
| ~~SIMP-002~~ | ✅ **Gamification XP/Badge/Level** | `promotion-service`  | ~~XP, badge, streak bukan concern payment gateway. TokoBapak/Nobar punya gamifikasi sendiri. Loyalty points & cashback tetap relevan sebagai banking feature.~~ **COMPLETED**: 28 file gamifikasi dihapus termasuk `GamificationService.java` (518 baris, banyak bugs) dan `GamificationResource`; keenam tabel gamifikasi di-drop via Flyway `V5__drop_gamification_tables.sql`; keep-set `LoyaltyPointsService` + `CashbackService` dipertahankan (CHANGELOG SIMP-002). | ~~Hapus `GamificationService.java`. Keep `LoyaltyPointsService` + `CashbackService`.~~ Selesai. |
| **SIMP-003** | **Robo-Advisory**               | `analytics-service` | Robo-advisory tinggal di analytics-service (`src/app/ml/robo_advisory.py`, 306 baris, endpoint `POST /robo-advisory`), **bukan** investment-service — investment terverifikasi robo-free (portfolio view + mutual fund dipertahankan apa adanya). ML model, data historis, dan izin OJK (SPAM) tetap di luar scope payment gateway inti. | Hapus modul robo-advisory di analytics-service (engine + endpoint + schema terkait). Investment-service tidak diubah. |

---

## ⚠️ Pertanyaan Arsitektur yang Perlu Dijawab

Beberapa komponen memerlukan klarifikasi scope sebelum bisa diputuskan:

| ID           | Komponen              | Pertanyaan                                                                                                                                                                          | Dampak                                                                     |
| :----------- | :-------------------- | :---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | :------------------------------------------------------------------------- |
| **ARCH-001** | **KYC Service**       | KYC di level PayU (untuk buka akun) atau di level project client? Saat ini KYC ada di PayU untuk user PayU. Tapi jika user TokoBapak tidak perlu akun PayU terpisah, KYC redundant. | Menentukan apakah `kyc-service` perlu simplify atau justru diperkuat       |
| **ARCH-002** | **Statement Service** | Statement untuk end-user PayU (PDF download di web-app) atau untuk project client (JSON/CSV export via API)?                                                                        | Jika untuk project client: ubah output format, tidak perlu PDF             |
| **ARCH-003** | **Support Service**   | Support ticket dari end-user PayU, atau dari project client yang mengalami masalah integrasi?                                                                                       | Jika keduanya: perlu multi-tenancy di support-service (ticket per partner) |
| **ARCH-004** | **CMS Service**       | Banner/konten hanya untuk PayU web-app, atau project client juga bisa push konten mereka via CMS PayU?                                                                              | Menentukan apakah CMS perlu multi-tenant mode                              |

---

## 🔑 Gap Kritis yang HARUS Diisi untuk Gateway Role

Berikut adalah fitur yang **belum ada sama sekali** tapi wajib untuk payment gateway:

### 🔴 P0 — Blocker untuk integrasi apapun

| ID          | Gap                                     | Detail                                                                                                                                                                                                                                              | Relevan Untuk                                                                                                                                                  |
| :---------- | :-------------------------------------- | :-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | :------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| ~~GAP-001~~ | ✅ **Outbound Webhook**                 | ~~PayU harus bisa notify partner saat transaksi selesai/gagal.~~ **COMPLETED Mar 16**: Created `FinancialEventConsumer` in partner-service — multi-topic Kafka consumer (20 topics total: 15 financial + 5 escrow) routing events to `WebhookDispatcherService` with HMAC-SHA256 signed delivery. Refactored `SubscriptionEventConsumer` for StringDeserializer compatibility. | TokoBapak (payment confirmation), Nobar (subscription activated), Dolan (booking confirmed/cancelled), Sinau (enrollment confirmed), Maca (purchase delivered) |
| ~~GAP-002~~ | ✅ **Multi-Tenancy**                    | ~~`partner-service` menyimpan partner tapi tidak ada data isolation.~~ **COMPLETED Mar 16**: Added `@TenantAware` + `TenantEntityListener` + `tenantId` column across 23 microservices. Flyway migrations for all tables. Gateway `TenantFilter` updated with `X-Partner-Id` fallback. **Errata 2026-12-13 (loop 199)**: recount hari ini substring `tenantId` (≥1 file `.java` di `src/main` per service, direktori service top-level `backend/` kecuali `shared`/`simulators`) = 10 dari 24 microservice; hitungan substring bukan bukti adopsi — mekanisme `@TenantAware`/`TenantEntityListener` hanya mengisi entitas beranotasi. Angka 23 di atas adalah klaim tanggal-selesai 16 Mar. | Semua project client                                                                                                                                           |
| ~~GAP-006~~ | ✅ **Idempotency Global**               | ~~Semua payment endpoint harus support `X-Idempotency-Key`.~~ **COMPLETED Mar 16**: `@Idempotent(required=true)` annotations added to 48 financial endpoints across 5 services (lending, fx, dispute, transaction, wallet). Gateway `IdempotencyFilter` FINANCIAL_PATHS expanded from 9 to 28. **Errata 2026-12-13 (loop 196, menggantikan errata loop 48)**: recount — 86 penggunaan `@Idempotent(` di 12 service (aturan hitung: occurrence `@Idempotent(` di baris non-komentar `backend/*/src/main/**`, kecuali `backend/shared/**`; service = direktori modul backend); `FINANCIAL_PATHS` 24 entri (`IdempotencyFilter.java:60`). Angka di atas adalah klaim per-tanggal selesai; hitungan drift seiring adopsi anotasi dan kini dipin kontrak `tests/infrastructure/test_gateway_arch_doc_contract.py`. | Semua financial endpoints                                                                                                                                      |
| ~~GAP-007~~ | ✅ **Escrow / Payment Holding Enhanced** | ~~Escrow mechanism sudah ada di wallet-service.~~ **COMPLETED Mar 16**: Added Kafka event publishing for escrow state changes (held/released/settled/refunded/expired) via transactional outbox pattern. `WalletEventPublisherPort` extended with 5 escrow event methods. `FinancialEventConsumer` listens to 5 escrow topics for webhook delivery. | TokoBapak, Dolan                                                                                                                                               |
| ~~GAP-008~~ | ✅ **Recurring / Subscription Billing** | ~~Nobar: auto-debit streaming bulanan.~~ **COMPLETED Feb 28**: Subscription event webhooks dengan `SubscriptionEventAdapter`, event types: `subscription.created`, `subscription.renewed`, `subscription.cancelled`, `subscription.payment_failed`. **Errata 2026-12-17**: konstanta aktual di `SubscriptionEvent` = `subscription.created`, `charge.succeeded`, `charge.failed`, `subscription.due` — nama `subscription.renewed`/`subscription.cancelled`/`subscription.payment_failed` tidak ada di billing-service `src/main`; adapter mem-publish topic `payu.billing.subscription-event.v1` (created/charge.succeeded/charge.failed) dan `payu.billing.subscription-due.v1` (`subscription.due`). | Nobar, Sinau, Maca                                                                                                                                             |

### 🟠 P1 — Diperlukan setelah integrasi pertama

| ID          | Gap                                | Detail                                                                                                                                                                                                                        | Relevan Untuk                 |
| :---------- | :--------------------------------- | :---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | :---------------------------- |
| ~~GAP-003~~ | ✅ **Settlement & Reconciliation** | ~~Daily/weekly settlement ke masing-masing partner.~~ **COMPLETED Feb 28**: Settlement batch job dengan state machine (PENDING→PROCESSING→COMPLETED/FAILED/OVERRIDDEN), reconciliation report, discrepancy detection + alert. **Errata 2026-12-17**: state machine domain `SettlementBatch` hanya PENDING→PROCESSING→COMPLETED/FAILED; `manualOverride()` hanya menerima FAILED lalu set `status = COMPLETED` dengan `failureReason` prefix `"OVERRIDE: "` — enum `SettlementStatus.OVERRIDDEN` ada (dibaca `isCompletedSettlement`) tetapi tidak pernah di-assign di `backend/wallet-service/src/main`. Reconciliation report + `detectDiscrepancies`/`addDiscrepancy` ada; job terjadwal hanya `log.warn` lalu fail batch saat discrepancy — tidak ada wiring alert/notifikasi. | TokoBapak, Dolan, Sinau, Maca |
| ~~GAP-004~~ | ✅ **Rate Card per Partner**       | ~~TokoBapak: 1.5% per transaksi.~~ **COMPLETED Feb 28**: Rate card engine dengan 3 fee types (FLAT, PERCENTAGE, TIERED), min/max caps, partner-specific pricing. **Errata 2026-12-17**: snapshot tree per tanggal ini hanya domain `partner-service` (`RateCard`, `FeeTier`, `FeeType`, `FeeCalculationResult`) + `RateCardTest` — belum ada controller, repository, service, persistence, atau migrasi yang mereferensikan `RateCard`; `tenantId` adalah field domain saja (tanpa wiring pricing runtime per-partner). | Semua project client          |
| ~~GAP-009~~ | ✅ **Refund & Dispute**            | ~~TokoBapak: refund jika barang tidak sampai.~~ **COMPLETED Feb 28**: New `dispute-service` with full refund (PENDING→PROCESSING→COMPLETED/FAILED) and dispute (OPEN→INVESTIGATING→RESOLVED/ESCALATED) lifecycle. **Errata 2026-12-17**: enum aktual — `RefundStatus` juga punya `CANCELLED` (`Refund.cancel()` dijaga hanya dari `PENDING`), dan `DisputeStatus` juga punya `REJECTED`; guard aktual `Dispute.reject()` hanya menolak `RESOLVED`/`REJECTED` sehingga `OPEN`, `INVESTIGATING`, dan `ESCALATED` lolos (javadoc enum yang menyebut OPEN/INVESTIGATING tidak sinkron dengan guard). | TokoBapak, Dolan, Sinau       |

### 🟠 P2 — Nice to have

| ID          | Gap                                       | Detail                                                                                                                                                                                                                                             |
| :---------- | :---------------------------------------- | :------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| ~~GAP-005~~ | ✅ **API Key Management**                 | ~~5 project client butuh stable API key.~~ **COMPLETED Feb 26**: Full API key lifecycle in `partner-service`. SHA-256 hash storage, `payu_live_`/`payu_test_` prefixes, rotation with 30-day grace period, max 5 keys/partner.                     |
| ~~GAP-010~~ | ✅ **Multi-Currency Settlement**          | ~~Dolan FX untuk international booking.~~ **COMPLETED Feb 28**: FX rate locking 15m window, partner currency preference, auto-conversion at settlement time. **Errata 2026-12-17**: validitas rate 15 menit ada (`FxRateService.RATE_VALIDITY_MINUTES = 15`; `FxRateProviderAdapter` memberi `validUntil` +15m; scheduler refresh tiap 15m; `fx.provider.max-age` default 5m); di `wallet-service/src/main` konversi FX hanya di `PocketService.getTotalBalanceInCurrency` via `FxRateProviderPort` — `SettlementService.processDailySettlement` membuat batch dengan currency `"IDR"` tanpa konversi FX; tidak ada field preferensi mata uang partner (`preferredCurrency`/`defaultCurrency`/`currencyPreference`) di `partner-service/src/main`.                                                                                       |
| ~~GAP-011~~ | ✅ **Split Payment**                      | ~~Dolan: flight + hotel + insurance dalam 1 checkout.~~ **COMPLETED Feb 26**: Multi-merchant split payment in `wallet-service` with percentage/fixed/mixed types, largest-remainder rounding, atomic execution, full reversal support. **Errata 2026-12-17**: eksekusi split bukan atomik — `SplitPaymentService.doExecuteSplit` menyimpan checkpoint awal sebelum transfer pertama lalu `reconcileExecution()` mentransfer tiap leg non-`CREDITED` dan menyimpan progres setelah `markCredited`; `executeSplit`/`doExecuteSplit`/`reconcileExecution` tanpa `@Transactional` (tiap leg commit terpisah), kegagalan leg → `RECONCILIATION_REQUIRED` dan sweep `reconcile()` mengulang leg yang belum `CREDITED` (komentar adapter: "non-atomic by design"). Pembulatan bukan largest-remainder umum: `SplitPaymentRule.computePercentageSplit` memberi sisa ke recipient terakhir (FIXED: sisa ke prioritas pertama). Reversal penuh ada via `reverseExecution` (`@Transactional`; reverse + reserve/commit debit recipient + credit payer + reversal journal).             |
| ~~GAP-012~~ | ✅ **Installment / PayLater Integration** | ~~Dolan: booking tiket pesawat Rp5jt bisa dicicil 3x/6x/12x.~~ **COMPLETED Feb 28**: Gateway-facing installment checkout in `lending-service`. Tenor options (3x/6x/12x), checkout flow with PayLater credit check, repayment schedule generation. |
| ~~GAP-013~~ | ✅ **Revenue Share / Royalty Engine**     | ~~Sinau: 70% instructor + 30% platform.~~ **COMPLETED Feb 28**: Revenue split engine dengan priority-based stakeholder ordering, monthly royalty statements.                                                                                       |

---

## 🟢 Arsitektur yang Sudah Tepat

Yang sudah ada dan relevan untuk payment gateway:

| Komponen                             | Kenapa Tepat                                                                        |
| :----------------------------------- | :---------------------------------------------------------------------------------- |
| `gateway-service` (Quarkus)          | Rate limiting per partner client, routing — essential                               |
| `partner-service` + SNAP-BI          | Standar BI Indonesia untuk integrasi mitra — arah benar, fix bugs                   |
| `shared/outbox-starter`              | At-least-once Kafka delivery via transactional outbox (duplikat mungkin saat retry; konsumen wajib idempotent) — critical untuk financial events |
| `shared/saga-starter`                | Distributed transaction compensation — vital untuk escrow TokoBapak                 |
| `transaction-service` sharding       | Handle concurrent high-volume dari 5 partner (TokoBapak, Nobar, Dolan, Sinau, Maca) — kode ada (`ShardingConfig`/`ShardRouter`/V5) tetapi nonaktif default (`sharding.enabled=false`) |
| `wallet-service` double-entry ledger | Audit-grade untuk reconciliation + escrow balance tracking                          |
| `api-portal-service` sandbox         | Onboarding tim dev 5 partner project sebelum production                             |
| `compliance-service` (regulatory audit reporting) | OJK requirement untuk payment processor — permukaan audit nyata (audit reports + GDPR data-access audit); AML screening tidak diimplementasikan di service ini (`AML` hanya label enum `ComplianceStandard`) |
| `auth-service` (Keycloak-backed auth + PIN step-up) | Payment gateway handle uang orang lain — security tidak bisa dikurangi; risk-based MFA sebagai mekanisme login-time tidak diimplementasikan di `src/main` (path `/mfa/*` diizinkan tetapi tanpa handler; `RiskEvaluationService` hanya mencatat known-IP saat login sukses (pencatatan known-device dinonaktifkan — call-nya dikomentari mati)) |
| `api-commons` `WebhookProcessor`     | **Inbound** webhook handling (dari bank, QRIS) — sudah bagus; outbound kini di partner-service (`WebhookDispatcherService` + `FinancialEventConsumer`, GAP-001) |
| `api-commons` `RateLimitAspect`      | Rate limiting per endpoint — historis: BUG-BE-090 terverifikasi fixed (Lua script), BUG-BE-091 Won't Do/superseded IMP-005; kini fail-closed per-account key (LOGIN-004) |

---

## 🏗️ Target Integration Architecture

```text
┌──────────────────────────────────────────────────────────────────┐
│                    PROJECT CLIENT ECOSYSTEM                      │
├──────────┬──────────┬──────────┬──────────┬─────────────────────┤
│TokoBapak │  Nobar   │  Dolan   │  Sinau   │  Maca              │
│e-commerce│streaming │travel    │learning  │digital publishing   │
│escrow    │recurring │booking   │course    │e-book + subscription│
│refund    │auto-debit│split-pay │installmt │royalty settlement   │
└────┬─────┴────┬─────┴────┬─────┴────┬─────┴────┬────────────────┘
     │          │          │          │          │
     └──────────┴──────────┴──────────┴──────────┘
                           │
                    SNAP-BI / REST API
                           ▼
              ┌─────────────────────────────┐
              │ [future] 3scale (APIcast)   │  ← API Management (5+ partner)
              │  developer portal, analytics │     (IMP-019/020) — see §3scale below
              │  rate plans, API lifecycle   │
              └──────────┬──────────────────┘
                         ▼
  partner-service ──── api-portal-service (sandbox, docs)
        │
        │  API Key Auth + HMAC Signing
        ▼
  gateway-service (rate limiting, routing, JWT, idempotency)
        │
        ├──── transaction-service (one-time payment, QRIS, BI-FAST)
        │           └── wallet-service (escrow hold, commit, release)
        │
        ├──── billing-service (subscription Nobar/Sinau/Maca recurring)
        │
        ├──── partner-service (webhook notify all partners)
        │
        ├──── wallet-service (settlement: payout, revenue share, royalty)
        │           └── fx-service (multi-currency for Dolan/Maca)
        │
        ├──── lending-service (installment/PayLater for Dolan/Sinau)
        │
        ├──── compliance-service (regulatory audit reporting)
        │
        └──── notification-service (internal + partner alert)
```

### Partner Payment Model Summary

| Partner       | Payment Model                                              | Settlement Model                               | Unique Needs                                                    |
| :------------ | :--------------------------------------------------------- | :--------------------------------------------- | :-------------------------------------------------------------- |
| **TokoBapak** | One-time checkout, escrow                                  | Daily payout ke merchant setelah buyer confirm | Escrow, refund/dispute, multi-merchant                          |
| **Nobar**     | Recurring monthly subscription                             | Monthly flat fee                               | Auto-debit, grace period, dunning                               |
| **Dolan**     | Booking payment (flight+hotel+insurance), split payment    | Payout ke hotel/airline/host setelah check-in  | Multi-currency (FX), split payment, partial refund, escrow host |
| **Sinau**     | One-time course purchase + subscription plan + installment | 70/30 revenue share ke instructor per sale     | Revenue share engine, installment, promo/coupon                 |
| **Maca**      | E-book purchase + library subscription                     | 80/20 royalty ke author/publisher per sale     | Royalty engine, bundle pricing, subscription                    |

---

## 📋 Roadmap Integrasi

### Phase 1: Foundation ✅ COMPLETED

- [x] ~~Fix BUG-BE-001 — Gateway JWT validation~~ ✅ Fixed with `nimbus-jose-jwt`
- [x] ~~Fix BUG-BE-002 — Auth in-memory state → Redis~~ ✅ Fully moved to Redis **Errata 2026-12-17**: tidak absolut — `StepUpController`/`BiometricController` memakai Redis TTL 180s (`stepup:challenge:`/`bio:challenge:`) dengan fallback in-memory (`InMemoryFallback`/`InMemory` `ConcurrentHashMap`) saat Redis gagal; `BiometricController.REGISTRATIONS` (WebAuthn) tetap in-memory-only; replay jti DPoP memakai `DistributedCache` (Hot Rod/cache-starter, bean opsional) dengan fallback `ConcurrentHashMap` `fallbackJti` di `DPoPProofValidator`
- [x] ~~Fix BUG-BE-035 — Partner token store → Redis~~ ✅ Fixed **Errata 2026-12-17**: penyimpanan token aktual memakai `DistributedCache` (cache-starter Hot Rod/Infinispan; `HotRodDistributedCacheServiceImpl` extends `DistributedCacheService`) di `SnapBiTokenService` dengan prefix `snapbi:token:` — bukan Redis RESP; nama variabel `redisKey`/log "Redis store" warisan, dan partner-service `src/main` tidak memakai Redis client
- [x] ~~Implement GAP-002 — Multi-tenancy (data isolation per partner)~~ ✅ Feb 26 — `TenantFilter`, `@TenantAware`, `TenantEntityListener` in `security-starter`
- [x] ~~Implement GAP-006 — Idempotency key support~~ ✅ Feb 26 — Hot Rod Data Grid-backed `X-Idempotency-Key` in gateway `IdempotencyFilter`, 24h TTL
- [x] ~~Implement IMP-003 — Wire circuit breaker + retry di gateway~~ ✅ Feb 26 — MicroProfile Fault Tolerance `@CircuitBreaker`/`@Retry`/`@Timeout` (`SimulatorGatewayResource`); custom `CircuitBreakerService` di jalur dispatch utama; tidak ada `@Bulkhead`
- [x] ~~Implement IMP-005 — Konsolidasi rate limiting~~ ✅ Feb 26 — Hot Rod sliding-window `RateLimitFilter` with per-endpoint categories

### Phase 2: TokoBapak Integration ✅ COMPLETED

- [x] ~~Implement GAP-007 — Escrow mechanism~~ ✅ Feb 26 — Full escrow lifecycle in `wallet-service` (CREATED→HELD→RELEASED→SETTLED/REFUNDED), scheduled expiry
- [x] ~~Implement GAP-009 — Refund & dispute flow~~ ✅ Feb 28 — New `dispute-service` with refund + dispute lifecycle
- [x] ~~Implement GAP-001 — Outbound webhook delivery~~ ✅ Feb 26 — HMAC-SHA256 signed webhooks in `partner-service`, exponential backoff retry
- [x] ~~Implement GAP-003 — Basic settlement & reconciliation~~ ✅ Feb 28
- [x] ~~Implement IMP-001 — True double-entry ledger~~ ✅ Feb 26 — `JournalEntry`/`LedgerEntry` domain, trial balance endpoint

### Phase 3: Nobar Integration ✅ COMPLETED

- [x] ~~Implement GAP-008 — Subscription/recurring billing service~~ ✅ Feb 28
- [x] ~~Implement GAP-004 — Rate card per partner~~ ✅ Feb 28
- [x] ~~Implement GAP-005 — Stable API key management~~ ✅ Feb 26 — SHA-256 hash storage, rotation with grace period, max 5 keys/partner

### Phase 4: Dolan Integration ✅ COMPLETED

- [x] ~~Implement GAP-011 — Split payment~~ ✅ Feb 26 — Multi-merchant split in `wallet-service`
- [x] ~~Implement GAP-010 — Multi-currency settlement (FX-aware)~~ ✅ Feb 28
- [x] ~~Extend GAP-007 — Escrow untuk host payout~~ ✅ Feb 26 — Escrow supports buyer/seller/partner model
- [x] ~~Extend GAP-009 — Partial refund~~ ✅ Feb 28 — `CreatePartialRefundRequest` in `dispute-service`
- [x] ~~Implement GAP-012 — Installment/PayLater integration~~ ✅ Feb 28 — Tenor options (3x/6x/12x) in `lending-service`

### Phase 5: Sinau + Maca Integration ✅ COMPLETED

- [x] ~~Implement GAP-013 — Revenue share / royalty engine~~ ✅ Feb 28
- [x] ~~Extend GAP-008 — Subscription webhooks~~ ✅ Feb 28 — CloudEvent envelopes via Kafka
- [x] ~~Extend GAP-003 — Settlement per instructor/author~~ ✅ Feb 28 — Monthly royalty statements in `wallet-service`
- [x] ~~Extend GAP-012 — Installment untuk bootcamp Sinau~~ ✅ Feb 28 — Installment checkout flow in `lending-service`

### Phase 6: Developer Hub & Platform Maturity ✅ COMPLETED

- [x] ~~Implement IMP-021 — Deploy Red Hat Developer Hub~~ ✅ Mar 02 — RHDH manifests in `infrastructure/platform/devportal/backstage/`
- [x] ~~Implement IMP-022 — `catalog-info.yaml` untuk 23 services~~ ✅ Mar 22 **Errata/koreksi 2026-12-13**: klaim hitungan Mar 22 adalah snapshot tanggal tersebut; `loan-origination-process` (microservice ke-24) tidak memiliki catalog-info sampai koreksi ini — kini 24 file terdaftar eksplisit di `infrastructure/platform/devportal/backstage/app-config.yaml` (termasuk `integration-service` yang filenya ada tetapi belum terdaftar), dipin kontrak `tests/infrastructure/test_gateway_arch_doc_contract.py` (`test_phase6_artifacts_exist`: jumlah file = jumlah lokasi terdaftar = 24).
- [x] ~~Implement IMP-023 — OpenAPI coverage 80%+~~ ✅ Mar 01 — Annotations on gateway, account, partner, transaction, wallet
- [x] ~~Implement IMP-024 — Backstage software template~~ ✅ Mar 01 — `.agents/resources/templates/payu-microservice-template/`
- [x] ~~Implement IMP-025 — TechDocs integration~~ ✅ Mar 01 — `mkdocs.yml` with Material theme

### Phase 7: Scale & API Management ✅ COMPLETED

- [x] ~~Evaluate IMP-019 — Adopt 3scale/Kong~~ ✅ Mar 02 — ADR-0014, 3scale + Kong infrastructure manifests
- [x] ~~Implement IMP-016 — Persistent API analytics~~ ✅ Feb 28 — Hot Rod Data Grid-backed `HotRodApiAnalyticsRepository` dengan 90d detailed retention **Errata 2026-12-17**: komentar javadoc `PersistentAnalyticsService`/`HotRodApiAnalyticsRepository` yang menyebut TimescaleDB/Redis adalah desain future-only — implementasi aktif hanya Hot Rod (tidak ada implementasi `ApiAnalyticsRepository` berbasis Redis)
- [x] ~~Implement IMP-017 — Rate plan per partner~~ ✅ Feb 28 — Per-endpoint overrides in gateway
- [x] ~~Implement IMP-002 — Chart of Accounts~~ ✅ Feb 26 — 18 PSAK-based categories, 22 seed accounts **Errata 2026-12-13**: recount tuple-level atas INSERT `chart_of_accounts` di V8+V106+V115 = 29 baris percobaan, 28 kode unik (kode `1500` tabrakan: V106 `LOAN_RECEIVABLE` vs V115 `CLEARING_SUSPENSE` dengan `ON CONFLICT DO NOTHING` sehingga baris V115 tidak pernah mendarat); kategori unik non-NULL = 24 percobaan / 23 efektif (first-wins per urutan migrasi). Angka klaim tanggal-selesai tepat untuk V8 saja (22 akun); asal-usul angka "18 kategori" tidak tereproduksi dari recount non-NULL V8 (17) dan dibiarkan sebagai klaim historis. Hitungan kini dipin `test_imp002_coa_seed_counts` di kontrak yang sama.
- [x] ~~Implement IMP-012 — GL engine ringan~~ ✅ Feb 26 — Balance sheet, income statement, daily settlement endpoints

---

## ⚠️ Deferred Chaos Gaps — Single Shared Cluster (2026-12-18)

- **Cluster-level Kraken deferred**: etcd quorum loss, node crash/reboot/drain, control-plane/API-server disruption, zone/time/PVC/storage/network cluster scenarios cannot run safely on the single shared sandbox147 cluster (5 worker + 3 master nodes, no isolated chaos node pool; `payu` production shares the cluster). They are static/YAML-validated only and deferred until a dedicated non-prod cluster or tainted node pool exists. Live Krkn in `payu-preprod` is limited to app-level `pod_disruption_scenarios` pinned to `^payu-preprod$` / `account-service` (`kill: 1`), with Cerberus read-only health gating.
- **Zero chaos in production enforced**: `infrastructure/platform/chaos/overlays/payu` and `payu-cid` removed; `payu-chaos`/`payu-cid-chaos` engines removed from `litmus-chaos-engines.yaml`; `payu` SCC users removed; `scripts/chaos-verify.sh` asserts zero prod chaos resources/SCC/cluster-admin grants.
- **RBAC confinement**: Litmus/Krkn resource permissions are namespace Role/RoleBinding; `ClusterRole chaos-scc` grants SCC `use` only; `kraken-chaos` has read-only cluster pod/namespace watch plus namespace-scoped write Role; Cerberus keeps read-only `cluster-reader`.
- **Pipeline chaos params reconciled (2026-12-18)**: master and 30 per-service Tekton pipelines plus both `litmus-gate-task`/`kraken-gate-task` copies now point `KUSTOMIZE_DIR` at `infrastructure/platform/chaos/overlays/payu-sit` with `CHAOSENGINE_NAME: payu-sit-chaos` and `infrastructure/platform/chaos/overlays/payu-preprod` with `JOB_NAME: kraken-run`, matching the declared ChaosEngine/Job; `scripts/chaos-verify.sh` dry-runs the same overlays. Pinned by `tests/infrastructure/test_chaos_safety_contract.py`; no live chaos was run (no Litmus/Krkn operators or CRDs; single shared cluster). sit/uat/preprod are live (33/33 deployment Ready each, 2026-12-18), while `payu` (prod) remains 0 deployments and ArgoCD Applications are absent in sandbox147, so promotion is blocked at `payu` (`DEPLOY-ENV-001`).

### Live audit 2026-12-26 (sandbox2214)

Live bootstrap non-prod `oc` 2026-12-26 pada cluster aktif `sandbox2214` (OCP 4.22.27, domain `apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com`): 9 node Ready (3 control-plane + 6 worker; MachineAutoscaler min 2/2/1 max 4; GPU machineset scaled 0, no dedicated chaos node pool; single shared cluster); namespace `payu-cicd`/`payu-dev`/`payu-sit`/`payu-uat`/`payu-preprod`/`payu` + `payu-sso` ada; operator inti (CNPG, AMQ Streams, AMQ Broker, RHBK, ESO, cert-manager, GitOps, 3scale, compliance, RHTAS, Service Mesh 3.4, Kiali, RHACS) CSV Succeeded; `payu-dev` 32/32, `payu-sit`/`payu-uat` 33/33, `payu-preprod` 35/35 deployment Ready; CNPG `payu-database` 3/3 healthy; Keycloak Ready + realm `payu` `Done=True`; Service Mesh 3.4 (Istio/CNI v1.30.5) Healthy + sidecar `istio-proxy`; `payu` (prod) 0 workload; 0 PayU ArgoCD Application/ApplicationSet (direct overlay apply). Semua eksekusi chaos (Litmus dan Krkn, termasuk app-level pod scenario di `payu-preprod`) deferred: static validation saja (`tests/infrastructure/test_chaos_safety_contract.py` 13/13 pass; `oc kustomize` render 5 overlay workload dan 3 overlay chaos pass). Tabel live-drift sandbox147 di bawah adalah snapshot historis 2026-12-18; promosi prod tetap gate `DEPLOY-ENV-001` / `PROD-READINESS`.

## ⚠️ Live Drift vs Architecture Target (sandbox147, 2026-12-18)

Bagian ini mencatat gap terverifikasi antara target arsitektur di dokumen ini dan kondisi live cluster `sandbox147` per 2026-12-18. **Pilar arsitektur di dokumen ini (GAP/SIMP/target diagram/roadmap) tetap target normatif**; gap live tidak menurunkan target, dan pelacakannya ada di [`TODOS.md`](./TODOS.md) (gate `DEPLOY-ENV-001`, `DEPLOY-010`, dll.).

| Area | Target di dokumen | Live sandbox147 (2026-12-18) | Gap / tracker |
| :--- | :--- | :--- | :--- |
| Cluster & workload | Environment dev/sit/uat/preprod/prod | OCP 4.22.25; `payu-dev` 32/32 deployment Ready; `payu-sit`/`payu-uat`/`payu-preprod` 33/33 Ready; `payu` (prod) 0/0 | Prod terblokir `DEPLOY-ENV-001` |
| GitOps | ArgoCD Applications/ApplicationSets | `openshift-gitops` ada, tetapi Applications/ApplicationSets kosong | Belum ada sinkronisasi GitOps live |
| Secrets | Vault/VSO | Namespace `vault` NotFound (Vault/VSO absen); secret live lewat ESO, 3 pod Running di `external-secrets` | Vault/VSO belum ter-deploy |
| Service mesh | PayU mesh + mTLS (`infrastructure/platform/mesh`) | SM2 CSV `servicemeshoperator.v2.6.7` + `kiali-operator.v2.33.3` Succeeded; SMCP OpenDataHub `data-science-smcp` (`istio-system`, 5/5 ComponentsReady, Maistra 2.6.7) + SMMR `default` member tunggal `redhat-ods-applications-auth-provider` + `PeerAuthentication default` STRICT di `istio-system`; tidak ada CRD Sail `Istio`/`IstioCNI`; PayU bukan member mesh — 0 sidecar PayU, 0 PeerAuthentication/AuthorizationPolicy di `payu-*` | Manifest mesh PayU (SM3/Sail) belum diterapkan live |
| API Management | 3scale APIcast/APIManager | `APIManager` tidak ada di `payu-api-management` | Ter-gate `DEPLOY-010` (backing-store/Vault secrets) |
| Logging | Logging/Loki stack | `openshift-logging`/`ClusterLogging` tidak tersedia | Logging belum ter-deploy |
| Progressive delivery | Argo Rollouts | CRD `rollouts.argoproj.io` ada, tanpa controller dan tanpa manifest `kind: Rollout` di repo | Rollout belum diaktifkan |
| Chaos | Litmus/Krkn live di non-prod | Tidak ada CRD/operator Litmus/Krkn; 0 eksekusi chaos live | Deferred chaos gaps di atas |

Catatan verifikasi: fakta live di atas adalah pembacaan read-only `oc` tanggal 2026-12-18 (tanpa mutasi cluster); premise statis (gate di TODOS, manifest 3scale/APIManager, manifest mesh/chaos, ketiadaan manifest Rollout) dipin di `tests/infrastructure/test_services_doc_contract.py`.

> **Update live sandbox2214 (2026-12-27)**: Argo Rollouts diaktifkan lewat OpenShift GitOps `RolloutManager` `payu-rollouts` di `openshift-gitops` (`namespaceScoped: false`, HA 2/2 controller Ready, image Red Hat `argo-rollouts-rhel9` by digest); overlay `infrastructure/workloads/overlays/payu-prod` merender 29 `Rollout` blue-green (aktif via patch `rollout-patches/`, AnalysisTemplate `payu-rollout-health`, HPAs menargetkan scale subresource Rollout) dan `NetworkPolicy allow-rollout-analysis-ingress`; mesh prod mendapat port 8080 `PERMISSIVE` + AuthorizationPolicy health-probe. `payu` tetap 0 workload dan gate `PROD-READINESS` tetap menunggu approval CAB/CISO + keputusan bootstrap prod. Tabel sandbox147 di atas dipertahankan sebagai audit tanggal.

## 🚀 3scale API Management — Deployment Workflow
> ⚠️ **Status 2026-12-18: cluster sandbox147 (OCP 4.22.25, upgrade 4.18.59 → 4.22.25 selesai; worker MCP `Updated=True 5/5`, 8 node Ready) bootstrap parsial — `payu-dev` 32/32 deployment Ready (Playwright chromium full gate 464/464 passed/13.5m di 4.22.25), namespace `payu-api-management` ada, tetapi APIManager 3scale tetap undeployed/gated `DEPLOY-010`.** Bagian 3scale di bawah adalah snapshot cluster lama (tervalidasi 2026-06-13 pada cluster 4.22), BUKAN runbook live. 3scale ter-gate `DEPLOY-010` (menunggu external backing-store/Vault secrets — lihat TODOS.md). Manifest tetap di repo (`infrastructure/platform/api-management/3scale/*`) tetapi undeployed. Kredensial/user_key historis di section ini telah diredaksi (nilai lama sudah tidak live; redaksi tidak mempurge git history).

The 3scale stack lives in the `payu-api-management` namespace and fronts the `gateway-service` in `payu-dev`. To enforce strict API security, rate limiting, and access control, the public OpenShift `Route` for `gateway-service` has been removed. 

From outside the cluster, all API traffic MUST hit APIcast (Nginx + Lua) via its public OpenShift Routes. APIcast validates client keys/tokens and proxies verified requests internally to `http://gateway-service.payu-dev.svc.cluster.local:8080` (or via private Service Mesh boundaries) over plain HTTP inside the cluster. No direct public ingress to the Quarkus `gateway-service` is allowed.

### Components

| Component | Type | Role |
|:---|:---|:---|
| `system-app` (3 containers) | Deployment | `system-master` (port 3002), `system-provider` (port 3000), `system-developer` — all share one pod, services `system-master` / `system-provider` / `system-developer` point to the right container port via named port `master` |
| `apicast-production` / `apicast-staging` | Deployment | APIcast v2.16, `APICAST_CONFIGURATION_LOADER=boot`, fetches JSON config from `system-master:3000/master/api/proxy/configs/{env}.json` at startup |
| `backend-listener` / `backend-worker` / `backend-cron` | Deployment | Apisonator — handles rate-limit counters, auth lookups, async jobs |
| `system-sidekiq` | Deployment | ActiveJob worker (Sphinx reindex, etc) — 3scale is a Rails app |
| `system-memcache` / `system-searchd` | Deployment | Memcached (counters) + Sphinx (search) |
| `zync` / `zync-que` | Deployment | Notifies 3scale of OpenShift route changes |

### The ProxyConfig Boot-Loader Trap

APIcast runs with `APICAST_CONFIGURATION_LOADER=boot`, which means **the JSON config is fetched exactly once at container start** and cached in Nginx worker Lua state. A `ProxyConfigPromote` that writes a new `proxy_config` row into the system-master DB does **nothing** until you restart the APIcast pod. This is by design (low-latency routing decisions) but easy to miss.

### Promoting a Product to Production (the only reliable path)

**Do NOT** use `POST /admin/api/services/{id}/proxy/deploy.json` — it returns 200 but does not write a `proxy_config` row when the service is in `state: incomplete` (typical for products created via the admin portal). Always go through the operator-managed `ProxyConfigPromote` CRD.

```bash
# 1. Ensure Product CR exists in source: infrastructure/platform/api-management/3scale/payu-capabilities.yaml
oc apply -f infrastructure/platform/api-management/3scale/payu-capabilities.yaml

# 2. Promote (one-shot, deleteCR: true cleans up after success)
cat <<'EOF' | oc apply -f -
apiVersion: capabilities.3scale.net/v1beta1
kind: ProxyConfigPromote
metadata:
  name: payu-product-production
  namespace: payu-api-management
spec:
  productCRName: payu-product
  production: true
  deleteCR: true
EOF

# 3. Verify the proxy_config row exists in master API
oc exec -n payu-api-management apicast-production-... -c apicast-production -- \
  curl -sS -u "<redacted-old-cluster>" \
  "http://system-master:3000/master/api/proxy/configs/production.json" | jq

# 4. Restart APIcast so the boot-loader picks up the new config
oc delete pod -n payu-api-management -l threescale_component=apicast,threescale_component_element=production

# 5. E2E sanity
curl -skS "https://payu-product-payu-apicast-production.apps.payu.ocp.fajjjar.my.id/api/v1/products?user_key=${USER_KEY}"
```

### E2E Test Matrix (validated 2026-06-13)

| Route | user_key | Result |
|:---|:---|:---|
| `api-payu-apicast-production` | `<redacted-old-cluster>` | 200 (public endpoints) / 401 (JWT-protected) |
| `payu-product-payu-apicast-production` | `<redacted-old-cluster>` | 200 / 401 |
| `api-payu-apicast-staging` | same | 200 |
| `payu-product-payu-apicast-staging` | same | 200 |

Invalid `user_key` returns 403 (`Authentication parameters missing` or `Authentication failed`). Valid `user_key` + missing JWT on protected paths returns 401 with `{"error":"MISSING_TOKEN","message":"Valid JWT token required"}` from the gateway, proving the auth chain works end-to-end.
