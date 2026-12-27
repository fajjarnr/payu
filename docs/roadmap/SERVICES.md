# PayU Backend Services Status

> **Last Updated**: 27 December 2026 (live bootstrap non-prod + prod sandbox2214; audit `oc` read-only)
> **Total Services**: 29 (24 microservices + 5 simulators) + 1 frontend (web-app)
> **OpenShift Status**: 🟡 Cluster OCP **4.22.27** (sandbox2214; domain `apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com`; 9 node Ready baseline (live autoscaled to 15 node Ready = 3 control-plane + 12 worker; MachineAutoscaler min 3/2/1 max 4); GPU machineset scaled 0): **bootstrapped non-prod + prod**: `payu-dev` 32/32, `payu-sit` 33/33, `payu-uat` 33/33, `payu-preprod` 35/35 deployment Ready; `payu` (prod) 30/30 Rollout Healthy (Keycloak 3/3, CNPG 3/3); CNPG `payu-database` 3/3 healthy di 5 env; Kafka/AMQ Broker/Keycloak Ready + realm `payu` `Done=True`; Service Mesh 3.4 (Istio/CNI v1.30.5) Healthy + sidecar `istio-proxy` aktif; Kyverno HA 4 controller 2/2 + signed-image admission Enforce; RHACS Central/SecuredCluster Available + admission Enabled/Fail; 3scale APIManager Available=True (5 routes edge/Redirect); OAuth HTPasswd provider restored (`htpasswd_provider`, timeout `10m0s`); FIO/CSO/SPO + FileIntegrity active; VSO installed (Vault HA external KMS residual); 0 PayU ArgoCD Application/ApplicationSet (direct overlay apply); CAB/CISO lab waiver 2026-12-27.
>
> **Sumber kebenaran status kerja**: [`TODOS.md`](./TODOS.md) + [`PROGRESS.md`](./PROGRESS.md) — file ini ringkasan arsitektur; tabel test di bawah snapshot historis 2026-08-11.

---

> **Snapshot historis sandbox147 (2026-12-18)**: OCP 4.22.25, 8 node Ready, `payu-dev` 32/32 deployment Ready (web-app live `1.18.164`), Playwright full gate 464/464 hijau, `payu-sit`/`payu-uat`/`payu-preprod` 33/33 deployment Ready, CNPG 3/3 healthy; snapshot sandbox404 (2026-12-13: payu-dev 32 deployment, sit/uat/preprod namespace-only) juga historis. Bukan status cluster aktif sandbox2214.

## Quick Test Status (Snapshot Historis 2026-08-11 — bukan status kini)

| Status                  | Count     | Notes                         |
| ----------------------- | --------- | ----------------------------- |
| 🟢 **api-commons**       | 178/178   | incl. RateLimitAspect (fail-closed, per-account key) |
| 🟢 **security-starter**  | 56/56     | incl. BlindIndexService (HMAC rotation) |
| 🟢 **account-service**   | 128/128*  | *2 errors pre-existing di VaultConfigurationTest (context JPA broken, INTEGRATION-CTX) |
| 🟢 **auth-service**      | 82/82     | login contract 401/423/429/503, revoke, replay rejection |
| 🟢 **transaction-service**| 142/142   | Money scale 4 (PROD-047) |
| 🟢 **backoffice-service**| 131/131   | BlindIndexService via security-starter |
| 🔴 **Integration tests** | account context broken pre-existing (INTEGRATION-CTX); lihat TODOS |

## Major Updates (March 2026)

- ✅ **Phase 7-12 Complete**: 648 historical bugs fixed across all layers.
- ✅ **Gateway Gaps Closed**: Webhooks, Multi-tenancy, Idempotency, and Escrow implemented.
- ✅ **E2E Coverage**: Added 113 new Playwright tests for 10 critical flows.

---

## 🚨 Platform Readiness Matrix (Audit Status)

> Dirangkum dari audit status semua skills. Lihat masing-masing `SKILL.md` untuk detail.

| Domain | Status | P0 Blockers |
|:-------|:-------|:------------|
| **Core Banking (Hexagonal)** | ✅ Active | Shared starters (outbox, security, cache, resilience) dipakai services inti |
| **Event Architecture** | ✅ Live | Outbox + CloudEvents + DLQ live (PARTNER-PROD-004); topik `.v1` versioned |
| **Security (Zero-Trust)** | ⚠️ Partial | mTLS stack target/code-ready (mesh repo SM3/Sail), live sandbox147 belum mesh PayU (0 sidecar PayU, 0 PeerAuthentication/AuthorizationPolicy; lihat `GATEWAY_ARCH.md` live drift); RLS live dev (semua tabel tenant FORCE, Fase 4.1); Coraza BLOCKED trust signer (regex-proxy interim); Wazuh Running (rotasi secret default pending) |
| **Testing** | ⚠️ Partial | Suite unit per-service hijau menurut laporan Fase 2–5 di PROGRESS; Testcontainers butuh Docker di host; pitest nightly report-only, a11y gate aktif di task node |
| **Container Hardening** | ✅ UBI9 non-root | Semua workload UBI9, UID 1001, drop ALL caps |
| **Data Governance (UU PDP)** | ⚠️ Partial | Enkripsi at-rest + blind index live; `TenantKeyProvider` seam per-tenant (Fase 4.4); audit archive WORM seam kode-siap (sink belum aktif); klasifikasi menyeluruh belum |
| **API Contracts** | ✅ Active | Pact: 36 interaksi pact ter-commit di 5 simulator (ADR-0056), task pact-verify Tekton ada (gate opt-in, default off); OpenAPI agregasi portal + SDK generate (Fase 5) |
| **Performance Testing** | ⚠️ Partial | Task k6/zap ada di pipeline per-service; modul Gatling `tests/performance` (pom + 5 simulasi konkret + `BaseSimulation`) ada dan terkompilasi historis (bukti L-800, 2026-12-13); profil beban produksi belum tervalidasi |
> **Catatan status runtime (2026-12-17)**: klaim live/postur runtime pada matriks di atas (event architecture, security/mTLS/Wazuh, container hardening, data governance) adalah snapshot cluster sandbox404 (2026-12-13) dan/atau kapabilitas kode; cluster sandbox147 (OCP 4.22.25, worker 5/5) bootstrap parsial — namespace/operator/data-messaging ada, `payu-dev` 32/32 deployment Ready, Playwright full gate 464/464 hijau di 4.22.25; `payu-sit`/`payu-uat`/`payu-preprod` live 33/33 deployment Ready (CNPG 3/3 healthy, SSO per env); belum ada workload PayU di `payu` (prod).
> **Catatan**: tabel coverage per-service di bawah adalah snapshot audit 2026-08-11 dan tidak diperbarui per service pada sinkronisasi ini — status terkini ada di `PROGRESS.md` (laporan suite Fase 2–5). Jangan pakai tabel ini sebagai sumber status kini.

**Audit 2026-12-27 (sandbox2214, OCP 4.22.27)**: live bootstrap non-prod + prod selesai — 6 namespace PayU + `payu-sso` + operator CSV Succeeded; `payu-dev` 32/32, `payu-sit`/`payu-uat` 33/33, `payu-preprod` 35/35 deployment Ready; `payu` (prod) 30/30 Rollout Healthy, Keycloak 3/3, CNPG 3/3 RPO=0/PITR, cache mTLS, Kafka/Artemis Ready, mesh STRICT+Authz; CNPG 3/3, Keycloak Ready, realm `payu` imported; 0 PayU ArgoCD Application/ApplicationSet (direct overlay apply); 3 CRD Litmus chaos (nonprod only; 0 chaos resources in prod); Litmus pod-delete preprod Completed/Pass. Snapshot awal read-only (0 namespace, OCP 4.18.59) sudah superseded; klaim live sandbox147/sandbox404 historis.

**Services Requiring Immediate Test Coverage:**

| Service | Unit Tests | Integration Tests | Priority |
|:--------|:-----------|:-----------------|:---------|
| `outbox-starter` | ✅ Ada | ✅ Ada | — |
| `saga-starter` | ✅ Ada | ✅ Ada | — |
| `lending-service` | ✅ Ada | ✅ Ada | — |
| `fx-service` | ✅ Ada | ✅ Ada | — |
| `cms-service` | ✅ Full (3 new) | ✅ Ada | P1 ✅ (READY-001 closed) |
| `statement-service` | 🔴 Minimal | ✅ Ada | P1 |

> **Errata (2026-12-11, loop 48; diperbarui 2026-12-13, loop 194)**: baris `outbox-starter`/`saga-starter` "ZERO" salah bahkan pada tanggal snapshot — keduanya punya test tree sejak 2026-02-09 (10 dan 18 file test saat loop 194); jangan tindaklanjuti baris itu. Baris `ab-testing-service` juga salah — modul tersebut tidak ada di repo (dihapus dari tabel, loop 194). **Loop 194 memverifikasi seluruh klaim falsifiable tabel ini** (eksistensi modul, sel ZERO, "Unit only") terhadap filesystem dan mengoreksi semua yang salah — termasuk baris `lending-service`/`fx-service`/`cms-service`/`statement-service` yang integration-ZERO-nya keliru. Sel subjektif ("Minimal"/"Full") tidak diubah dan tidak terverifikasi; klaim falsifiable kini dipin kontrak `tests/infrastructure/test_services_doc_contract.py`.

---

## Services Overview

### ✅ Feature-Complete Services (Implementation)

| Service                     | Language    | Framework         | Status     | Notes                                                       |
| --------------------------- | ----------- | ----------------- | ---------- | ----------------------------------------------------------- |
| **account-service**         | Java 25     | Spring Boot 4.1.0 | ✅ Complete | Hexagonal architecture, eKYC integration, tests (Sec Patch 1.7.6) |
| **auth-service**            | Java 25     | Spring Boot 4.1.0 | ✅ Complete | Keycloak integration, JWT auth, lockout mechanism, tests    |
| **wallet-service**          | Java 25     | Spring Boot 4.1.0 | ✅ Complete | Hexagonal architecture, ledger, virtual cards, Kafka events |
| **transaction-service**     | Java 25     | Spring Boot 4.1.0 | ✅ Complete | Hexagonal architecture, BI-FAST integration, Kafka events   |
| **billing-service**         | Java 25     | Spring Boot 4.1.0 | ✅ Complete | Bill payments, wallet integration, Kafka events, tests      |
| **notification-service**    | Java 25     | Quarkus 3.33.3    | ✅ Complete | Notification channels (SMS/Push fail-closed NONE), Kafka consumer, tests |
| **gateway-service**         | Java 25     | Quarkus 3.33.3    | ✅ Complete | API routing, rate limiting, circuit breaker, tracing        |
| **kyc-service**             | Python 3.12 | FastAPI 0.115.0   | ✅ Complete | OCR, liveness, face matching, tests                         |
| **analytics-service**       | Python 3.12 | FastAPI 0.115.0   | ✅ Complete | TimescaleDB, rule-based recommendations, tests                      |
| **bi-fast-simulator**       | Java 25     | Quarkus 3.36.3    | ✅ Complete | BI-FAST API, latency/failure simulation                     |
| **dukcapil-simulator**      | Java 25     | Quarkus 3.36.3    | ✅ Complete | NIK verification, face matching simulation                  |
| **qris-simulator**          | Java 25     | Quarkus 3.36.3    | ✅ Complete | QR generation, payment simulation                           |
| **compliance-service**      | Java 25     | Spring Boot 4.1.0 | ✅ Complete | Regulatory audits, PCI-DSS                                  |
| **support-service**         | Java 25     | Spring Boot 4.1.0 | ✅ Complete | Support training mgmt                                       |
| **investment-service**      | Java 25     | Spring Boot 4.1.0 | ✅ Complete | Deposits, Funds, Gold                                       |
| **lending-service**         | Java 25     | Spring Boot 4.1.0 | ✅ Complete | Loans, PayLater                                             |
| **loan-origination-process** | Java 25     | Spring Boot 4.1.0 | ✅ Complete | Loan origination multi-step approval — manual state machine (BPMN deferred), tests |
| **promotion-service**       | Java 25     | Spring Boot 4.1.0 | ✅ Complete | Rewards, Cashback                                           |
| **backoffice-service**      | Java 25     | Spring Boot 4.1.0 | ✅ Complete | Admin, Fraud Ops                                            |
| **partner-service**         | Java 25     | Spring Boot 4.1.0 | ✅ Complete | SNAP BI payment/refund (v1.0 transfer-va + legacy aliases)  |
| **dispute-service**         | Java 25     | Spring Boot 4.1.0 | ✅ Complete | Refund & Dispute Management                                 |
| **integration-service**     | Java 25     | Spring Boot 4.1.0 | ✅ Complete | External Swift MT / SOAP / OJK Adapter                      |
| **biller-simulator**        | Java 25     | Quarkus 3.36.3    | ✅ Complete | PLN, PDAM, Telco simulation                                 |
| **va-simulator**            | Java 25     | Quarkus 3.36.3    | ✅ Complete | Virtual Account simulation                                  |
| **cms-service**             | Java 25     | Spring Boot 4.1.0 | ✅ Complete | Content Management, Banners                                 |
| **fx-service**              | Java 25     | Spring Boot 4.1.0 | ✅ Complete | Foreign Exchange Rates                                      |
| **product-catalog-service** | Java 25     | Spring Boot 4.1.0 | ✅ Complete | Banking products catalog (generic parameters, no fee calculation) |
| **api-portal-service**      | Java 25     | Quarkus 3.33.3    | ✅ Complete | Centralized OpenAPI Docs & Sandbox                          |
| **statement-service**       | Java 25     | Spring Boot 4.1.0 | ✅ Complete | E-Statement PDF Generation                                  |

---

## Service Details

> Port di bawah = container/service port 8080 di semua env (base deployments). Mapping host lokal (mis. `8001:8080`) bervariasi — lihat `infrastructure/local/podman/podman-compose.yml`.

### Core Banking Services (Spring Boot)

#### 1. account-service (Port 8080)

- ✅ User Management (User, Account, Profile)
- ✅ PII encrypted at rest (AES-GCM) + blind index HMAC lookup (ACCOUNT-001)
- ✅ Registration response & outbox payload PII-minimized (ACCOUNT-004)
- ✅ eKYC Integration with Dukcapil Simulator
- ✅ Tenant dari JWT claim; Hibernate tenant filter di-enforce (ACCOUNT-003)
- ✅ Kafka events via outbox (user-created, user-updated)
- ✅ Hexagonal Architecture
- ✅ Unit tests (OnboardingControllerTest, BeneficiaryControllerAuthorizationTest, BudgetOwnershipTest, TenantFilterTest, RequestDtoMaskingTest, ArchitectureTest)

#### 2. auth-service (Port 8080)

- ✅ Keycloak Admin Client Integration
- ✅ Login via OIDC callback + lockout didelegasikan ke Keycloak bruteForceProtected (konfigurasi realm; permukaan lockout lokal dihapus, LOGIN-003) + pencatatan known-IP pada login sukses
- ✅ Rate limiting per endpoint (callback 30/min, refresh/device-poll 20/min, register/device-init/delete-user 10/min), fail-closed (LOGIN-004)
- ✅ Deterministic error contract per endpoint: /callback 200/400 invalid code/429/503 IdP down/500 fallback (LOGIN-005); /validate 401; step-up verify 423 when locked
- ✅ Logout revoke via Keycloak end_session + refresh replay ditolak (LOGIN-002)
- ✅ OAuth2 Resource Server
- ✅ OIDC authorization-code + PKCE callback — credentials never reach auth-service (LOGIN-003); password grant not used by the login flow
- ✅ Unit tests

#### 3. wallet-service (Port 8080)

- ✅ Domain Layer: Wallet, WalletTransaction, Card
- ✅ Ports: WalletUseCase, CardUseCase (input), Persistence (output)
- ✅ Balance Management: get, reserve, commit, release, credit
- ✅ Virtual Debit Card: Create, list, freeze/unfreeze
- ✅ Flyway Migrations (wallet tables, cards, ledger, pockets, escrow, settlement, split payment, outbox, saga, RLS — daftar bertumbuh seiring migrasi baru)
- ✅ Kafka Events via outbox (CloudEvents): `id.payu.wallet.created`, `id.payu.wallet.balance-changed`, `id.payu.wallet.balance-reserved`, `id.payu.wallet.reservation-committed`, `id.payu.wallet.reservation-released`, `id.payu.escrow.held`, `id.payu.escrow.released`, `id.payu.escrow.settled`, `id.payu.escrow.refunded`, `id.payu.escrow.expired` pada topic `payu.wallet.created.v1`, `payu.wallet.balance-changed.v1`, `payu.wallet.balance-reserved.v1`, `payu.wallet.reservation-committed.v1`, `payu.wallet.reservation-released.v1`, `payu.wallet.escrow-held.v1`, `payu.wallet.escrow-released.v1`, `payu.wallet.escrow-settled.v1`, `payu.wallet.escrow-refunded.v1`, `payu.wallet.escrow-expired.v1`
- ✅ Unit tests (WalletControllerTest, WalletServiceTransferTest, ArchitectureTest)

#### 4. transaction-service (Port 8080)

- ✅ Hexagonal Architecture
- ✅ Money scale 4 HALF_EVEN — DECIMAL(19,4) parity (PROD-047)
- ✅ Integration with wallet-service for balance operations
- ✅ Resilience4j Circuit Breaker
- ✅ Kafka Events: CloudEvents `id.payu.transaction.initiated`, `id.payu.transaction.validated`, `id.payu.transaction.completed`, `id.payu.transaction.failed` via outbox pada topic `payu.transaction.{initiated,validated,completed,failed}.v1`
- ✅ Unit tests

#### 5. compliance-service (Port 8080)

- ✅ Regulatory Compliance & Audit
- ✅ Kafka client configured (`spring-kafka`; producer/consumer MDC interceptors in `application.yml`); no `@KafkaListener`/`KafkaTemplate` use in `src/main/java` — health reports `NOT_CONFIGURED` when no listener containers exist
- ✅ PostgreSQL database
- ✅ Spring Boot 4.1.0

### Supporting Services

#### 6. billing-service (Port 8080)

- ✅ Bill Payments incl. PLN, PDAM, Pulsa, BPJS (23 BillerType values incl. ewallet top-up, TV cable, multifinance)
- ✅ REST API: /api/v1/billers, /api/v1/payments
- ✅ Wallet Integration for balance debit
- ✅ Kafka events via Outbox: `payu.billing.subscription-event.v1` (tidak ada producer topik `payu.billing.payment-completed` di billing-service)
- ✅ Spring Data JPA
- ✅ Unit tests (PaymentServiceTest)
- ✅ Architecture Tests
- ✅ Integration Tests (Testcontainers)

#### 7. notification-service (Port 8080)

- ✅ Channel routing PUSH→EMAIL→SMS (Email via Quarkus Mailer; provider SMS/Push fail-closed `NONE` secara default — tanpa `SMS_PROVIDER`/`PUSH_PROVIDER` tidak ada delivery; IN_APP dikirim via PushSender)
- ✅ REST API: /api/v1/notifications
- ✅ Kafka consumers: wallet-events, transaction-events, payment-events, kyc-verified-events, kyc-failed-events, split-bill-events (billing-payment-events `enabled: false`; split-bill mengirim IN_APP untuk `recipientUserId` hasil resolusi producer, event tanpa recipient di-ignore — SPLITBILL-NOTIFY-WIREUP-001)
- ✅ Quarkus Mailer for emails
- ✅ Sender Abstraction: EmailSender, SmsSender, PushSender
- ✅ Unit tests (NotificationServiceTest)
- ✅ Architecture Tests
- ✅ Integration Tests (Testcontainers)

#### 8. gateway-service (Port 8080)

- ✅ API Gateway for all backend services
- ✅ Request Routing to simulators and core services
- ✅ Distributed Rate Limiting with Hot Rod (Infinispan Data Grid)
- ✅ Circuit Breaker with fault tolerance
- ✅ Correlation ID for distributed tracing
- ✅ OIDC/JWT Authentication (Red Hat SSO)
- ✅ Health, Status, Version endpoints
- ✅ Prometheus Metrics + OpenTelemetry Tracing
- ✅ Unit tests (ArchitectureTest, HealthResourceTest)

#### 9. support-service (Port 8080)

- ✅ Support team training management
- ✅ Spring Data JPA
- ✅ Spring Boot 4.1.0

#### 10. dispute-service (Port 8080)

- ✅ **Refund Management**: Full and partial refunds
- ✅ **Refund State Machine**: PENDING -> PROCESSING -> COMPLETED/FAILED; PENDING -> CANCELLED (from PENDING only)
- ✅ **Dispute Lifecycle**: OPEN -> INVESTIGATING -> RESOLVED/ESCALATED/REJECTED
- ✅ **Evidence Management**: File attachments with URL storage
- ✅ **Hexagonal Architecture**: Domain, Application, Adapter layers
- ✅ **Unit Tests**: RefundTest, DisputeTest (domain), RefundServiceTest, DisputeServiceTest
- ✅ **Integration Tests**: Testcontainers with PostgreSQL

#### 11. fx-service (Port 8080)

- ✅ Currency exchange rates & conversion
- ✅ Rate updates via scheduled tasks (every 15 minutes)
- ✅ Support for major currencies (IDR, USD, EUR, SGD, JPY, GBP, AUD, CNY)
- ✅ REST API: `/v1/rates`, `/v1/conversions`
- ✅ Spring Boot 4.1.0 + PostgreSQL

#### 12. statement-service (Port 8080)

- ✅ PDF e-Statement generation
- ✅ Integration with wallet and transaction services
- ✅ Storage integration with S3-compatible storage (RustFS via local endpoint override)
- ✅ Async generation via `@Async` (REST-triggered)
- ✅ REST API: `/api/v1/statements`

#### 13. integration-service (Port 8080)

- ✅ External Swift MT / SOAP / OJK Adapter
- ✅ Transaction mapping and validation
- ✅ External system connectivity management
- ✅ Spring Boot 4.1.0

#### 14. product-catalog-service (Port 8080)

- ✅ Banking products catalog (no fee calculation — fees hanya sebagai nilai parameter generik)
- ✅ Product lifecycle management
- ✅ Dynamic product parameters (admin-editable) — generic parameters map, no fee calculation
- ✅ Spring Boot 4.1.0

#### 15. cms-service (Port 8080)

- ✅ Content Management for Mobile/Web
- ✅ Dynamic Banners and Promos
- ✅ ALERT/POPUP content types alongside banners and promos (`BANNER`/`PROMO`/`ALERT`/`POPUP`)
- ✅ Spring Boot 4.1.0
- ✅ `cms-service:1.18.74` (base pin)

#### 16. api-portal-service (Port 8080)

- ✅ Centralized OpenAPI Docs & Sandbox
- ✅ Partner developer portal
- ✅ API documentation aggregation
- ✅ Quarkus 3.33.3

### ML/Data Services (Python)

#### 17. kyc-service (Port 8080)

- ✅ Full eKYC implementation
- ✅ **OCR Service**: PaddleOCR for Indonesian KTP scanning
- ✅ **Liveness Detection**: Computer vision-based anti-spoofing
- ✅ **Face Matching**: Cosine similarity KTP vs selfie
- ✅ **Dukcapil Integration**: Real-time NIK verification
- ✅ PostgreSQL with asyncpg + SQLAlchemy 2.0
- ✅ Kafka Producer for KYC events
- ✅ E2E Tests (complete workflow)
- ✅ Unit Tests (OCR, Liveness, Face, Dukcapil)
- ✅ UBI9 Dockerfile (multi-stage)
- ✅ Monitoring: Prometheus + OpenTelemetry + structured logs
- ⚠️ Local test setup may require additional Python native libs

#### 18. analytics-service (Port 8080)

- ✅ Time-series analytics with TimescaleDB
- ✅ Kafka Consumer for real-time event consumption
- ✅ Hypertables: transactions, wallet balances, user activities, fraud scores
- ✅ User Metrics: total transactions, amount, average, account age
- ✅ Spending Insights: trends, categories, MoM change
- ✅ Cash Flow Analysis: income vs expenses
- ✅ Rule-based recommendations (RecommendationEngine thresholds: savings, budget alerts, trends); sklearn/torch declared in `requirements.txt` but unused in `src/app`
- ✅ E2E Tests (complete user journey)
- ✅ Unit Tests (recommendation engine, analytics service)
- ✅ UBI9 Dockerfile (multi-stage)
- ✅ Monitoring: Prometheus + OpenTelemetry + structured logs
- ⚠️ Local test setup may require additional Python native libs

### External Service Simulators (Quarkus)

#### 19. bi-fast-simulator (Port 8080)

- ✅ Account Inquiry endpoint
- ✅ Fund Transfer endpoint
- ✅ Status Check endpoint
- ✅ Configurable Latency (50-500ms)
- ✅ Configurable Failure Rate (5% default)
- ✅ Test Bank Accounts (BCA, BRI, MANDIRI, BNI, etc.)
- ✅ Blocked/Timeout Scenarios
- ✅ Health Checks & Prometheus Metrics
- ✅ OpenTelemetry Tracing

#### 20. dukcapil-simulator (Port 8080)

- ✅ NIK Verification endpoint
- ✅ Face Matching endpoint
- ✅ Citizen Data Retrieval
- ✅ Configurable Latency (100-800ms)
- ✅ Configurable Failure Rate (3% default)
- ✅ Simulated Face Match Scores (threshold 75%)
- ✅ Liveness Detection Simulation
- ✅ Test Citizens (VALID, BLOCKED, INVALID, DECEASED)
- ✅ Verification Audit Logging
- ✅ Health Checks & Prometheus Metrics

#### 21. qris-simulator (Port 8080)

- ✅ QR Code Generation endpoint
- ✅ Payment Simulation endpoint
- ✅ Status Check endpoint
- ✅ Real QR Code Generation (ZXing library)
- ✅ QRIS-Compliant QR Content Format
- ✅ Configurable Latency (50-300ms)
- ✅ Configurable Failure Rate (2% default)
- ✅ QR Expiry Handling (5 minutes default)
- ✅ Test Merchants (Food & Beverage, Electronics, Health, etc.)
- ✅ Health Checks & Prometheus Metrics

#### 22. biller-simulator (Port 8080)

- ✅ Biller Inquiry endpoint (`POST /api/v1/biller/inquiry`)
- ✅ Bill Payment endpoint (`POST /api/v1/biller/pay`)
- ✅ Payment Status endpoint (`GET /api/v1/biller/status/{referenceNumber}`)
- ✅ Health endpoint (`GET /api/v1/biller/health`)
- ✅ Seeded PLN, PDAM, Telkom, BPJS, Telco, and e-wallet test billers
- ✅ Header simulation `X-Simulate` (rate-limit/5xx/timeout/blocked) + deterministic response codes
- ✅ Health Checks & Prometheus Metrics

#### 23. va-simulator (Port 8080)

- ✅ VA Registration endpoint (`POST /api/v1/va/register`)
- ✅ VA Inquiry endpoint (`POST /api/v1/va/inquiry`)
- ✅ VA Payment endpoint (`POST /api/v1/va/pay`)
- ✅ VA Detail endpoint (`GET /api/v1/va/{vaNumber}`)
- ✅ Health endpoint (`GET /api/v1/health`)
- ✅ Header simulation `X-Simulate` + deterministic response codes
- ✅ Callback signing (`PAYU_CALLBACK_SIGNATURE_SECRET`, `VA_CALLBACK_URL`)
- ✅ Health Checks & Prometheus Metrics

---

## Testing Infrastructure

### Test Commands Quick Reference

```bash
# Spring Boot Services
cd backend/<service> && mvn test                    # Run all tests
cd backend/<service> && mvn test -Dtest=*Test       # Unit tests only
cd backend/<service> && mvn test jacoco:report      # With coverage (services whose pom binds the jacoco report goal)

# Quarkus Services  
cd backend/<service> && mvn test                 # Run all tests
cd backend/<service> && mvn test -Dtest=*Test    # Unit tests only

# Python Services
cd backend/<service> && pytest -v                   # Run all tests
cd backend/<service> && pytest --cov=app            # With coverage (matches pyproject addopts)

# Full Suite (when working)
./scripts/run-all-tests.sh
./scripts/test-single-service.sh <service-name>
```

### Test Categories

| Category           | Framework                  | Scope                        |
| ------------------ | -------------------------- | ---------------------------- |
| Unit Tests         | JUnit 5 / Mockito / pytest | Isolated business logic      |
| Architecture Tests | ArchUnit                   | Layer dependency enforcement |
| Controller Tests   | @WebMvcTest / @QuarkusTest | REST API endpoints           |
| Integration Tests  | Testcontainers             | PostgreSQL, Kafka, Keycloak  |
| E2E Tests          | Full workflow              | Complete user journeys       |

### Known Issues & Fixes

| Issue                  | Affected Services                          | Fix                             |
| ---------------------- | ------------------------------------------ | ------------------------------- |
| Testcontainers Docker  | Services with Testcontainers ITs under `src/test` | Start Docker/Podman daemon (perilaku tanpa daemon berbeda per modul — periksa guard IT masing-masing) |
| EncryptionService Bean | All using security-starter                 | ✅ Sudah diterapkan: `@ConditionalOnProperty` `payu.security.encryption-enabled` (`matchIfMissing=false`) di `SecurityAutoConfiguration` |
| Resilience4j 2.x API   | All using resilience-starter               | ✅ Sudah diterapkan: Resilience4j 2.4.0 dengan builder `.custom()` terkini (`ResilienceAutoConfiguration`) |
| Python shared libs     | kyc, analytics                             | Inline or create shared package |
| Gateway env config     | gateway-service                            | Unit test mem-mock `HotRodCacheClient`; integration test memakai WireMock downstream; test profile (`application-test.yaml`) menonaktifkan OIDC/authorization |

### E2E Tests

- ✅ KYC Service E2E: Complete workflow (start → KTP → selfie → verified)
- ✅ Analytics Service E2E: Complete user journey with analytics
- ✅ `infrastructure/local/podman/podman-compose.yml`: Unified dev/test environment

### Unit Tests (terverifikasi 2026-08-11)

- ✅ api-commons: 178 (RateLimitAspect fail-closed, idempotency, money)
- ✅ security-starter: 56 (EncryptionService rotation, BlindIndexService, masking, audit)
- ✅ Account Service: 128 (service, controller, authorization, tenant, masking)
- ✅ Auth Service: 82 (login contract, revoke, refresh, rate-limit)
- ✅ Transaction Service: 142 (Money scale 4, transfer flows)
- ✅ Backoffice Service: 131 (PII encryption, blind index, backfill)
- ✅ Wallet Service, Billing, Notification, Gateway: green pada run terakhir (lihat CI)
- ⚠️ Account integration context broken pre-existing (INTEGRATION-CTX di TODOS)
- **Errata 2026-12-13**: rujukan INTEGRATION-CTX di atas tidak lagi ada sebagai baris terbuka di `TODOS.md` (recount: nol hit) — bullet di atas tetap dibiarkan sebagai snapshot bertanggal; status kerja kini mengikuti `TODOS.md`.

---

## Summary

**Status**: 29 backend (24 microservices + 5 simulators) + web-app ✅ IMPLEMENTED; live bootstrap non-prod + prod 2026-12-27 di sandbox2214 (OCP 4.22.27): `payu-dev` 32/32, `payu-sit`/`payu-uat` 33/33, `payu-preprod` 35/35 deployment Ready, `payu` (prod) 30/30 Rollout Healthy (Keycloak 3/3, CNPG 3/3, cache mTLS), CNPG 3/3 healthy, Keycloak+realm Ready, Service Mesh 3.4 Healthy; CAB/CISO lab waiver 2026-12-27; 3scale APIManager Available=True (Vault-managed secrets, CNPG 3/3, Redis Sentinel HA); compliance suite COMPLIANT; 0 PayU ArgoCD Application/ApplicationSet; 3 CRD Litmus chaos (nonprod only; 0 chaos resources in prod); Litmus pod-delete preprod Completed/Pass. Snapshot historis: sandbox404 (2026-12-13, payu-dev 32 deployment) dan sandbox147 (OCP 4.22.25, payu-dev 32/32, Playwright full gate 464/464 hijau, payu-sit/payu-uat/payu-preprod 33/33 deployment Ready 2026-12-18); keduanya bukan status cluster aktif.

- Core Banking P0 security: ACCOUNT-001..004, LOGIN-002/004/005, PROD-047 CLOSED (2026-08-11)
- SNAP-BI partner gates PARTNER-PROD-001..006 telah selesai di sandbox (snapshot sandbox404 2026-12-13; belum terverifikasi live di cluster sandbox147 — `payu-dev` 32/32 dan `payu-sit`/`payu-uat`/`payu-preprod` 33/33 deployment Ready dengan partner-service live, belum ada workload PayU di `payu` (prod))
- **Lihat [`TODOS.md`](./TODOS.md)** untuk backlog aktif & gate — jangan gunakan bagian file ini sebagai sumber status kerja.
