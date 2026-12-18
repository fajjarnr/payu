# Service Catalog

> **Complete inventory of all PayU Digital Banking Platform services**

## 📊 Services Overview

| Category | Services | Count |
|----------|----------|-------|
| **Core Banking** | account, auth, transaction, wallet, investment, lending, loan-origination-process, fx, statement, dispute, compliance | 11 |
| **Operations** | billing, notification, backoffice, support | 4 |
| **Platform** | gateway, api-portal, cms, partner, promotion, product-catalog, integration | 7 |
| **Support** | analytics, kyc (Python) | 2 |
| **Simulators** | bi-fast, biller, dukcapil, qris, va | 5 |

**Total: 29 services (24 microservices + 5 simulators)**

> **Port Standard**: All services expose port **8080** inside containers. Refer to `infrastructure/local/podman/podman-compose.yml` for host mappings.

---

## 🏦 Core Banking Services

### account-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Spring Boot 4.1 |
| **Database** | PostgreSQL (payu_account) |
| **Port** | 8080 (container) |
| **Responsibilities** | User accounts, multi-pocket, profile management |
| **Owner** | Core Banking Team |
| **Documentation** | [README.md](../../backend/account-service/README.md) |

**Key APIs:**
- `POST /api/v1/accounts/register` - Register new user account
- `GET /api/v1/accounts/lookup` - Lookup account by phone
- `POST /api/v1/accounts/verify-nik` - Verify NIK with Dukcapil

---

### auth-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Spring Boot 4.1, Keycloak |
| **Database** | PostgreSQL (payu_auth) |
| **Port** | 8080 (container) |
| **Responsibilities** | Authentication, MFA, OAuth2, session management |
| **Owner** | Core Banking Team |
| **Documentation** | [README.md](../../backend/auth-service/README.md) |

**Key APIs:**
- `POST /api/v1/auth/callback` - OIDC authorization-code + PKCE callback
- `POST /api/v1/auth/logout` - User logout
- `POST /api/v1/auth/refresh` - Refresh access token

---

### transaction-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Spring Boot 4.1 |
| **Database** | PostgreSQL + Event Store (payu_transaction) |
| **Port** | 8080 (container) |
| **Responsibilities** | Transfers, BI-FAST, QRIS, payment processing |
| **Owner** | Core Banking Team |
| **Documentation** | [README.md](../../backend/transaction-service/README.md) |

**Key APIs:**
- `POST /api/v1/transactions/transfer` - Initiate transfer
- `GET /api/v1/transactions/{transactionId}` - Get transaction status
- `POST /api/v1/transactions/qris/pay` - QRIS payment

---

### wallet-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Spring Boot 4.1 |
| **Database** | PostgreSQL (payu_wallet) |
| **Port** | 8080 (container) |
| **Responsibilities** | Balance management, double-entry ledger |
| **Owner** | Core Banking Team |
| **Documentation** | [README.md](../../backend/wallet-service/README.md) |

**Key APIs:**
- `GET /api/v1/wallets/{accountId}/balance` - Get wallet balance
- `POST /api/v1/wallets/{accountId}/reserve` - Reserve balance for transfer
- `POST /api/v1/wallets/reservations/{reservationId}/commit` - Commit reserved balance

---

### investment-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Spring Boot 4.1 |
| **Database** | PostgreSQL (payu_investment) |
| **Port** | 8080 (container) |
| **Responsibilities** | Mutual funds, Gold investment, Portfolio management |
| **Owner** | Financial Products Team |
| **Documentation** | [README.md](../../backend/investment-service/README.md) |

---

### lending-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Spring Boot 4.1 |
| **Database** | PostgreSQL (payu_lending) |
| **Port** | 8080 (container) |
| **Responsibilities** | Loans, PayLater, Credit scoring integration |
| **Owner** | Financial Products Team |
| **Documentation** | [README.md](../../backend/lending-service/README.md) |

---

### loan-origination-process

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Spring Boot 4.1 |
| **Database** | PostgreSQL (payu_loan_origination) |
| **Port** | 8080 (container) |
| **Responsibilities** | Loan application submission (POST /api/v1/loan-origination), status tracking by application id, manual approve step (POST /{id}/approve) — manual state machine, BPMN deferred |
| **Owner** | Financial Products Team |

---

### fx-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Spring Boot 4.1 |
| **Database** | PostgreSQL (payu_fx) |
| **Port** | 8080 (container) |
| **Responsibilities** | Foreign Exchange Rates & Conversion |
| **Owner** | Financial Products Team |
| **Documentation** | [README.md](../../backend/fx-service/README.md) |

---

### statement-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Spring Boot 4.1 |
| **Database** | PostgreSQL (payu_statement) |
| **Port** | 8080 (container) |
| **Responsibilities** | E-Statement PDF Generation |
| **Owner** | Core Banking Team |
| **Documentation** | [README.md](../../backend/statement-service/README.md) |

---

### dispute-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Spring Boot 4.1 |
| **Database** | PostgreSQL (payu_dispute) |
| **Port** | 8080 (container) |
| **Responsibilities** | Transaction dispute management, chargebacks |
| **Owner** | Core Banking Team |
| **Documentation** | [Service directory](../../backend/dispute-service/) |

---

### compliance-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Spring Boot 4.1 |
| **Database** | PostgreSQL (payu_compliance) |
| **Port** | 8080 (container) |
| **Responsibilities** | Regulatory compliance, AML/CFT, transaction screening |
| **Owner** | Compliance Team |
| **Documentation** | [Service directory](../../backend/compliance-service/) |

---

## 🔧 Operations Services

### billing-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Quarkus 3.x Native |
| **Database** | PostgreSQL (payu_billing) |
| **Port** | 8080 (container) |
| **Responsibilities** | Bill payments (PLN, PDAM, etc) |
| **Owner** | Operations Team |
| **Documentation** | [README.md](../../backend/billing-service/README.md) |

---

### notification-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Quarkus 3.x Native |
| **Database** | PostgreSQL (payu_notification) |
| **Messaging** | AMQ Broker (AMQP 1.0) |
| **Port** | 8080 (container) |
| **Responsibilities** | Push, SMS, Email, WhatsApp notifications |
| **Owner** | Operations Team |
| **Documentation** | [README.md](../../backend/notification-service/README.md) |

---

### backoffice-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Spring Boot 4.1 |
| **Database** | PostgreSQL (payu_backoffice) |
| **Port** | 8080 (container) |
| **Responsibilities** | Internal admin dashboard, audit, user management |
| **Owner** | Operations Team |
| **Documentation** | [README.md](../../backend/backoffice-service/README.md) |

---

### support-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Spring Boot 4.1 |
| **Database** | PostgreSQL (payu_support) |
| **Port** | 8080 (container) |
| **Responsibilities** | Customer support, ticketing, FAQ, chat support |
| **Owner** | Customer Experience Team |
| **Documentation** | [Service directory](../../backend/support-service/) |

---

## 🚪 Platform Services

### gateway-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Quarkus 3.x Native |
| **Port** | 8080 (container) |
| **Responsibilities** | API Gateway, Rate limiting, Circuit breaker |
| **Owner** | Platform Team |
| **Documentation** | [README.md](../../backend/gateway-service/README.md) |

---

### api-portal-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Quarkus 3.x Native |
| **Port** | 8080 (container) |
| **Responsibilities** | Centralized OpenAPI Docs & Sandbox |
| **Owner** | Platform Team |
| **Documentation** | [Service directory](../../backend/api-portal-service/) |

---

### cms-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Spring Boot 4.1 |
| **Database** | PostgreSQL (payu_cms) |
| **Port** | 8080 (container) |
| **Responsibilities** | Content Management, Banners, Promos |
| **Owner** | Platform Team |
| **Documentation** | [README.md](../../backend/cms-service/README.md) |

---

### partner-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Spring Boot 4.1 |
| **Database** | PostgreSQL (payu_partner) |
| **Port** | 8080 (container) |
| **Responsibilities** | Partner integration, API key management, webhooks |
| **Owner** | Business Development Team |
| **Documentation** | [README.md](../../backend/partner-service/README.md) |

---

### promotion-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Spring Boot 4.1 |
| **Database** | PostgreSQL (payu_promotion) |
| **Port** | 8080 (container) |
| **Responsibilities** | Promo campaigns, vouchers, rewards, cashback |
| **Owner** | Marketing Team |
| **Documentation** | [README.md](../../backend/promotion-service/README.md) |

---

### product-catalog-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Spring Boot 4.1 |
| **Database** | PostgreSQL (payu_catalog) |
| **Port** | 8080 (container) |
| **Responsibilities** | Banking products & fees catalog |
| **Owner** | Platform Team |
| **Documentation** | [README.md](../../backend/product-catalog-service/README.md) |

---

### integration-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Spring Boot 4.1 |
| **Port** | 8080 (container) |
| **Responsibilities** | Legacy system adapter, batch processing reconciliations |
| **Owner** | Platform Team |
| **Documentation** | [Service directory](../../backend/integration-service/) |

---

## 🎧 Support Services

### kyc-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Python 3.12, FastAPI (UBI-based) |
| **Database** | PostgreSQL (payu_kyc) with JSONB |
| **Port** | 8080 (container) |
| **Responsibilities** | eKYC, OCR, Liveness detection |
| **Owner** | Data Science Team |
| **Documentation** | [README.md](../../backend/kyc-service/README.md) |

---

### analytics-service

| Attribute | Value |
|-----------|-------|
| **Technology** | Python 3.12, FastAPI (UBI-based) |
| **Database** | PostgreSQL + TimescaleDB |
| **Port** | 8080 (container) |
| **Responsibilities** | Fraud scoring, User insights |
| **Owner** | Data Science Team |
| **Documentation** | [README.md](../../backend/analytics-service/README.md) |

---

## 🔌 Simulators (Development)

### bi-fast-simulator

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Quarkus 3.x |
| **Port** | 8080 (container) |
| **Responsibilities** | BI-FAST transfer simulation |
| **Documentation** | [README.md](../../backend/simulators/bi-fast-simulator/README.md) |

---

### dukcapil-simulator

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Quarkus 3.x |
| **Port** | 8080 (container) |
| **Responsibilities** | Dukcapil identity verification simulation |
| **Documentation** | [README.md](../../backend/simulators/dukcapil-simulator/README.md) |

---

### qris-simulator

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Quarkus 3.x |
| **Port** | 8080 (container) |
| **Responsibilities** | QRIS payment simulation |
| **Documentation** | [README.md](../../backend/simulators/qris-simulator/README.md) |

---

### biller-simulator

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Quarkus 3.x |
| **Port** | 8080 (container) |
| **Responsibilities** | Bill payment / billing provider simulation |
| **Documentation** | [README.md](../../backend/simulators/biller-simulator/README.md) |

---

### va-simulator

| Attribute | Value |
|-----------|-------|
| **Technology** | Java 25, Quarkus 3.x |
| **Port** | 8080 (container) |
| **Responsibilities** | Virtual Account (VA) payment simulation |
| **Documentation** | [README.md](../../backend/simulators/va-simulator/README.md) |

---

## 📚 Shared Libraries

| Library | Purpose | Documentation |
|---------|---------|---------------|
| **security-starter** | PII encryption, Data masking, Audit logging | [Starter directory](../../backend/shared/security-starter/) |
| **resilience-starter** | Circuit Breaker, Retry, Bulkhead | [Starter directory](../../backend/shared/resilience-starter/) |
| **cache-starter** | Multi-layer caching (Redis + Caffeine) | [README.md](../../backend/shared/cache-starter/README.md) |

---

## 🔗 Dependencies

### External Services

| Service | Provider | Purpose |
|---------|----------|---------|
| **PostgreSQL** | Crunchy Data | Primary database |
| **Redis/Data Grid** | Red Hat | Caching layer |
| **Kafka** | AMQ Streams | Event streaming |
| **Keycloak** | Red Hat SSO | Identity & access |
| **SendGrid** | SendGrid | Email service |
| **Twilio** | Twilio | SMS service |

---

_Last Updated: March 22, 2026_
