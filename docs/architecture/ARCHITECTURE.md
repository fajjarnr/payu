# PayU Digital Banking - Architecture Documentation

> Production-Ready Microservices Architecture for Digital Banking Platform

---

## Table of Contents

1. [Executive Summary](#1-executive-summary)
2. [System Overview](#2-system-overview)
   - 2.1 [High-Level Architecture](#21-high-level-architecture)
   - 2.2 [Design Principles](#22-design-principles)
3. [Microservices Architecture](#3-microservices-architecture)
   - 3.1 [Service Decomposition](#31-service-decomposition)
   - 3.2 [Service Specifications](#32-service-specifications)
     - 3.2.1 [Account Service](#321-account-service)
     - 3.2.2 [Auth Service](#322-auth-service)
     - 3.2.3 [Transaction Service](#323-transaction-service)
     - 3.2.4 [Wallet Service](#324-wallet-service)
     - 3.2.5 [Billing Service](#325-billing-service)
     - 3.2.6 [Notification Service](#326-notification-service)
     - 3.2.7 [KYC Service](#327-kyc-service)
     - 3.2.8 [Analytics Service](#328-analytics-service)
     - 3.2.9 [Investment Service](#329-investment-service)
     - 3.2.10 [Lending Service](#3210-lending-service)
     - 3.2.11 [Backoffice Service](#3211-backoffice-service)
     - 3.2.12 [Partner Service](#3212-partner-service)
     - 3.2.13 [Promotion Service](#3213-promotion-service)
     - 3.2.14 [Support Service](#3214-support-service)
     - 3.2.15 [Statement Service](#3215-statement-service)
     - 3.2.16 [API Portal Service](#3216-api-portal-service)
     - 3.2.17 [Gateway Service](#3217-gateway-service)
     - 3.2.18 [Compliance Service](#3218-compliance-service)
     - 3.2.19 [CMS Service](#3219-cms-service)
     - 3.2.20 [FX Service](#3220-fx-service)
     - 3.2.21 [Dispute Service](#3221-dispute-service)
     - 3.2.22 [Product Catalog Service](#3222-product-catalog-service)
     - 3.2.23 [Integration Service](#3223-integration-service)
   - 3.3 [Shared Libraries](#33-shared-libraries-common-components)
   - 3.4 [Service Communication Matrix](#34-service-communication-matrix)
   - 3.5 [Testing Strategy](#35-testing-strategy)
4. [Event-Driven Architecture](#4-event-driven-architecture)
5. [Data Architecture](#5-data-architecture)
6. [Security Architecture](#6-security-architecture)
7. [API Gateway & Service Mesh](#7-api-gateway--service-mesh)
   - 7.1 [API Gateway Architecture (C4 Component)](#71-api-gateway-architecture-c4-component)
   - 7.2 [Istio Service Mesh](#72-istio-service-mesh)
   - 7.3 [Red Hat 3scale API Management (Tier 1 Partner Gateway)](#73-red-hat-3scale-api-management-tier-1-partner-gateway)
8. [Infrastructure & DevOps](#8-infrastructure--devops)
9. [Monitoring & Observability](#9-monitoring--observability)
10. [TokoBapak Integration](#10-tokobapak-integration)
11. [Frontend Architecture](#11-frontend-architecture)
12. [Disaster Recovery & High Availability](#12-disaster-recovery--high-availability)
13. [External Service Simulators](#13-external-service-simulators)
14. [Lab Configuration & Decisions](#14-lab-configuration--decisions)

---

## Lab Project Context

> **Note**: This is a **lab project** with a realistic production approach.
> External integrations (BI-FAST, Dukcapil, QRIS) will use **simulators** for development and testing.

## 1. Executive Summary

PayU adalah platform digital banking modern yang dibangun dengan arsitektur **microservices** dan **event-driven** untuk mencapai:

- **Scalability**: Horizontal scaling per service
- **Resilience**: Fault isolation dan self-healing
- **Security**: PCI DSS Level 1 & ISO 27001 compliant
- **Performance**: Sub-second transaction processing
- **Availability**: 99.95% uptime SLA

### Technology Stack Overview

| Layer                     | Red Hat Product                      | Portable Alternative       |
| ------------------------- | ------------------------------------ | -------------------------- |
| **Container Platform**    | Red Hat OpenShift 4.22+              | Kubernetes (EKS/GKE/AKS)   |
| **Core Banking Services** | Red Hat Runtimes (Spring Boot 4.1)   | Spring Boot                |
| **Supporting Services**   | Red Hat Build of Quarkus 3.x         | Quarkus                    |
| **ML/Data Services**      | Python 3.12 (UBI-based)              | Python FastAPI             |
| **API Gateway**           | Red Hat Build of Quarkus             | Any API Gateway            |
| **Event Streaming**       | AMQ Streams (Kafka)                  | Apache Kafka, Confluent    |
| **Message Queue**         | AMQ Broker (Artemis)                 | ActiveMQ Artemis, RabbitMQ |
| **Database**              | CNPG (CloudNativePG) 16              | PostgreSQL; AWS RDS untuk production target |
| **Caching**               | Red Hat Data Grid (Hot Rod; REST v2 untuk Python)        | Redis, ElastiCache         |
| **Identity & Access**     | Red Hat Build of Keycloak (RHBK) v26 | Keycloak, Auth0            |
| **Service Mesh**          | OpenShift Service Mesh               | Istio, Linkerd             |
| **Logging**               | OpenShift Logging (LokiStack)        | Grafana Loki               |
| **Monitoring**            | OpenShift Monitoring                 | Prometheus/Grafana         |
| **Developer Hub**         | Red Hat Developer Hub                | Backstage.io (CNCF)        |
| **Shared Libraries**      | Security, Resilience, Cache Starters | Spring Boot Starters       |

> **Portability Note**: All components use standard APIs (OIDC, Hot Rod, Kafka Protocol, SQL, AMQP).
> Code remains portable - only configuration changes needed to switch providers.

### Polyglot Microservices Strategy

```text
┌─────────────────────────────────────────────────────────────────────────────┐
│                  RED HAT OPENSHIFT 4.22+ ECOSYSTEM                          │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                              │
│  CORE BANKING (Spring Boot 4.1)        SUPPORTING (Spring Boot 4.1)         │
│  ┌──────────────────────────────┐     ┌─────────────────────────────────┐    │
│  │ account-svc   auth-svc       │     │ backoffice-svc  partner-svc     │    │
│  │ transaction-svc wallet-svc   │     │ promotion-svc   support-svc     │    │
│  │ investment-svc lending-svc   │     │ compliance-svc  cms-svc         │    │
│  │ fx-svc  statement-svc        │     │ billing-svc    dispute-svc      │    │
│  │ product-catalog-svc          │     │ integration-svc                 │    │
│  └──────────────────────────────┘     └─────────────────────────────────┘    │
│                                                                              │
│  NATIVE SERVICES (Quarkus 3.x)         ML/DATA (Python 3.12 UBI)            │
│  ┌──────────────────────────────┐     ┌─────────────────────────────────┐    │
│  │ gateway-svc                  │     │ kyc-svc (OCR, liveness)         │    │
│  │ notification-svc             │     │ analytics-svc (Fraud ML)        │    │
│  │ api-portal-svc               │     │                                 │    │
│  └──────────────────────────────┘     └─────────────────────────────────┘    │
│                                                                              │
│  SHARED LIBRARIES (Java)               SIMULATORS                           │
│  ┌──────────────────────────────┐     ┌─────────────────────────────────┐    │
│  │ security-starter (PII, Audit)│     │ bi-fast-simulator               │    │
│  │ resilience-starter (Circuit) │     │ dukcapil-simulator              │    │
│  │ cache-starter (L2 Caching)   │     │ qris-simulator                  │    │
│  │ grpc-starter, saga-starter   │     │ biller-simulator                │    │
│  │ events, outbox, api-commons  │     │ va-simulator                    │    │
│  └──────────────────────────────┘     └─────────────────────────────────┘    │
└─────────────────────────────────────────────────────────────────────────────┘
```

---

## 2. System Overview

### 2.1 High-Level Architecture

#### C4 Level 1: System Context

```mermaid
C4Context
  title PayU Digital Banking - System Context

  Person(customer, "Bank Customer", "Individual or business user")
  Person(admin, "Bank Admin", "Internal operations staff")
  System_Ext(tokobapak, "TokoBapak", "E-commerce partner platform")
  System_Ext(bi_fast, "BI-FAST", "Bank Indonesia real-time transfer")
  System_Ext(dukcapil, "Dukcapil", "Indonesian population database")
  System_Ext(qris, "QRIS", "National QR payment standard")

  System(payu, "PayU Digital Banking", "Digital banking platform with microservices architecture")

  Rel(customer, payu, "Uses", "Mobile App / Web Browser")
  Rel(admin, payu, "Manages", "Admin Dashboard")
  Rel(payu, tokobapak, "Processes payments", "REST API")
  Rel(payu, bi_fast, "Transfers funds", "REST API")
  Rel(payu, dukcapil, "Verifies identity", "REST API")
  Rel(payu, qris, "Processes QR payments", "REST API")
```

#### C4 Level 2: Container Architecture

```mermaid
C4Container
  title PayU Digital Banking - Container Architecture

  Person(customer, "Bank Customer")
  Person(admin, "Bank Admin")

  System_Boundary(payu_platform, "PayU Digital Banking Platform") {
    Container(mobile, "Mobile App", "React Native / Expo", "Customer-facing mobile application")
    Container(web_app, "Web App", "Next.js 16", "Customer web portal")
    Container(admin_web, "Admin Dashboard", "Next.js 16", "Internal administration interface")
    Container(gateway, "API Gateway", "Quarkus Native", "Rate limiting, JWT validation, routing")

    System_Boundary(core_banking, "Core Banking Services") {
      Container(account_svc, "Account Service", "Spring Boot 4.1", "User accounts, multi-pocket, profile")
      Container(auth_svc, "Auth Service", "Spring Boot 4.1", "Authentication, MFA, OAuth2")
      Container(transaction_svc, "Transaction Service", "Spring Boot 4.1", "Transfer/BI-FAST/SKN/RTGS, QRIS/VA/SplitBill/Batch, outbox+reconciler (ADR-0060)")
      Container(wallet_svc, "Wallet Service", "Spring Boot 4.1", "Double-entry Journal+Ledger, holds, RLS (ADR-0049)")
      Container(investment_svc, "Investment Service", "Spring Boot 4.1", "Mutual funds, Gold investment")
      Container(lending_svc, "Lending Service", "Spring Boot 4.1", "Loans, PayLater, credit scoring")
      Container(fx_svc, "FX Service", "Spring Boot 4.1", "Currency exchange rates")
      Container(statement_svc, "Statement Service", "Spring Boot 4.1", "PDF E-Statement generation")
    }

    System_Boundary(supporting_services, "Supporting Services") {
      Container(kyc_svc, "KYC Service", "Python FastAPI", "OCR, liveness detection")
      Container(notification_svc, "Notification Service", "Quarkus Native", "Push, SMS, Email")
      Container(billing_svc, "Billing Service", "Spring Boot 4.1", "Bill payments")
      Container(gateway_svc, "Gateway Service", "Quarkus Native", "Internal API gateway")
      Container(api_portal_svc, "API Portal Service", "Quarkus Native", "OpenAPI docs & sandbox")
      Container(analytics_svc, "Analytics Service", "Python FastAPI", "Fraud scoring, insights")
      Container(va_sim, "VA Simulator", "Quarkus Native", "Virtual account simulation")
    }

    System_Boundary(admin_services, "Admin & Supporting Services") {
      Container(backoffice_svc, "Backoffice Service", "Spring Boot 4.1", "Internal admin operations")
      Container(partner_svc, "Partner Service", "Spring Boot 4.1", "Partner integration, webhooks")
      Container(promotion_svc, "Promotion Service", "Spring Boot 4.1", "Campaigns, vouchers, rewards")
      Container(support_svc, "Support Service", "Spring Boot 4.1", "Customer support, ticketing")
      Container(compliance_svc, "Compliance Service", "Spring Boot 4.1", "Regulatory compliance, AML")
      Container(cms_svc, "CMS Service", "Spring Boot 4.1", "Banners, promos, dynamic content")
      Container(dispute_svc, "Dispute Service", "Spring Boot 4.1", "Refund & dispute resolution")
      Container(product_catalog_svc, "Product Catalog Service", "Spring Boot 4.1", "Partner product registry")
      Container(integration_svc, "Integration Service", "Spring Boot 4.1", "External system integration")
    }

    ContainerDb(accounts_db, "Accounts Database", "PostgreSQL 16", "User accounts, pockets")
    ContainerDb(transactions_db, "Transactions Database", "PostgreSQL 16 + Outbox", "Transaction records, events")
    ContainerDb(wallet_db, "Wallet Database", "PostgreSQL 16", "Double-entry ledger")
    ContainerDb(kyc_db, "KYC Database", "PostgreSQL 16", "eKYC data (JSONB)")
    ContainerDb(analytics_db, "Analytics Database", "PostgreSQL 16 + TimescaleDB ext", "Time-series analytics")

    ContainerQueue(kafka_streams, "AMQ Streams (Kafka)", "Apache Kafka 3.7", "Event streaming, CDC")
    ContainerQueue(amq_broker, "AMQ Broker (Artemis)", "AMQP 1.0", "Point-to-point messaging")

    ContainerDb(cache, "Data Grid", "Hot Rod (Red Hat Data Grid)", "Multi-layer caching, rate limiting")

    Container(sso, "Red Hat SSO (RHBK)", "Keycloak v26", "Identity & access management")
  }

  System_Ext(bi_fast, "BI-FAST Simulator", "External transfer network")
  System_Ext(dukcapil, "Dukcapil Simulator", "Identity verification")
  System_Ext(qris, "QRIS Simulator", "QR payment standard")
  System_Ext(va_sim, "VA Simulator", "Virtual account standard")
  System_Ext(tokobapak, "TokoBapak", "E-commerce partner")

  Rel(customer, mobile, "Uses")
  Rel(customer, web_app, "Uses")
  Rel(admin, admin_web, "Uses")
  Rel(mobile, gateway, "HTTPS", "JWT")
  Rel(web_app, gateway, "HTTPS", "JWT")
  Rel(admin_web, gateway, "HTTPS", "JWT")
  Rel(gateway, sso, "Validates tokens", "OIDC")
  Rel(gateway, account_svc, "Routes to")
  Rel(gateway, auth_svc, "Routes to")
  Rel(gateway, transaction_svc, "Routes to")
  Rel(gateway, wallet_svc, "Routes to")
  Rel(gateway, kyc_svc, "Routes to")
  Rel(gateway, backoffice_svc, "Routes to")
  Rel(gateway, partner_svc, "Routes to")

  Rel(account_svc, accounts_db, "Connects to")
  Rel(transaction_svc, transactions_db, "Connects to")
  Rel(wallet_svc, wallet_db, "Connects to")
  Rel(kyc_svc, kyc_db, "Connects to")
  Rel(analytics_svc, analytics_db, "Connects to")

  Rel(transaction_svc, kafka_streams, "Publishes events")
  Rel(account_svc, kafka_streams, "Publishes events")
  Rel(wallet_svc, kafka_streams, "Publishes events")
  Rel(analytics_svc, kafka_streams, "Consumes events")

  Rel(notification_svc, amq_broker, "Consumes messages")

  Rel(account_svc, cache, "Reads/Writes")
  Rel(auth_svc, cache, "Reads/Writes")
  Rel(wallet_svc, cache, "Reads/Writes")

  Rel(transaction_svc, bi_fast, "Initiates transfer")
  Rel(kyc_svc, dukcapil, "Verifies identity")
  Rel(transaction_svc, qris, "Processes QR payment")
  Rel(partner_svc, tokobapak, "Payment integration", "Webhooks")
```

### 2.2 Design Principles

| Principle                | Implementation                              |
| ------------------------ | ------------------------------------------- |
| **Domain-Driven Design** | Services aligned with banking domains       |
| **Database per Service** | Each service owns its data store            |
| **Immutable Ledger**     | Double-entry, no UPDATE/DELETE on financial facts; corrections via reversal entries |
| **CQRS**                 | Separated read/write models for performance |
| **Saga Pattern**         | Distributed transaction management via saga-starter |
| **Zero Trust**           | mTLS between all services (UAT+)           |

---

## 3. Microservices Architecture

### 3.1 Service Decomposition

```text
                               ┌─────────────────────────────────────┐
                               │           CORE BANKING              │
                               └─────────────────────────────────────┘
                                              │
         ┌───────────────┬───────────────┬────┴────┬───────────────┬───────────────┐
         │               │               │         │               │               │
    ┌────▼────┐    ┌─────▼─────┐   ┌─────▼─────┐ ┌─▼───────────┐ ┌─▼───────────┐ ┌─▼───────────┐
    │ Account │    │   Auth    │   │Transaction│ │   Wallet    │ │ Investment  │ │  Lending    │
    │ Service │    │  Service  │   │  Service  │ │   Service   │ │  Service    │ │  Service    │
    └─────────┘    └───────────┘   └───────────┘ └─────────────┘ └─────────────┘ └─────────────┘

                               ┌─────────────────────────────────────┐
                               │         SUPPORTING SERVICES         │
                               └─────────────────────────────────────┘
                                              │
    ┌───────────────┬───────────────┬─────────┴──────┬───────────────┬───────────────┐
    │               │               │                │               │               │
┌───▼───────┐ ┌─────▼─────┐ ┌───────▼─────┐ ┌────────▼─────┐ ┌───────▼─────┐ ┌───────▼─────┐
│    KYC    │ │Notification│ │  Analytics  │ │   Gateway    │ │   Billing   │ │     CMS     │
│  Service  │ │  Service   │ │   Service   │ │   Service    │ │   Service   │ │   Service   │
└───────────┘ └────────────┘ └─────────────┘ └──────────────┘ └─────────────┘ └─────────────┘

                               ┌─────────────────────────────────────┐
                               │         ADDITIONAL SERVICES         │
                               └─────────────────────────────────────┘
                                              │
    ┌───────────────┬───────────────┬─────────┴──────┬───────────────┬───────────────┐
    │               │               │                │               │               │
┌───▼───────┐ ┌─────▼─────┐ ┌───────▼─────┐ ┌────────▼─────┐ ┌───────▼─────┐ ┌───────▼─────┐
│Backoffice │ │  Partner  │ │  Promotion  │ │   Support    │ │ Compliance  │ │  Dispute    │
│  Service  │ │  Service  │ │   Service   │ │   Service    │ │   Service   │ │  Service    │
└───────────┘ └───────────┘ └─────────────┘ └──────────────┘ └─────────────┘ └─────────────┘

                               ┌─────────────────────────────────────┐
                               │         GATEWAY & INTEGRATION       │
                               └─────────────────────────────────────┘
                                              │
                           ┌──────────────────┴──────────────────┐
                     ┌─────▼─────┐                         ┌─────▼─────┐
                     │  Product  │                         │Integration│
                     │  Catalog  │                         │  Service  │
                     └───────────┘                         └───────────┘
```

### 3.2 Service Specifications

#### 3.2.1 Account Service

| Attribute            | Value                                           |
| -------------------- | ----------------------------------------------- |
| **Technology**       | Java 25, Spring Boot 4.1.x                      |
| **Database**         | PostgreSQL                                      |
| **Port**             | 8001                                            |
| **Responsibilities** | User accounts, multi-pocket, profile management |

```text
account-service/
├── src/main/java/id/payu/account/
├── AccountServiceApplication.java
├── config/                     # Configuration classes
├── domain/
│   ├── entity/                 # Account, Pocket, Profile
│   ├── event/                  # Domain events
│   ├── repository/             # Repository interfaces
│   └── service/                # Domain services
├── application/
│   ├── command/                # CQRS commands
│   ├── query/                  # CQRS queries
│   └── saga/                   # Saga participants
├── infrastructure/
│   ├── persistence/            # JPA implementations
│   ├── messaging/              # Kafka producers/consumers
│   └── external/               # External service clients
└── api/
    ├── rest/                   # REST controllers
    └── grpc/                   # gRPC services (internal)
└── src/main/resources/
    ├── application.yml
    └── db/migration/               # Flyway migrations
```

**Key APIs:**

| Endpoint                    | Method | Description           |
| --------------------------- | ------ | --------------------- |
| `/v1/accounts`              | POST   | Open new account      |
| `/v1/accounts/{id}`         | GET    | Get account details   |
| `/v1/accounts/{id}/pockets` | POST   | Create savings pocket |
| `/v1/accounts/{id}/pockets` | GET    | List all pockets      |

---

#### 3.2.2 Auth Service

| Attribute            | Value                                           |
| -------------------- | ----------------------------------------------- |
| **Technology**       | Java 25, Spring Boot 4.1.x, Keycloak            |
| **Database**         | PostgreSQL                                      |
| **Port**             | 8002                                            |
| **Responsibilities** | Authentication, MFA, OAuth2, session management |

**Security Features:**

- Biometric authentication (fingerprint, face ID)
- Device binding & trust management
- Transaction PIN with rate limiting
- Adaptive MFA based on risk score

---

#### 3.2.3 Transaction Service

| Attribute            | Value                                       |
| -------------------- | ------------------------------------------- |
| **Technology**       | Java 25, Spring Boot 4.1.x                  |
| **Database**         | PostgreSQL + Outbox (transactional) + RLS + ShedLock |
| **Port**             | 8003                                        |
| **Responsibilities** | Transfer (internal / BI-FAST / SKN / RTGS), QRIS, Virtual Account, SplitBill, Batch Disbursement, Scheduled Transfer, Smart Routing; wallet integration (reserve/commit/release); outbox `payu.transaction.*.v1` + `.dlq` (ADR-0041); reconciliation `payu.transaction.*` (PADG 14/2025) — see ADR-0060 |
| **Glossary** | `Transaction` = orchestration state machine (mutable, `transactions` table `PENDING→COMPLETED`, `@Version`); `Transfer` = internal 1-hop atomik; `Disbursement` = payout eksternal async; `Payment` = QRIS/VA collection; `BillPayment` = di `billing-service` (`BillerType` PLN/PDAM) bukan di sini — see CONTEXT.md §Transaction Orchestration, ADR-0060 |

**Transaction Types (orchestration, bukan ledger truth — ledger di `wallet-service` ADR-0049):**

| Type | Rail | Processing | SLA | Notes |
| --- | --- | --- | --- | --- |
| Internal Transfer | PayU internal | Sync 1-hop `wallet.transferBalance()` | < 1s | no reserve, idempoten `referenceNumber` |
| BI-FAST | BI-FAST | Async `reserve→rail→settle FOR UPDATE` + callback + inbox dedup | < 5s | `X-Idempotency-Key` UNIQUE(tenant_id,key) V28, reconciler 5m |
| SKN / RTGS | SKN/RTGS clearing | Async via `sknServicePort`/`rgsServicePort` → `integration-service` adapter | < 30s / < 5m | batch window, `settleInterbankTransfer` |
| QRIS Payment | QRIS | Sync | < 3s | `isEligible` via `TransferRoute` |
| Virtual Account | VA | Async `PENDING→PAID/EXPIRED` | < 5s callback | `va-simulator`, HMAC + idempotency |
| SplitBill | — | Sync calc + async settlement | < 1s calc | `split_bills` + `split_bill_participants` (`@Version`) |
| Batch Disbursement | BI-FAST bulk | Async `PENDING→PROCESSING→COMPLETED/PARTIAL` | < 30s per item | `batch_disbursements` + `disbursements` `UNIQUE(idempotency_key)` |
| Scheduled Transfer | — | Scheduled `@SchedulerLock usingDbTime` | cron | `scheduled_transfers` |

---

#### 3.2.4 Wallet Service

| Attribute            | Value                             |
| -------------------- | --------------------------------- |
| **Technology**       | Java 25, Spring Boot 4.1.x        |
| **Database**         | PostgreSQL (Double-entry ledger)  |
| **Port**             | 8004                              |
| **Responsibilities** | Balance management, ledger, holds |

**Double-Entry Ledger Design (canonical — ADR-0049, CONTEXT.md §Wallet):**

```sql
-- Journal header: atomic grouping per business transaction (ADR-0049)
CREATE TABLE journal_entries (
    id UUID PRIMARY KEY,
    transaction_id UUID NOT NULL UNIQUE, -- idempotency key, one journal per transaction
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Immutable append-only ledger, corrections via reversal journal (never UPDATE/DELETE)
-- REVOKE UPDATE,DELETE ON ledger_entries FROM payu_app; FORCE RLS per ADR-0033
CREATE TABLE ledger_entries (
    id UUID PRIMARY KEY,
    transaction_id UUID NOT NULL REFERENCES journal_entries(transaction_id),
    journal_entry_id UUID NOT NULL REFERENCES journal_entries(id),
    account_id UUID NOT NULL,
    coa_code VARCHAR(32) NOT NULL, -- Chart of Accounts enum: ASSET_WALLET, LIABILITY_CLEARING, SYSTEM_BI_FAST_CLEARING (top-level file)
    entry_type VARCHAR(10) NOT NULL, -- DEBIT, CREDIT
    amount DECIMAL(19,4) NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'IDR',
    balance_after DECIMAL(19,4) NOT NULL, -- denormalized for O(1) reads, reconciled vs SUM(ledger)
    reference_type VARCHAR(32), -- e.g. REVERSAL, TRANSFER, DISBURSEMENT
    reference_id UUID, -- original journal id for reversals
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT positive_amount CHECK (amount > 0)
    -- invariant enforced in domain Journal.isBalanced() + DB deferred CHECK SUM(DEBIT)=SUM(CREDIT) per journal_entry_id
);
```

> `Wallet` (`balance`, `reservedBalance`, `currency`, `version` optimistic locking) adalah materialized view untuk `available = balance - reservedBalance >=0` (`reserve/commit/release`); source of truth = `ledger_entries` (replay `SUM(credits)-SUM(debits)`). Bill payment (`billing-service` `BillPayment` `BillerType`) dan `VirtualAccount` bukan ledger di sini — lihat §3.2.3 & ADR-0060.

---

#### 3.2.5 Billing Service

| Attribute            | Value                                               |
| -------------------- | --------------------------------------------------- |
| **Technology**       | Java 25, Spring Boot 4.1.x                       |
| **Database**         | PostgreSQL                                          |
| **Port**             | 8005                                                |
| **Responsibilities** | Bill payments (PLN, PDAM, BPJS), wallet integration |

---

#### 3.2.6 Notification Service

| Attribute            | Value                                           |
| -------------------- | ----------------------------------------------- |
| **Technology**       | Java 25, Quarkus 3.x (Native)                   |
| **Database**         | PostgreSQL                                      |
| **Cache**            | Red Hat Data Grid (Hot Rod; REST v2 untuk Python)                   |
| **Messaging**        | AMQ Broker (AMQP 1.0)                           |
| **Port**             | 8006                                            |
| **Responsibilities** | Push notifications, SMS, Email, in-app messages |

**Notification Channels:**

| Channel  | Provider       | Use Case              |
| -------- | -------------- | --------------------- |
| Push     | Firebase FCM   | Real-time alerts      |
| SMS      | Twilio / Local | OTP, critical alerts  |
| Email    | SendGrid       | Statements, marketing |
| WhatsApp | Meta Business  | Customer support      |

---

#### 3.2.7 KYC Service

| Attribute            | Value                                                |
| -------------------- | ---------------------------------------------------- |
| **Technology**       | Python 3.12, FastAPI (UBI-based)                     |
| **Database**         | PostgreSQL (JSONB)                                   |
| **Port**             | 8007                                                 |
| **Responsibilities** | eKYC, OCR, liveness detection, Dukcapil verification |

**ML Pipeline:**

```text
┌─────────────┐    ┌─────────────┐    ┌─────────────┐    ┌─────────────┐
│  KTP Image  │───▶│  OCR Model  │───▶│  Liveness   │───▶│  Dukcapil   │
│   Upload    │    │ (PyTorch)   │    │  Detection  │    │    API      │
└─────────────┘    └─────────────┘    └─────────────┘    └─────────────┘
                                                                │
                                                                ▼
                                                         ┌─────────────┐
                                                         │  KYC Score  │
                                                         │  & Decision │
                                                         └─────────────┘
```

---

#### 3.2.8 Analytics Service

| Attribute            | Value                                             |
| -------------------- | ------------------------------------------------- |
| **Technology**       | Python 3.12, FastAPI (UBI-based)                  |
| **Database**         | PostgreSQL 16 + TimescaleDB ext                                       |
| **Port**             | 8008                                              |
| **Responsibilities** | Fraud scoring, user insights, time-series metrics |

---

#### 3.2.9 Investment Service

| Attribute            | Value                                               |
| -------------------- | --------------------------------------------------- |
| **Technology**       | Java 25, Spring Boot 4.1.x                          |
| **Database**         | PostgreSQL                                          |
| **Port**             | 8009                                                |
| **Responsibilities** | Mutual funds, Gold investment, Portfolio management |

---

#### 3.2.10 Lending Service

| Attribute            | Value                                       |
| -------------------- | ------------------------------------------- |
| **Technology**       | Java 25, Spring Boot 4.1.x                  |
| **Database**         | PostgreSQL                                  |
| **Port**             | 8010                                        |
| **Responsibilities** | Loans, PayLater, Credit scoring integration |

---

#### 3.2.11 Backoffice Service

| Attribute            | Value                                            |
| -------------------- | ------------------------------------------------ |
| **Technology**       | Java 25, Spring Boot 4.1.x                       |
| **Database**         | PostgreSQL                                       |
| **Port**             | 8011                                             |
| **Responsibilities** | Internal admin dashboard, audit, user management |

---

#### 3.2.12 Partner Service

| Attribute            | Value                                             |
| -------------------- | ------------------------------------------------- |
| **Technology**       | Java 25, Spring Boot 4.1.x                        |
| **Database**         | PostgreSQL                                        |
| **Port**             | 8012                                              |
| **Responsibilities** | Partner integration, API key management, webhooks |

---

#### 3.2.13 Promotion Service

| Attribute            | Value                                        |
| -------------------- | -------------------------------------------- |
| **Technology**       | Java 25, Spring Boot 4.1.x                   |
| **Database**         | PostgreSQL                                   |
| **Port**             | 8013                                         |
| **Responsibilities** | Promo campaigns, vouchers, rewards, cashback |

---

#### 3.2.14 Support Service

| Attribute            | Value                                          |
| -------------------- | ---------------------------------------------- |
| **Technology**       | Java 25, Spring Boot 4.1.x                     |
| **Database**         | PostgreSQL                                     |
| **Port**             | 8014                                           |
| **Responsibilities** | Customer support, ticketing, FAQ, chat support |

---

#### 3.2.15 Statement Service

| Attribute            | Value                                |
| -------------------- | ------------------------------------ |
| **Technology**       | Java 25, Spring Boot 4.1.x           |
| **Database**         | PostgreSQL                           |
| **Port**             | 8015                                 |
| **Responsibilities** | PDF E-Statement generation & storage |

---

#### 3.2.16 API Portal Service

| Attribute            | Value                                              |
| -------------------- | -------------------------------------------------- |
| **Technology**       | Java 25, Quarkus 3.x (Native)                      |
| **Database**         | PostgreSQL                                         |
| **Port**             | 8021                                               |
| **Responsibilities** | Centralized OpenAPI Docs & Sandbox, partner portal |

---

#### 3.2.17 Gateway Service

| Attribute            | Value                                               |
| -------------------- | --------------------------------------------------- |
| **Technology**       | Java 25, Quarkus 3.x (Native)                       |
| **Database**         | PostgreSQL                                          |
| **Port**             | 8080                                                |
| **Responsibilities** | API Gateway, Routing, Rate Limiting, Authentication |

---

#### 3.2.18 Compliance Service

| Attribute            | Value                                                 |
| -------------------- | ----------------------------------------------------- |
| **Technology**       | Java 25, Spring Boot 4.1.x                            |
| **Database**         | PostgreSQL                                            |
| **Port**             | 8087                                                  |
| **Responsibilities** | Regulatory compliance, AML/CFT, transaction screening |

---

#### 3.2.19 CMS Service

| Attribute            | Value                                |
| -------------------- | ------------------------------------ |
| **Technology**       | Java 25, Spring Boot 4.1.x           |
| **Database**         | PostgreSQL                           |
| **Port**             | 8095                                 |
| **Responsibilities** | Banners, Promos, Dynamic App Content |

---

#### 3.2.20 FX Service

| Attribute            | Value                                     |
| -------------------- | ----------------------------------------- |
| **Technology**       | Java 25, Spring Boot 4.1.x                |
| **Database**         | PostgreSQL                                |
| **Port**             | 8096                                      |
| **Responsibilities** | Currency exchange rates, conversion logic |

---

#### 3.2.21 Dispute Service

| Attribute            | Value                                                  |
| -------------------- | ------------------------------------------------------ |
| **Technology**       | Java 25, Spring Boot 4.1.x                             |
| **Database**         | PostgreSQL                                             |
| **Port**             | 8098                                                   |
| **Responsibilities** | Refund processing, dispute resolution, chargeback mgmt |

---

#### 3.2.22 Product Catalog Service

| Attribute            | Value                                        |
| -------------------- | -------------------------------------------- |
| **Technology**       | Java 25, Spring Boot 4.1.x                   |
| **Database**         | PostgreSQL                                   |
| **Port**             | 8100                                         |
| **Responsibilities** | Partner product registry, catalog management |

---

#### 3.2.23 Integration Service

| Attribute            | Value                                           |
| -------------------- | ----------------------------------------------- |
| **Technology**       | Java 25, Spring Boot 4.1.x                      |
| **Database**         | PostgreSQL                                      |
| **Port**             | 8101                                            |
| **Responsibilities** | External system integration, adapter management |

---

### 3.3 Shared Libraries (Common Components)

| Library                | Platform    | Purpose                              |
| ---------------------- | ----------- | ------------------------------------ |
| **security-starter**   | Spring Boot | Encryption, Masking, Audit           |
| **resilience-starter** | Spring Boot | Circuit Breaker, Retry, Bulkhead     |
| **cache-starter**      | Spring Boot | Multi-layer Hot Rod + Caffeine cache   |
| **grpc-starter**       | Spring Boot | gRPC server/client auto-config       |
| **events-starter**     | Spring Boot | CloudEvent envelope, Kafka producers |
| **outbox-starter**     | Spring Boot | Transactional outbox pattern         |
| **saga-starter**       | Spring Boot | Saga orchestration framework         |
| **api-commons**        | Spring Boot | Shared DTOs, error codes, pagination |
| **archunit-starter**   | Spring Boot | Architecture test rules              |
| **flyway**             | Spring Boot | Shared migration config              |

### 3.4 Service Communication Matrix

| From → To                   | Protocol  | Pattern          |
| --------------------------- | --------- | ---------------- |
| Gateway → Services          | HTTP/REST | Sync             |
| Service → Service (query)   | gRPC      | Sync             |
| Service → Service (command) | Kafka     | Async            |
| Service → External          | HTTP/REST | Async + Callback |

---

### 3.5 Testing Strategy

#### Testing Stack

| Tool                     | Purpose                | Scope                            |
| ------------------------ | ---------------------- | -------------------------------- |
| **JUnit 5**              | Unit testing framework | All Java services                |
| **Mockito**              | Mocking dependencies   | Service layer tests              |
| **Testcontainers**       | Integration testing    | PostgreSQL, Kafka                |
| **ArchUnit**             | Architecture rules     | Layered architecture enforcement |
| **JaCoCo**               | Code coverage          | Coverage reporting               |
| **Spring Security Test** | Security testing       | Auth context mocking             |

#### Test Types

| Type                   | Description                | Tools          |
| ---------------------- | -------------------------- | -------------- |
| **Unit Tests**         | Isolated business logic    | Mockito        |
| **Controller Tests**   | REST API endpoints         | @WebMvcTest    |
| **Architecture Tests** | Enforce layer dependencies | ArchUnit       |
| **Integration Tests**  | Full service with real DB  | Testcontainers |

#### Test Structure (per service)

```text
src/test/java/id/payu/<service>/
├── service/           # Unit tests with Mockito
├── controller/        # WebMvcTest for REST endpoints
├── architecture/      # ArchUnit rules enforcement
└── integration/       # Testcontainers-based tests
```

#### Test Commands

```bash
mvn test                # Run all tests
mvn test jacoco:report  # With coverage report
mvn test -Dtest=*Arch*  # Architecture tests only
```

#### Clean Architecture Decision

> **Amendment (Mar 2026)**: All 21 backend services now use Hexagonal Architecture — 100% compliance after TD-ARCH-004 refactoring. See ADR-0004.

| Service Type                                | Architecture     | Rationale                                |
| ------------------------------------------- | ---------------- | ---------------------------------------- |
| Core Banking (account, transaction, wallet) | Clean/Hexagonal  | Complex domain, high testability needed  |
| Supporting (notification, billing, cms)     | Hexagonal        | Refactored for consistency (TD-ARCH-004) |
| ML Services (kyc, analytics)                | Simplified Clean | Focus on ML logic isolation              |

---

## 4. Event-Driven Architecture

### 4.1 Kafka Topic Design

```text
payu.                              # Namespace prefix
├── accounts.                      # Account domain
│   ├── account-created            # Account lifecycle events
│   ├── account-updated
│   ├── pocket-created
│   └── pocket-balance-changed
├── transactions.                  # Transaction domain
│   ├── transaction-initiated      # Transaction saga events
│   ├── transaction-validated
│   ├── transaction-completed
│   └── transaction-failed
├── wallet.                        # Wallet domain
│   ├── balance-reserved           # Hold/release events
│   ├── balance-committed
│   └── balance-released
├── notifications.                 # Notification domain
│   ├── notification-requested     # Outbound notifications
│   └── notification-delivered
└── dlq.                          # Dead Letter Queues
    ├── transactions-dlq
    └── notifications-dlq
```

### 4.2 Saga Pattern - Transfer Flow (C4 Dynamic)

```mermaid
C4Dynamic
  title Transfer Saga Orchestration - Transaction Flow

  Person(user, "Customer")
  System(transaction_svc, "Transaction Service")
  System(wallet_svc, "Wallet Service")
  System(account_svc, "Account Service")
  System(notification_svc, "Notification Service")
  Container(events, "Kafka", "Kafka Topic", "payu.transactions")

  Rel(user, transaction_svc, "1. POST /v1/transfers", "HTTPS")
  Rel(transaction_svc, wallet_svc, "2. Reserve balance command", "gRPC")
  Rel(wallet_svc, transaction_svc, "3. BalanceReserved event", "Kafka")
  Rel(transaction_svc, account_svc, "4. Validate recipient query", "gRPC")
  Rel(account_svc, transaction_svc, "5. RecipientValid response", "gRPC")
  Rel(transaction_svc, wallet_svc, "6. Commit transfer command", "gRPC")
  Rel(wallet_svc, transaction_svc, "7. BalanceCommitted event", "Kafka")
  Rel(transaction_svc, events, "8. Publish TransactionCompleted", "Kafka")
  Rel(events, notification_svc, "9. Consume event", "Kafka")
  Rel(notification_svc, user, "10. Send push notification", "FCM")
  Rel(transaction_svc, user, "11. Return transfer success", "HTTPS")
```

### 4.3.1 Compensating Transactions (Failure Flow)

```mermaid
C4Dynamic
  title Transfer Saga - Compensating Transaction Flow

  Person(user, "Customer")
  System(transaction_svc, "Transaction Service")
  System(wallet_svc, "Wallet Service")
  System(dlq, "payu.transactions.dlq", "Dead Letter Queue")

  Rel(user, transaction_svc, "1. POST /v1/transfers", "HTTPS")
  Rel(transaction_svc, wallet_svc, "2. Reserve balance command", "gRPC")
  Rel(wallet_svc, transaction_svc, "3. BalanceReservationFailed event", "Kafka")
  Rel(transaction_svc, wallet_svc, "4. Release balance command", "gRPC (Compensation)")
  Rel(wallet_svc, transaction_svc, "5. BalanceReleased event", "Kafka")
  Rel(transaction_svc, dlq, "6. Publish failed event", "Kafka")
  Rel(transaction_svc, user, "7. Return transfer failed", "HTTPS")
```

### 4.3 Compensating Transactions

Saga orchestration dipakai untuk distributed transaction. Implementasi memakai
`saga-starter` (bukan Axon): orchestrator mengelola step + compensation dengan
persistence transaksional dan retry.

```java
// Pola: extend SagaOrchestrator<T> + daftarkan SagaStep dengan compensation
@Component
public class TransferSagaOrchestrator extends SagaOrchestrator<TransferSagaContext> {

    public TransferSagaOrchestrator(
            SagaRepository sagaRepository,
            @Qualifier("sagaTaskExecutor") TaskExecutor sagaTaskExecutor,
            @Qualifier("sagaRetryScheduler") ScheduledExecutorService sagaRetryScheduler,
            PlatformTransactionManager transactionManager,
            WalletServicePort walletServicePort) {
        super(sagaRepository, sagaTaskExecutor, sagaRetryScheduler, transactionManager);
        initialize("TRANSFER_SAGA", List.of(
            SagaStep.<TransferSagaContext>withCompensation(
                "RESERVE_BALANCE", this::reserveBalanceStep, this::compensateReserve
            ),
            SagaStep.<TransferSagaContext>withCompensation(
                "CREDIT_RECIPIENT", this::creditRecipientStep, this::compensateCredit
            )
        ));
    }

    // Step 1: reserve sender balance; compensation: release reservation
    // Step 2: credit recipient; compensation: reverse credit via ledger reversal
}
```

Compensation untuk data finansial wajib lewat **reversal entry** (immutable
ledger), bukan DELETE. Contoh produksi: `CashbackSagaOrchestrator` di
`promotion-service` (backend/promotion-service/.../application/saga/).

---

## 5. Data Architecture

### 5.1 Database Strategy (C4 Container)

```mermaid
C4Container
  title PayU Data Architecture - Database per Service Pattern

  System_Boundary(core_banking_db, "Core Banking Data Layer") {
    ContainerDb(accounts_db, "Accounts Database", "PostgreSQL 16", "User accounts, pockets, profiles")
    ContainerDb(transactions_db, "Transactions Database", "PostgreSQL 16 + Outbox", "Transaction records, audit trail")
    ContainerDb(wallet_db, "Wallet Database", "PostgreSQL 16", "Double-entry ledger")
    ContainerDb(auth_db, "Auth Database", "PostgreSQL 16", "Sessions, devices, MFA")
    ContainerDb(investment_db, "Investment Database", "PostgreSQL 16", "Portfolios, mutual funds")
    ContainerDb(lending_db, "Lending Database", "PostgreSQL 16", "Loans, credit scoring")
  }

  System_Boundary(supporting_db, "Supporting Services Data Layer") {
    ContainerDb(kyc_db, "KYC Database", "PostgreSQL 16 (JSONB)", "eKYC documents, OCR results")
    ContainerDb(notification_db, "Notification Database", "PostgreSQL 16", "Notification history")
    ContainerDb(analytics_db, "Analytics Database", "PostgreSQL 16 + TimescaleDB ext", "Time-series metrics, fraud data")
    ContainerDb(cms_db, "CMS Database", "PostgreSQL 16", "Banners, promotions, content")
  }

  System_Boundary(caching_layer, "Caching Layer") {
    ContainerDb(data_grid, "Data Grid", "Red Hat Data Grid (Hot Rod)", "Multi-layer caching")
  }

  System_Boundary(event_streaming, "Event Streaming") {
    ContainerQueue(kafka, "AMQ Streams (Kafka)", "Apache Kafka 3.7", "Event log, CDC")
    ContainerQueue(outbox, "Outbox", "PostgreSQL 16 (per service)", "Transactional outbox for event publishing")
  }

  System_Boundary(message_queue, "Message Queue") {
    ContainerQueue(amq, "AMQ Broker (Artemis)", "AMQP 1.0", "Notification queue")
  }

  Container(account_svc, "Account Service", "Spring Boot 4.1")
  Container(transaction_svc, "Transaction Service", "Spring Boot 4.1")
  Container(wallet_svc, "Wallet Service", "Spring Boot 4.1")
  Container(kyc_svc, "KYC Service", "Python FastAPI")
  Container(notification_svc, "Notification Service", "Quarkus Native")
  Container(analytics_svc, "Analytics Service", "Python FastAPI")

  Rel(account_svc, accounts_db, "Reads/Writes")
  Rel(account_svc, data_grid, "Cache hit/miss")
  Rel(account_svc, kafka, "Publishes events")

  Rel(transaction_svc, transactions_db, "Reads/Writes")
  Rel(transaction_svc, outbox, "Writes events atomically")
  Rel(transaction_svc, kafka, "Publishes events")
  Rel(transaction_svc, data_grid, "Idempotency check")

  Rel(wallet_svc, wallet_db, "Reads/Writes")
  Rel(wallet_svc, data_grid, "Balance cache")
  Rel(wallet_svc, kafka, "Publishes events")

  Rel(kyc_svc, kyc_db, "Stores JSONB")
  Rel(kyc_svc, data_grid, "Temporary cache")

  Rel(notification_svc, amq, "Consumes messages")
  Rel(notification_svc, notification_db, "Logs status")

  Rel(analytics_svc, analytics_db, "Writes metrics")
  Rel(analytics_svc, kafka, "Consumes events")
```

> **Portability**: All services use standard Hot Rod clients (`spring-data-infinispan`/`hotrod-client`); Python pakai REST v2 (`/rest/v2/caches/`).
> Data Grid endpoint tanpa RESP — migrasi ke cache lain membutuhkan adapter tersendiri.

### 5.2 CQRS Implementation (C4 Dynamic)

```mermaid
C4Dynamic
  title CQRS Pattern - Command Query Responsibility Segregation

  Person(user, "User")
  Container(write_api, "Command API", "Spring MVC", "Handles POST/PUT/DELETE")
  Container(read_api, "Query API", "Spring MVC", "Handles GET requests")
  ContainerDb(write_db, "Write Model", "PostgreSQL", "Source of truth")
  ContainerDb(read_cache, "Read Model", "Data Grid (Hot Rod)", "Denormalized view")
  Container(cdc, "CDC Events", "Kafka Connect", "Debezium change data capture")

  Rel(user, write_api, "1. POST /v1/accounts", "Command")
  Rel(write_api, write_db, "2. Execute command")
  Rel(write_db, cdc, "3. Publish change", "CDC")
  Rel(cdc, read_cache, "4. Update cache", "Projection")
  Rel(read_cache, user, "5. Return cached", "Query")
  Rel(user, read_api, "6. GET /v1/accounts", "Query")
  Rel(read_api, read_cache, "7. Read from cache")
```

### 5.3 Transactional Outbox

Event publication atomik dengan business transaction. Producer menulis event ke
tabel outbox dalam transaksi yang sama, relayer mem-publish ke Kafka (format
CloudEvents 1.0.2, topic `payu.<domain>.<event-type>.v<n>`). Implementasi:
`backend/shared/outbox-starter/`.

```sql
-- Outbox table (per service schema)
CREATE TABLE outbox_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    aggregate_type VARCHAR(100) NOT NULL,
    aggregate_id VARCHAR(100) NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    payload JSONB NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',  -- PENDING, PUBLISHED, FAILED
    created_at TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    published_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_outbox_status_created ON outbox_events(status, created_at);
```

Immutable ledger: entri finansial tidak pernah di-UPDATE/DELETE; koreksi lewat
reversal entry (double-entry debit+credit) dengan audit trail.

### 5.4 Entity Relationship Diagram

```text
┌─────────────────────────────────────────────────────────────────────────────┐
│                          CORE BANKING ERD                                    │
└─────────────────────────────────────────────────────────────────────────────┘

┌─────────────────┐         ┌─────────────────┐         ┌─────────────────┐
│     users       │         │    accounts     │         │     pockets     │
├─────────────────┤         ├─────────────────┤         ├─────────────────┤
│ id         (PK) │         │ id         (PK) │◄────────│ id         (PK) │
│ phone_number    │◄────────│ user_id    (FK) │         │ account_id (FK) │
│ email           │         │ account_number  │         │ name            │
│ full_name       │         │ account_type    │         │ target_amount   │
│ nik             │         │ status          │         │ current_balance │
│ kyc_status      │         │ tier            │         │ target_date     │
│ created_at      │         │ created_at      │         │ is_locked       │
│ updated_at      │         │ updated_at      │         │ created_at      │
└─────────────────┘         └────────┬────────┘         └─────────────────┘
                                     │
                    ┌────────────────┼────────────────┐
                    │                │                │
                    ▼                ▼                ▼
         ┌─────────────────┐ ┌─────────────────┐ ┌─────────────────┐
         │   transactions  │ │  ledger_entries │ │  virtual_cards  │
         ├─────────────────┤ ├─────────────────┤ ├─────────────────┤
         │ id         (PK) │ │ id         (PK) │ │ id         (PK) │
         │ account_id (FK) │ │ account_id (FK) │ │ account_id (FK) │
         │ type            │ │ transaction_id  │ │ card_number     │
         │ amount          │ │ entry_type      │ │ cvv_encrypted   │
         │ currency        │ │ amount          │ │ expiry_date     │
         │ reference_id    │ │ balance_after   │ │ spending_limit  │
         │ status          │ │ created_at      │ │ is_active       │
         │ metadata        │ └─────────────────┘ │ created_at      │
         │ created_at      │                     └─────────────────┘
         └─────────────────┘
```

---

## 6. Security Architecture

### 6.1 Security Layers (C4 Deployment)

```mermaid
C4Deployment
  title PayU Security Architecture - Defense in Depth

  Deployment_Node(internet, "Internet", "External Network") {
    Container(client_app, "Client Applications", "Mobile App, Web Browser")
  }

  Deployment_Node(perimeter, "Edge Layer", "DNS + TLS + APIcast") {
    Container(dns, "Route 53", "Wildcard *.apps.fajjjar.my.id", "Apex + wildcard alias ke shared ingress NLB")
    Container(ingress, "Shared IngressController", "OpenShift Router", "TLS 1.3 termination, wildcard cert via cert-manager")
    Container(apicast, "3scale APIcast", "Nginx + Lua", "API key validation, rate plans, analytics")
  }

  Deployment_Node(network, "Network Security Layer", "OpenShift NetworkPolicy") {
    Container(np, "Default-deny + allow rules", "NetworkPolicy", "Per-namespace zero-trust; egress allow-all pola dev")
    Container(mtls, "Service Mesh mTLS", "Istio target OSSM 3.4, STRICT UAT+", "PeerAuthentication PERMISSIVE (dev) / STRICT (UAT+) — target, belum live di sandbox147")
  }

  Deployment_Node(platform, "Application Platform", "OpenShift 4.22+") {
    Deployment_Node(gateway_zone, "Gateway Zone") {
      Container(api_gateway, "Gateway Service", "Quarkus", "JWT validation, SNAP-BI, idempotency, rate limiting")
    }

    Deployment_Node(service_zone, "Service Zone") {
      Container(services, "Microservices", "Spring Boot/Quarkus/Python", "Business logic")
      ContainerDb(databases, "Databases", "CNPG PostgreSQL", "Encrypted data at rest")
    }

    Deployment_Node(infra_zone, "Infrastructure Zone") {
      Container(sso, "SSO (RHBK)", "Red Hat Build of Keycloak v26", "OAuth2/OIDC provider")
      Container(vault, "HashiCorp Vault", "Vault", "Secret management, auto-unseal AWS KMS")
    }
  }

  Deployment_Node(monitoring, "Security Monitoring", "Dedicated") {
    Container(rhacs, "RHACS", "Runtime security", "eBPF-based collector; Falco di-skip (RHCOS + RHACS cukup)")
    Container(siem, "Wazuh", "SIEM", "Security monitoring")
  }

  Rel(client_app, apicast, "HTTPS", "TLS 1.3")
  Rel(apicast, api_gateway, "Internal", "X-PayU-Partner-Id/Plan-Id/Request-Id headers")
  Rel(api_gateway, sso, "Validate token", "OIDC")
  Rel(api_gateway, services, "Routes to")
  Rel(services, vault, "Fetch secrets", "VSO (VaultStaticSecret)")
  Rel(services, databases, "Encrypted connection")
  Rel(services, rhacs, "Security events")
  Rel(rhacs, siem, "Forward logs")
```

### 6.2 Authentication Flow (C4 Dynamic)

```mermaid
C4Dynamic
  title Risk-Based Authentication Flow with MFA

  Person(user, "User")
  Container(mobile, "Mobile App", "React Native")
  Container(auth_svc, "Auth Service", "Spring Boot 4.1")
  Container(sso, "Red Hat SSO (Keycloak)", "RHBK v26")
  ContainerDb(cache, "Data Grid", "Hot Rod", "Token cache, rate limits")
  ContainerQueue(notification, "Notification Queue", "AMQ Broker", "OTP delivery")
  Container(notification_svc, "Notification Service", "Quarkus")
  ContainerDb(user_db, "User Database", "PostgreSQL", "Credentials, devices")

  Rel(user, mobile, "1. Enter phone + PIN")
  Rel(mobile, auth_svc, "2. POST /v1/auth/login", "HTTPS")
  Rel(auth_svc, cache, "3. Check rate limit")
  Rel(auth_svc, user_db, "4. Validate credentials")
  Rel(auth_svc, sso, "5. Request token", "OIDC")
  Rel(sso, auth_svc, "6. Return access token")
  Rel(auth_svc, notification, "7. Send OTP request")
  Rel(notification, notification_svc, "8. Deliver OTP")
  Rel(notification_svc, user, "9. SMS/Push OTP")
  Rel(user, mobile, "10. Enter OTP")
  Rel(mobile, auth_svc, "11. POST /v1/auth/verify", "HTTPS")
  Rel(auth_svc, cache, "12. Verify OTP")
  Rel(auth_svc, user_db, "13. Update last login")
  Rel(auth_svc, mobile, "14. Return JWT + Refresh token")
```

### 6.3 Transaction Security

| Control               | Implementation                      |
| --------------------- | ----------------------------------- |
| **Transaction PIN**   | 6-digit PIN, 3 attempts before lock |
| **Transaction Limit** | Daily/monthly limits per tier       |
| **Device Binding**    | Max 2 devices per account           |
| **Fraud Detection**   | ML model (velocity, geo, behavior)  |
| **3D Secure**         | For card transactions               |
| **Idempotency**       | UUID-based request deduplication    |

### 6.4 Encryption Standards

```yaml
# Encryption Configuration
encryption:
  at_rest:
    algorithm: AES-256-GCM
    key_management: AWS KMS

  in_transit:
    protocol: TLS 1.3
    cipher_suites:
      - TLS_AES_256_GCM_SHA384
      - TLS_CHACHA20_POLY1305_SHA256

  field_level:
    pii_fields:
      - nik
      - phone_number
      - email
    algorithm: AES-256-GCM
    key_rotation: 90 days
```

---

## 7. API Gateway & Service Mesh

### 7.1 API Gateway Architecture (C4 Component)

```mermaid
C4Component
  title API Gateway Internal Architecture

  Container(gateway, "API Gateway", "Quarkus Native (gateway-service)")

  Component(rate_limiter, "Rate Limiter", "RateLimitFilter (Hot Rod fixed-window TTL counters)", "Per-partner minute/hour/day counters with TTLs")
  Component(jwt_filter, "JWT Filter", "JwtValidationFilter", "Token validation and extraction")
  Component(router, "Route Registry", "RouteRegistry", "Dynamic request routing to services")
  Component(load_balancer, "Load Balancer", "ServiceDiscoveryClient", "Resolve service URL")
  Component(circuit_breaker, "Circuit Breaker", "Resilience4j", "Per-service failure handling")
  Component(idempotency, "Idempotency", "IdempotencyFilter", "Hot Rod-backed dedup (24h TTL)")

  ComponentDb(redis, "Data Grid", "Hot Rod", "Rate limit counters, token cache")

  Rel(gateway, rate_limiter, "Checks")
  Rel(rate_limiter, redis, "Reads/Writes")
  Rel(rate_limiter, jwt_filter, "Passes to")
  Rel(jwt_filter, router, "Passes to")
  Rel(router, load_balancer, "Queries")
  Rel(load_balancer, router, "Returns service URL")
  Rel(router, circuit_breaker, "Passes to")
  Rel(circuit_breaker, gateway, "Returns response or fallback")
```

### 7.2 Istio Service Mesh

> **Live bootstrap non-prod 2026-12-26 (sandbox2214)**: OCP 4.22.27; non-prod bootstrapped (`payu-dev` 32/32, `payu-sit`/`payu-uat` 33/33, `payu-preprod` 35/35 deployment Ready); Service Mesh 3.4 (Istio/CNI v1.30.5) Healthy dengan PeerAuthentication/AuthorizationPolicy per-env dan sidecar `istio-proxy`; 0 PayU ArgoCD Application/ApplicationSet; `payu` (prod) 0 workload; the sandbox147 errata below is historical. Tracker: `TODOS.md` `DEPLOY-ENV-001` / `PROD-READINESS`.

> **Status live sandbox147 (2026-12-18) — ERRATA**: klaim `LIVE di payu-dev (2026-10-21)` di section 7.2 (Sail Operator SM3, 24 meshed services, PeerAuthentication/STRICT di 4 env, Kiali/telemetry live) adalah snapshot cluster lama (`payu-drrpz`), **BUKAN status live sandbox147**. Live sandbox147 (OCP 4.22.25, read-only `oc`): tidak ada mesh PayU — 0 PeerAuthentication/AuthorizationPolicy di `payu-*`, 0 pod `payu-*` memakai sidecar `istio-proxy`, manifest `infrastructure/platform/mesh` belum di-apply; CRD Sail `sailoperator.io/v1` (`Istio`/`IstioCNI`) tidak terpasang. Cluster hanya punya SM2 CSV `servicemeshoperator.v2.6.7` + `kiali-operator.v2.33.3`, SMCP OpenDataHub `data-science-smcp` (`istio-system`, 5/5 ComponentsReady, Maistra 2.6.7), SMMR `default` member tunggal `redhat-ods-applications-auth-provider`, dan `PeerAuthentication default` STRICT di `istio-system`. Section 7.2 beserta diagram/ringkasan tech stack terkait tetap target normatif (ADR-0072/0073); gap dilacak di `GATEWAY_ARCH.md`/`TODOS.md`.
>
> **Status historis (2026-10-21)**: OpenShift Service Mesh **3.4** via **Sail Operator**
> (`servicemeshoperator3.v3.4.3`, CRD `sailoperator.io/v1`: `Istio` + `IstioCNI`, **bukan** CRD Maistra 2.x
> `ServiceMeshControlPlane`/`ServiceMeshMemberRoll`). Manifest control plane:
> `infrastructure/platform/mesh/base/` (namespace `istio-system` = mesh root + `istio-cni`, `IstioCNI` CR,
> `Istio` CR `spec.version: v1.30.5`); policy per env: `infrastructure/platform/mesh/overlays/<env>/`
> (`payu-dev`, `payu-sit`, `payu-uat`, `payu-preprod`, `payu`).
> Lihat [ADR-0072](../adr/0072-openshift-service-mesh-3-4-sail-operator-dev-rollout.md).
>
> - `payu-dev`: **24 service app-tier sudah di-mesh** (injection opt-in per deployment lewat label
>   `sidecar.istio.io/inject: "true"` di pod template), **PERMISSIVE** — NetworkPolicy tetap yang membawa
>   ingress/egress dev (egress allow-all, zero-trust ingress). Auto-mTLS Istio **tetap** menaikkan traffic
>   mesh-to-mesh ke **mutual TLS**: `connection_security_policy="mutual_tls"` pada `istio_requests_total`
>   (23 `mutual_tls` + 2 `none` dari sumber non-mesh: probe kubelet & OpenShift router).
> - **STRICT mTLS + `AuthorizationPolicy` dari `payu-uat` ke atas** (`payu-uat`, `payu-preprod`, `payu`);
>   `payu-sit` PERMISSIVE. Trafik eksternal **tetap** dilayani OpenShift router; Istio gateway tidak pernah
>   memiliki domain (lihat bullet berikutnya).
> - **Posture mTLS per env (live 2026-10-21)** — tiap `PeerAuthentication` **namespace-scoped**, **tanpa selector**,
>   dan **tidak ada** policy mesh-wide di root namespace `istio-system` (objek STRICT di root akan mengikat
>   namespace dev/sit/uat di cluster yang sama):
>   - `payu-dev` — **PERMISSIVE** (`permissive-mtls`) — `overlays/payu-dev/peer-authentication.yaml` — **di-apply**
>   - `payu-sit` — **PERMISSIVE** (`permissive-mtls`) — `overlays/payu-sit/peer-authentication.yaml` — **di-apply**
>   - `payu-uat` — **STRICT** (`strict-mtls`) — `overlays/payu-uat/peer-authentication.yaml` — **di-apply**
>   - `payu-preprod` — **STRICT** (`strict-mtls`) — `overlays/payu-preprod/peer-authentication.yaml` — **di-apply**
>   - `payu` (prod) — **STRICT** (`strict-mtls`) — `overlays/payu/peer-authentication.yaml` — **repo-only**, ikut
>     promosi prod (namespace `payu` ada di cluster tapi belum carries workload prod)
>
>   Bukti live: `oc get peerauthentication -A` = **tepat 4 objek** (nol di `istio-system`, nol di `payu`); dev
>   terbukti tak terganggu (`connection_security_policy="mutual_tls"` 134/489 di sidecar `account-service`, istiod
>   Healthy, `./scripts/verify-overlay-drift.sh payu-dev` -> `OK: no overlay drift in payu-dev`, 0 pod non-Running,
>   namespace sit/uat tanpa event warning).
> - **Kiali console + telemetry mesh (live 2026-10-21)**: console = CR `Kiali` `payu-kiali` **dan** CR `OSSMConsole`
>   `payu-ossmconsole` (keduanya `kiali.io/v1alpha1`, ns `istio-system`; CR `OSSMConsole` tidak punya field
>   auth/Prometheus/namespace, jadi dua-duanya wajib), scope `payu-dev` (`cluster_wide_access: false` +
>   `discovery_selectors`), auth `openshift`, Prometheus `https://thanos-querier.openshift-monitoring.svc:9091`,
>   Route `kiali` -> `kiali-istio-system.apps.payu.ocp.fajjjar.my.id`. Scrape Envoy lewat **cluster Prometheus**
>   (`openshift-monitoring/k8s`) lewat ServiceMonitor `payu-mesh-sidecars` + `payu-mesh-istiod` di
>   `infrastructure/platform/mesh/telemetry/` (namespace `payu-mesh-telemetry`, label
>   `openshift.io/cluster-monitoring: "true"`). Service graph Kiali: **0 node / 0 edge** -> **31 node / 70 edge**;
>   `count(istio_requests_total)` = 72, `count(istio_requests_total{connection_security_policy="mutual_tls"})` = 25,
>   25 scrape target up.
> - **Ingress dev di shared domain (live 2026-10-21)**: `apps.fajjjar.my.id` dimiliki **satu tier** — OpenShift
>   IngressController `shared-ingress` (TLS `shared-ingress-cert`, wildcard `*.apps.fajjjar.my.id`) di depan AWS
>   NLB. Istio gateway **tidak memiliki domain**: dia **backend** di belakang router, Service `ClusterIP`
>   (`networking.istio.io/service-type=ClusterIP`, tanpa NLB kedua), namespace `payu-mesh-gateway`
>   (label `payu.fajjjar.my.id/ingress: shared`). Jalur: `https://api-dev.apps.fajjjar.my.id/api/v1/*` (TLS edge di
>   router) → Istio gateway (Gateway API `HTTPRoute`, mTLS) → `gateway-service:8080`. `payu-dev` & `istio-system`
>   **tidak** diberi label shared, jadi Route web-app/analytics tetap di router default. Lihat
>   [ADR-0073](../adr/0073-istio-ingress-gateway-and-shared-domain-ownership.md).
> - `DestinationRule` circuit breaker untuk `*.payu.svc.cluster.local` (lihat YAML di bawah) kini **legacy asset**:
>   tidak lagi dirujuk `base/kustomization.yaml` dan belum di-apply; harus di-rework untuk OSSM 3.4.

```yaml
# infrastructure/platform/mesh/overlays/payu-dev/peer-authentication.yaml — nyata, sudah di-apply di payu-dev
apiVersion: security.istio.io/v1beta1
kind: PeerAuthentication
metadata:
  name: permissive-mtls
  namespace: payu-dev
spec:
  mtls:
    mode: PERMISSIVE
```

```yaml
# infrastructure/platform/mesh/base/destination-rules.yaml — LEGACY (Maistra-era), BELUM di-apply.
# Tidak dirujuk base/kustomization.yaml; tampil sebagai kontrak target, bukan state live.
apiVersion: networking.istio.io/v1alpha3
kind: DestinationRule
metadata:
  name: circuit-breaker
  namespace: payu
spec:
  host: "*.payu.svc.cluster.local"
  trafficPolicy:
    connectionPool:
      tcp:
        maxConnections: 100
      http:
        h2UpgradePolicy: UPGRADE
        http1MaxPendingRequests: 100
        http2MaxRequests: 1000
    outlierDetection:
      consecutive5xxErrors: 5
      interval: 30s
      baseEjectionTime: 30s
      maxEjectionPercent: 50
```

### 7.3 Red Hat 3scale API Management (Tier 1 Partner Gateway)

> **Live bootstrap non-prod 2026-12-26 (sandbox2214)**: non-prod namespaces/operator PayU bootstrapped (OCP 4.22.27); APIManager 3scale tetap undeployed dan `DEPLOY-010` remains open; the sandbox147 errata below is historical.

> **Status live sandbox147 (2026-12-18) — ERRATA**: klaim `ACTIVE & ENFORCED` / public endpoint APIcast / dev exception di §7.3 adalah snapshot cluster lama atau target arsitektur, **BUKAN status live sandbox147**. Live sandbox147 (OCP 4.22.25, read-only `oc`): namespace `payu-api-management` hanya berisi operator 3scale (`threescale-operator-controller-manager-v2`), tidak ada APIManager yang di-apply (`No resources found`), tidak ada route 3scale, dan namespace `3scale` tidak ada (NotFound); APIManager tetap ter-gate `DEPLOY-010` (external backing-store/Vault secrets). Manifest `infrastructure/platform/api-management/3scale/apimanager.yaml` tetap ada di repo dan aturan target prod (APIcast-only, bukan mesh gateway) tetap normatif (lihat §7.3.7 caveat dan `docs/roadmap/GATEWAY_ARCH.md` live-drift section).
>
> **Status historis/target**: **ACTIVE & ENFORCED**. The public OpenShift `Route` for `gateway-service` has been removed to eliminate backdoor bypasses of API keys, rate limits, and analytics. All public ingress (such as `/v1/partner/*` and `/api/v1/*`) is routed exclusively through 3scale APIcast, which forwards requests internally to `gateway-service`.
>
> **Dev exception (2026-10-21, `payu-dev` only)**: 3scale **tidak** ter-deploy di `payu-dev`, jadi dev punya satu
> jalur publik di shared domain `https://api-dev.apps.fajjjar.my.id/api/v1/*` → OpenShift shared router (TLS edge)
> → Istio gateway (`payu-mesh-gateway`, Gateway API `HTTPRoute`) → `gateway-service:8080`. Jalur ini **bypass
> APIcast** (tanpa API key per-partner, rate plan, dan analytics 3scale) — **dev-only exception**, bukan preseden.
> **Aturan prod tidak berubah**: seluruh ingress publik tetap lewat APIcast; mesh gateway **bukan** edge publik prod.
> Lihat [ADR-0073](../adr/0073-istio-ingress-gateway-and-shared-domain-ownership.md).

#### 7.3.1 2-Tier Partner Gateway Architecture

PayU operates as a payment gateway serving multiple external partners (TokoBapak, Nobar, Dolan, Sinau, Maca). Partners consume PayU APIs for escrow, settlement, and payment processing. As the partner count grows, a dedicated API management layer sits **in front** of the PayU gateway-service in a 2-tier architecture:

```text
┌─────────────────────────────────────────────────────────────┐
│  Partner Apps (TokoBapak, Nobar, Dolan, Sinau, Maca)       │
└──────────────────────────┬──────────────────────────────────┘
                           │ HTTPS (APIcast public endpoint)
                           ▼
┌─────────────────────────────────────────────────────────────┐
│  Tier 1: Red Hat 3scale API Management                     │
│  ┌─────────────┐ ┌──────────────┐ ┌───────────────────────┐│
│  │ Developer   │ │ Rate Plans   │ │ APIcast Gateway       ││
│  │ Portal      │ │ & Quotas     │ │ (Nginx + Lua)         ││
│  │ (API Keys)  │ │ (per partner)│ │                       ││
│  └─────────────┘ └──────────────┘ └───────────────────────┘│
│  ┌──────────────────────┐ ┌───────────────────────────────┐ │
│  │ Analytics & Metering │ │ API Lifecycle Mgmt           │ │
│  │ (Usage, SLA, billing)│ │ (versioning, deprecation)   │ │
│  └──────────────────────┘ └───────────────────────────────┘ │
└──────────────────────────┬──────────────────────────────────┘
                           │ Internal (mTLS, Istio sidecar)
                           │ Headers: X-PayU-Partner-Id
                           │         X-PayU-Plan-Id
                           │         X-PayU-Request-Id
                           ▼
┌─────────────────────────────────────────────────────────────┐
│  Tier 2: PayU Gateway Service (Quarkus, gateway-service)    │
│  ┌─────────────┐ ┌──────────────┐ ┌───────────────────────┐│
│  │ SNAP-BI      │ │ HMAC Signing │ │ Idempotency            ││
│  │ Compliance   │ │ & JWT Auth   │ │ & Circuit Breaker      ││
│  └─────────────┘ └──────────────┘ └───────────────────────┘│
└──────────────────────────┬──────────────────────────────────┘
                           │ mTLS via Istio
                           ▼
                  Backend Services
                  (account, transaction, wallet, …)
```

#### 7.3.2 Tier Responsibility Split

| Concern                          | Tier 1 (3scale)                | Tier 2 (gateway-service)          |
| -------------------------------- | ------------------------------- | --------------------------------- |
| **Public endpoint**              | ✅ `api-payu-apicast-production.apps.fajjjar.my.id` | Internal only |
| **API key provisioning**         | ✅ Developer Portal, self-service | N/A |
| **Per-partner rate limits**      | ✅ Rate Plans (e.g., 1000 req/min for TokoBapak) | Per-IP / per-user (defense in depth) |
| **Usage analytics**              | ✅ Per-partner dashboards | Internal observability |
| **API versioning & deprecation** | ✅ 3scale API lifecycle | N/A |
| **SNAP-BI compliance**           | N/A                             | ✅ SNAP-BI headers + body validation |
| **HMAC request signing**         | N/A                             | ✅ Partner HMAC validation |
| **JWT auth (Keycloak)**          | N/A                             | ✅ OAuth2 Resource Server |
| **Idempotency keys**             | N/A                             | ✅ Hot Rod-backed dedup (24h TTL) |
| **mTLS to backend**              | N/A                             | ✅ Istio STRICT mode |

#### 7.3.3 Header Forwarding Contract

APIcast forwards partner context to the PayU gateway-service via 3 custom headers. The gateway-service reads them and applies per-partner logic (e.g., wallet daily limit, fraud thresholds):

| Header                  | Source              | Purpose                                            |
| ----------------------- | ------------------- | -------------------------------------------------- |
| `X-PayU-Partner-Id`     | 3scale application ID | Partner identification (e.g., `tokobapak`) |
| `X-PayU-Plan-Id`        | 3scale rate plan     | Tier (e.g., `premium`, `standard`)              |
| `X-PayU-Request-Id`    | APIcast-generated    | Distributed tracing ID (also stored in Loki)   |
| `X-RateLimit-Limit`     | APIcast              | Quota hint for client-side throttling            |
| `X-RateLimit-Remaining` | APIcast              | Remaining quota in current window                 |

#### 7.3.4 3scale Components (to deploy)

| Component                | Operator / CRD                     | Purpose                                  |
| ------------------------ | ---------------------------------- | ---------------------------------------- |
| **APIManager**           | `apps.3scale.net/v1alpha1`         | Main 3scale system (API + UI + backend) |
| **APIcast**              | `apps.3scale.net/v1alpha1`         | API gateway (Lua/Nginx-based)            |
| **Backend Listener**     | Deployment + Redis                 | Authrep (3scale ↔ gateway bridge)      |
| **Backend Worker**       | Deployment + Sidekiq               | Async analytics + billing               |
| **Developer Portal**     | 3scale built-in                     | Partner-facing API key onboarding       |
| **System App**           | 3scale built-in                     | Admin / provider key management         |

Manifests ready at `infrastructure/platform/api-management/3scale/`:

- `operator-install.yaml` — 3scale Operator Subscription pinned to `threescale-2.16`
- `apimanager.yaml` — APIManager CR (system + wildcard cluster domain)
- `payu-capabilities.yaml` — Backend capability (account, transaction, wallet URLs)
- `apicast-policy.yaml` — Custom APIcast policy for PayU header forwarding
- `3scale-network-policy.yaml` — NetworkPolicy for 3scale system
- `secrets-3scale.example.yaml` — Example secret shape only; real secrets stay outside Git/Vault-managed
- `system-storage-pvc.yaml` — APIManager system file-storage PVC

#### 7.3.5 3scale Deployment Prerequisites

1. **License**: Red Hat 3scale license secret in `payu-api-management` namespace (not committed)
2. **Wildcard DNS**: `*.apps.fajjjar.my.id` → shared ingress NLB
3. **Database**: 3scale requires its own PostgreSQL (separate from PayU's `payu-postgres-0`)
4. **Backend Redis**: dedicated (bukan `payu-cache`)'s `payu-cache` (or dedicated) for Backend Listener storage
5. **Tenant secrets**: `system-seed`, `backend-redis`, `backend-listener-secret`, `backend-worker-secret`

#### 7.3.6 Application Registration (post-deploy)

For each partner (e.g., TokoBapak), register an Application in 3scale Developer Portal:

```bash
# Create Application via 3scale Admin API
APICAST_ACCESS_TOKEN=$(oc get secret system-seed -n payu-api-management -o jsonpath='{.data.ACCESS_TOKEN}' | base64 -d)
curl -X POST "https://payu-admin.apps.fajjjar.my.id/admin/api/services/{service_id}/applications.json" \
  -H "Authorization: Bearer ${APICAST_ACCESS_TOKEN}" \
  -d "access_token=${USER_KEY}&application_id=tokobapak&plan_id=premium"
```

Application receives a `user_key` (or OAuth client_credentials). Partner includes this in `Authorization: Bearer` header on every API call. APIcast validates the key against the rate plan, attaches `X-PayU-*` headers, and forwards to the PayU gateway-service.

#### 7.3.7 E2E Verification (cards CRUD via APIcast)

Verified end-to-end via 3scale APIcast on Jun 15 (READY-022, iter 9):

```
T1 CREATE: HTTP 201 (card 6c70e974-...)
T2 READ:   HTTP 200 (status=ACTIVE)
T3 FREEZE: HTTP 200
T4 UNFREEZE: HTTP 200
T5 VERIFY: HTTP 200 (status=ACTIVE post-unfreeze)
```

Full chain proven: APIcast (user_key) → backend authrep (provider_key) → gateway-service → wallet-service → Postgres.

> **Caveat**: As of Jun 2026, 3scale is **not yet deployed** to `payu-dev` (namespace does not exist). The above verification was a pilot run from a previous environment. Current `payu-dev` has APIcast stubs ready but not applied. See [READY-074](../roadmap/TODOS.md) for re-registration steps.

---

## 8. Infrastructure & DevOps

### 8.1 Kubernetes Architecture (C4 Deployment)

```mermaid
C4Deployment
  title PayU on OpenShift 4.22+ - Deployment

  Deployment_Node(aws_region, "AWS Region: ap-southeast-1", "OpenShift cluster, 3 AZ (3 control-plane + 5 workers)") {

    Deployment_Node(platform_ns, "Platform Namespaces", "openshift-operators, payu-cicd, payu-sso, payu-api-management") {
      ContainerQueue(kafka_cluster, "AMQ Streams", "Kafka (payu-kafka)")
      ContainerDb(data_grid, "Data Grid", "Hot Rod (payu-cache, port 11222)")
      Container(amq, "AMQ Broker", "CORE/AMQP/STOMP :61616")
      Container(sso_cluster, "Red Hat SSO", "RHBK v26 (payu-keycloak, payu-sso)")
      Container(vault, "Vault", "Raft 3/3 + AWS KMS auto-unseal")
      Container(gitops, "GitOps", "ArgoCD ApplicationSets (automated sync, prune, self-heal)")
      Container(tekton, "CI/CD", "Tekton Pipelines (payu-cicd)")
      Container(monitoring, "Monitoring", "Prometheus + Grafana + LokiStack + Jaeger")
    }

    Deployment_Node(app_ns, "Application Namespaces", "payu-dev, payu-sit, payu-uat, payu-preprod, payu") {
      Container(workloads, "Microservices", "Spring Boot 4.1 / Quarkus / Python (immutable digest images)")
      ContainerDb(cnpg, "CNPG PostgreSQL", "payu-database, 3 instances, walStorage, Barman Cloud backup (S3)")
    }

    Deployment_Node(edge, "Edge", "Shared IngressController + 3scale APIcast") {
      Container(apicast, "APIcast", "Public partner edge (api-payu-apicast-*.apps.fajjjar.my.id)", "user_key auth, rate plans")
      Container(ingress, "Shared Ingress", "wildcard *.apps.fajjjar.my.id, cert-manager TLS")
    }
  }

  Rel(apicast, workloads, "Internal routing", "X-PayU-* headers")
  Rel(workloads, cnpg, "ReadWrite")
  Rel(workloads, kafka_cluster, "Events via outbox")
  Rel(workloads, data_grid, "Hot Rod cache / REST v2 (Python)")
  Rel(workloads, vault, "Secrets via VSO")
  Rel(workloads, gitops, "GitOps reconciled")
  Rel(tekton, gitops, "Promote digest, write-back")
  Rel(ingress, apicast, "HTTPS")
```

### 8.2 Manifest Structure (Kustomize + Overlays)

Deployment memakai Kustomize dengan base + environment overlays (bukan Helm):

```text
infrastructure/
├── foundation/
│   ├── namespaces/                 # payu-dev, payu-sit, payu-uat, payu-preprod, payu, payu-cicd
│   └── cluster-operators/          # CNPG, Data Grid, AMQ Streams, RHBK, 3scale, GitOps, Pipelines, VSO
├── platform/
│   ├── data/base/                  # CNPG cluster, Data Grid, Kafka, outbox bootstrap
│   ├── data/overlays/<env>/        # Per-environment sizing/security
│   ├── messaging/overlays/<env>/
│   ├── identity/overlays/<env>/    # RHBK Keycloak
│   ├── api-management/             # 3scale (operator shell + gated APIManager)
│   ├── security/                   # cert-manager, vault, chaos (litmus/kraken), rhtas
│   └── cicd/                       # argocd, tekton
└── workloads/
    ├── base/                       # Deployment/Service/HPA template
    └── overlays/<env>/             # payu-dev, payu-sit, payu-uat, payu-preprod, payu-prod
```

Apply selalu via overlay environment; image digests immutable (promote by digest, bukan tag).

### 8.3 CI/CD Pipeline

> **Amendment (Mar 2026)**: CI/CD uses **Tekton Pipelines** + **ArgoCD GitOps**, not GitHub Actions.
> Manifests di `infrastructure/platform/cicd/tekton/` dan `infrastructure/platform/cicd/argocd/`.

Pipeline promotion (`payu-deploy-gitops-pipeline`, namespace `payu-cicd`) mengalir
melalui gate per environment: SIT (ZAP → Schemathesis → LitmusChaos → k6),
UAT (Schemathesis → k6 → QA/PO), preprod (Kraken + Cerberus), prod (Argo
Rollouts + approval). Test pipeline (`payu-test-pipeline`) menjalankan fetch,
unit, architecture (ArchUnit), dan integration dengan fail-closed security
gates (Trivy, Grype, Semgrep, ZAP, Schemathesis).

---

## 9. Monitoring & Observability

### 9.1 Observability Stack

```text
┌─────────────────────────────────────────────────────────────────────────────┐
│ OBSERVABILITY ARCHITECTURE │
└─────────────────────────────────────────────────────────────────────────────┘

                    ┌────────────────────────────────────┐
                    │            Grafana                 │
                    │    (Unified Dashboard)             │
                    └───────────────┬────────────────────┘
                                    │
           ┌────────────────────────┼────────────────────────┐
           │                        │                        │
           ▼                        ▼                        ▼

┌─────────────────────┐ ┌─────────────────────┐ ┌─────────────────────┐
│ Prometheus │ │ LokiStack │ │ Jaeger │
│ (Metrics) │ │ (Logs via Grafana) │ │ (Traces) │
└──────────┬──────────┘ └──────────┬──────────┘ └──────────┬──────────┘
│ │ │
│ │ │
└────────────────────────┼────────────────────────┘
│
┌───────────────▼───────────────┐
│ Service Mesh │
│ (Istio + Envoy Proxy) │
└───────────────────────────────┘

```

### 9.2 Key Metrics & SLIs

| Metric            | SLI                                  | SLO        |
| ----------------- | ------------------------------------ | ---------- |
| **Availability**  | Successful requests / Total requests | 99.95%     |
| **Latency (p99)** | Request duration at 99th percentile  | < 500ms    |
| **Error Rate**    | 5xx errors / Total requests          | < 0.1%     |
| **Throughput**    | Transactions per second              | > 1000 TPS |

### 9.3 Alerting Rules

```yaml
# Prometheus Alerting Rules
groups:
  - name: payu-critical
    rules:
      - alert: HighErrorRate
        expr: |
          sum(rate(http_requests_total{status=~"5.."}[5m])) /
          sum(rate(http_requests_total[5m])) > 0.01
        for: 2m
        labels:
          severity: critical
        annotations:
          summary: "High error rate detected"

      - alert: TransactionLatencyHigh
        expr: |
          histogram_quantile(0.99,
            rate(transaction_duration_seconds_bucket[5m])) > 3
        for: 5m
        labels:
          severity: warning
        annotations:
          summary: "Transaction latency p99 > 3s"

      - alert: KafkaConsumerLag
        expr: kafka_consumer_lag > 10000
        for: 5m
        labels:
          severity: warning
        annotations:
          summary: "Kafka consumer lag high"
```

---

## 10. TokoBapak Integration

### 10.1 Integration Architecture (C4 Context)

```mermaid
C4Context
  title PayU ↔ TokoBapak Partner Integration

  System_Boundary(tokobapak_boundary, "TokoBapak E-commerce Platform") {
    System(tokobapak_web, "TokoBapak Web", "Customer-facing e-commerce website")
    System(tokobapak_api, "TokoBapak API", "Internal backend services")
    System(tokobapak_payment, "Payment Service", "Spring Boot payment processing")
  }

  System_Boundary(payu_boundary, "PayU Digital Banking") {
    Container(partner_api, "Partner API", "REST API", "External payment gateway")
    Container(transaction_svc, "Transaction Service", "Spring Boot 4.1", "Payment processing")
    ContainerQueue(webhook_queue, "Webhook Queue", "AMQ Broker", "Async callbacks")
    ContainerDb(transactions_db, "Transactions DB", "PostgreSQL", "Payment records")
  }

  System_Ext(kyc_service, "KYC Service", "Customer verification")

  Person(customer, "E-commerce Customer")

  Rel(customer, tokobapak_web, "Browses & shops")
  Rel(tokobapak_web, tokobapak_api, "Places order")
  Rel(tokobapak_api, tokobapak_payment, "Requests payment")
  Rel(tokobapak_payment, partner_api, "POST /v1/partner/payments", "HTTPS + JWT")
  Rel(partner_api, transaction_svc, "Routes payment request")
  Rel(transaction_svc, transactions_db, "Store payment")
  Rel(transaction_svc, webhook_queue, "Publish callback")
  Rel(webhook_queue, tokobapak_payment, "Webhook callback", "HTTPS + Signature")
  Rel(tokobapak_payment, tokobapak_api, "Update order status")
  Rel(tokobapak_api, tokobapak_web, "Notify customer")
```

### 10.2 API Specification

#### Authentication

```http
POST /v1/partner/auth/token
Content-Type: application/json

{
  "client_id": "tokobapak_merchant_id",
  "client_secret": "xxxxx",
  "grant_type": "client_credentials"
}

Response:
{
  "access_token": "eyJhbGciOiJSUzI1NiIs...",
  "token_type": "Bearer",
  "expires_in": 3600
}
```

#### Create Payment

```http
POST /v1/partner/payments
Authorization: Bearer {access_token}
X-Idempotency-Key: {unique_request_id}
Content-Type: application/json

{
  "merchant_reference": "TOKOBAPAK-ORD-12345",
  "amount": {
    "value": 150000,
    "currency": "IDR"
  },
  "customer": {
    "external_id": "user_12345",
    "phone": "+6281234567890",
    "email": "customer@email.com"
  },
  "payment_method": "PAYU_BALANCE",
  "description": "Payment for Order #12345",
  "callback_url": "https://api.tokobapak.id/webhooks/payu",
  "redirect_url": "https://tokobapak.id/orders/12345/status",
  "metadata": {
    "order_id": "12345",
    "items": ["Product A", "Product B"]
  }
}

Response:
{
  "payment_id": "pay_abc123xyz",
  "status": "PENDING",
  "payment_url": "https://pay.payu.fajjjar.my.id/checkout/pay_abc123xyz",
  "expires_at": "2026-01-18T21:00:00Z"
}
```

#### Payment Callback (Webhook)

```http
POST https://api.tokobapak.id/webhooks/payu
X-Payu-Signature: sha256=xxxxx
Content-Type: application/json

{
  "event_type": "payment.completed",
  "payment_id": "pay_abc123xyz",
  "merchant_reference": "TOKOBAPAK-ORD-12345",
  "status": "COMPLETED",
  "amount": {
    "value": 150000,
    "currency": "IDR"
  },
  "paid_at": "2026-01-18T20:15:30Z",
  "transaction_id": "txn_xyz789"
}
```

### 10.3 Client Integration Guide (TokoBapak)

Contoh implementasi client (Java integration + SDK usage) dipindah ke
[frontend/developer-docs/TOKOBAPAK_INTEGRATION.md](../../frontend/developer-docs/TOKOBAPAK_INTEGRATION.md).
Section ini berisi pola `PayuClient`, webhook handler dengan verifikasi
`X-Payu-Signature`, dan target SDK `payu-java-sdk` (belum dipublikasikan).

---

## 11. Frontend Architecture

### 11.1 Frontend Architecture (C4 Container)

```mermaid
C4Container
  title PayU Frontend Architecture - Multi-Platform

  Person(customer, "Bank Customer")
  Person(admin, "Bank Administrator")
  Person(partner_dev, "Partner Developer")

  System_Boundary(frontend_apps, "Frontend Applications") {
    Container(mobile_app, "Mobile App", "Expo (React Native)", "iOS/Android customer app")
    Container(web_app, "Web App", "Next.js 16 + Tailwind CSS 4", "Customer web portal")
    Container(admin_dashboard, "Admin Dashboard", "Next.js 16 + shadcn/ui", "Internal admin UI")
    Container(developer_docs, "Developer Portal", "Next.js 16 + shadcn/ui", "API documentation & sandbox")
  }

  System_Boundary(shared_layer, "Shared Frontend Layer") {
    Container(api_client, "API Client", "TanStack Query (React Query)", "Data fetching, caching")
    Container(state_store, "State Store", "Zustand", "Global state management")
    Container(auth_store, "Auth Store", "Zustand + TanStack", "Authentication state")
    Container(types, "Type Definitions", "TypeScript", "Shared types & interfaces")
    Container(validation, "Validation", "Zod", "Schema validation")
  }

  System_Boundary(backend, "Backend Services") {
    Container(api_gateway, "API Gateway", "Quarkus (gateway-service)", "Rate limiting, routing")
    Container(account_svc, "Account Service", "Spring Boot 4.1", "User accounts")
    Container(transaction_svc, "Transaction Service", "Spring Boot 4.1", "Transactions")
    Container(partner_svc, "Partner Service", "Spring Boot 4.1", "Partner integration")
  }

  Rel(customer, mobile_app, "Uses")
  Rel(customer, web_app, "Uses")
  Rel(admin, admin_dashboard, "Uses")
  Rel(partner_dev, developer_docs, "Uses")

  Rel(mobile_app, api_client, "Imports")
  Rel(web_app, api_client, "Imports")
  Rel(admin_dashboard, api_client, "Imports")

  Rel(api_client, state_store, "Updates")
  Rel(api_client, auth_store, "Stores tokens")

  Rel(api_client, api_gateway, "HTTPS", "JWT authentication")
  Rel(api_gateway, account_svc, "Routes to")
  Rel(api_gateway, transaction_svc, "Routes to")
  Rel(api_gateway, partner_svc, "Routes to")
```

### 11.2 Technology Stack

| Platform             | Technology                          | Purpose          | Directory                  |
| -------------------- | ----------------------------------- | ---------------- | -------------------------- |
| **Web App**          | Next.js 16 + Tailwind CSS 4         | Customer portal  | `frontend/web-app/`        |
| **Developer Portal** | Next.js 16 + shadcn/ui              | Partner API docs | `frontend/developer-docs/` |
| **Mobile App**       | Expo (React Native)                 | iOS/Android/Web  | `frontend/mobile/`         |
| **Shared**           | TypeScript, Zustand, TanStack Query | Cross-platform   | -                          |

> **Note:** Admin Dashboard functionality is provided by `backoffice-service` backend with a separate admin UI.

### 11.3 Mobile Development Workflow

```text
Directory: frontend/mobile/ (React Native Expo)

Daily Development (95% of time):
┌─────────────────────────────────────────┐
│ 1. Expo Web (Browser)                   │
│    $ cd frontend/mobile && bun run web  │
│    → Opens http://localhost:8081        │
│    → Instant preview, hot reload        │
│                                         │
│ 2. Expo Go (Real Android Phone)         │
│    $ cd frontend/mobile && bun run start│
│    → Scan QR code with Expo Go app      │
│    → Test on real device                │
└─────────────────────────────────────────┘

Testing Native Features (5% of time):
┌─────────────────────────────────────────┐
│ 3. Android Studio Emulator              │
│    $ cd frontend/mobile && bun run android│
│    → Camera, biometrics, etc.           │
│                                         │
│ 4. EAS Build (Production-like)          │
│    $ eas build --platform android       │
│    → Download APK, install on device    │
└─────────────────────────────────────────┘
```

---

## 12. Disaster Recovery & High Availability

### 12.1 Multi-AZ Deployment

| Component    | Realita saat ini (lab/prod-target)                          |
| ------------ | ----------------------------------------------------------- |
| Cluster      | OCP 4.22+, 8 nodes (3 control-plane + 5 workers) tersebar 3 AZ |
| PostgreSQL   | CNPG `payu-database` 3 instance (primary + 2 replica), `walStorage` WAL, Barman Cloud backup (S3-compatible) |
| Vault        | Raft 3/3 + AWS KMS auto-unseal, snapshot S3 tiap 6 jam      |
| Data Grid    | `payu-cache` operator-managed, `WellFormed`                 |
| Kafka        | AMQ Streams `payu-kafka`, topics + `.dlq` declared          |
| Storage      | EBS gp3 (RWO) per instance; EFS CSI (RWX) untuk 3scale system |
| DR gate      | `PROD-READINESS` open — Rollouts, storage, Vault HA/DR, approvals belum terbukti |

### 12.2 Recovery Objectives

| Metric                             | Target                           |
| ---------------------------------- | -------------------------------- |
| **RTO** (Recovery Time Objective)  | < 15 minutes                     |
| **RPO** (Recovery Point Objective) | < 1 minute                       |
| **Backup Frequency**               | Continuous + Daily snapshots     |
| **Backup Retention**               | 30 days (7 years for compliance) |

### 12.3 Backup Strategy

| Data Type   | Backup Method                  | Frequency  | Retention        |
| ----------- | ------------------------------ | ---------- | ---------------- |
| PostgreSQL  | CNPG Barman Cloud (S3-compatible) | WAL archiving | 7 days (lab) |
| PostgreSQL  | CNPG scheduled backups         | Daily      | 1 year           |
| Data Grid   | Cluster backup                 | Daily      | 7 days           |
| Kafka       | Log retention                  | Continuous | 7 days           |
| Vault       | Raft snapshot ke AWS S3 (KMS-SSE) | Tiap 6 jam | 30 days      |

---

## 13. External Service Simulators

> For lab/development environment, external banking integrations use simulators.

### 13.1 BI-FAST Simulator (8080)

```text
bi-fast-simulator (Quarkus)
├── POST /api/v1/inquiry                      → Account inquiry (name, bank)
├── POST /api/v1/transfer                     → Initiate transfer
├── GET  /api/v1/status/{referenceNumber}     → Check transfer status
├── GET  /api/v1/pacs002/{referenceNumber}    → Get PACS.002 status payload
└── GET  /api/v1/health                       → Health check

Features:
• Configurable network latency (50-500ms)
• Random failure simulation (5% default)
• Test bank accounts database
• Outbound webhook callback posting
```

**Test Bank Accounts:**

| Bank Code | Account Number | Name         | Status  |
| --------- | -------------- | ------------ | ------- |
| BCA       | 1234567890     | JOHN DOE     | Active  |
| BRI       | 0987654321     | JANE DOE     | Active  |
| MANDIRI   | 1111222233     | TEST BLOCKED | Blocked |
| BNI       | 9999888877     | TEST TIMEOUT | Timeout |

### 13.2 Dukcapil Simulator (8080)

```text
dukcapil-simulator (Quarkus)
├── POST /api/v1/verify           → NIK verification
├── POST /api/v1/match-photo      → Face matching (KTP vs Selfie)
├── GET  /api/v1/nik/{nik}        → Get citizen data
└── GET  /api/v1/health           → Health check

Features:
• Test NIK database (valid/invalid)
• Configurable match scores (0-100%)
• Various error scenarios
• Photo similarity simulation
```

**Test NIK Database:**

| NIK              | Name         | Status  | Match Score |
| ---------------- | ------------ | ------- | ----------- |
| 3201234567890001 | JOHN DOE     | Valid   | 95%         |
| 3201234567890002 | JANE DOE     | Valid   | 88%         |
| 3201234567890003 | BLOCKED USER | Blocked | N/A         |
| 3299999999999999 | INVALID NIK TEST | Invalid | N/A         |
| 3201234567890007 | DECEASED PERSON  | Deceased | N/A         |

### 13.3 QRIS Simulator (8080)

```text
qris-simulator (Quarkus)
├── POST /api/v1/generate         → Generate QR code
├── POST /api/v1/pay              → Simulate payment
├── GET  /api/v1/status/{qrId}    → Check payment status
└── GET  /api/v1/health           → Health check

Features:
• QR code generation (PNG/Base64)
• Payment simulation with configurable delay
• Expiry handling (5 min default)
• Multiple merchant simulation
```

### 13.4 Biller Simulator (8080)

```text
biller-simulator (Quarkus)
├── POST /api/v1/biller/inquiry               → Bill inquiry (PLN/PDAM)
├── POST /api/v1/biller/pay                   → Execute bill payment
├── GET  /api/v1/biller/status/{referenceNumber} → Check payment status
└── GET  /api/v1/biller/health                → Health check

Features:
• Support for PLN, PDAM, Telco, and E-wallet
• Mock responses for various biller scenarios
• Transaction history and reconciliation simulator
```

### 13.5 VA Simulator (8080)

```text
va-simulator (Quarkus)
├── POST /api/v1/va/register      → Register virtual account
├── POST /api/v1/va/inquiry       → Inquire VA status
├── POST /api/v1/va/pay           → Simulate VA payment
├── GET  /api/v1/va/{vaNumber}    → Get VA details
└── GET  /api/v1/health           → Health check

Features:
• Dynamic VA generation
• Payment lifecycle simulation
• Real-time status updates
```

---

## 14. Lab Configuration & Decisions

### 14.1 Environment Strategy

```text
┌─────────────────────────────────────────────────────────────────────────────┐
│                    5 ENVIRONMENT STRATEGY (Banking Standard)                 │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                              │
│   DEV ────► SIT ────► UAT ────► PREPROD ────► PROD                          │
│                                                                              │
│   ┌─────┐   ┌─────┐   ┌─────┐   ┌─────────┐   ┌─────────┐                  │
│   │ DEV │   │ SIT │   │ UAT │   │ PREPROD │   │  PROD   │                  │
│   └──┬──┘   └──┬──┘   └──┬──┘   └────┬────┘   └────┬────┘                  │
│      │         │         │           │             │                        │
│      ▼         ▼         ▼           ▼             ▼                        │
│   Fake      Synthetic  Anonymized  Prod-like    Real                        │
│   Data      Data       Real-like   Volume       Data                        │
│                                                                              │
│   Smallest   Small     Medium     SAME AS      Full                         │
│   Infra      Infra     Infra      PROD         Scale                        │
└─────────────────────────────────────────────────────────────────────────────┘
```

| Environment | Purpose              | Data         | OpenShift Namespace |
| ----------- | -------------------- | ------------ | ------------------- |
| **DEV**     | Daily development    | Fake/minimal | `payu-dev`          |
| **SIT**     | Integration testing  | Synthetic    | `payu-sit`          |
| **UAT**     | Business validation  | Anonymized   | `payu-uat`          |
| **PREPROD** | Production rehearsal | Prod copy    | `payu-preprod`      |
| **PROD**    | Live production      | Real         | `payu`              |

### 14.2 Infrastructure Decisions

| Component            | Decision                       | Notes                           |
| -------------------- | ------------------------------ | ------------------------------- |
| **Cloud Provider**   | AWS                            | Region: ap-southeast-1          |
| **Cluster**          | Single cluster, Multi-AZ       | 3 AZ, cost-effective untuk lab  |
| **Platform**         | Red Hat OpenShift 4.22+        | Full ecosystem                  |
| **PostgreSQL**       | CNPG (CloudNativePG)           | Production target: AWS RDS      |
| **Block Storage**    | EBS gp3 (RWO)                  | Per-instance volumes            |
| **Shared Storage**   | EFS CSI (RWX)                  | 3scale system file storage      |
| **Object Storage**   | AWS S3                         | Vault snapshot, Barman backup (ODF tidak dipakai di lab) |
| **Backup Retention** | 7 days (lab)                   | Extend untuk production         |

### 14.3 Security Tools

| Category               | Tool                  | Purpose                          |
| ---------------------- | --------------------- | -------------------------------- |
| **Key Management**     | HashiCorp Vault       | Secrets, auto-unseal AWS KMS     |
| **Container Security** | RHACS (OpenShift ACS) | Image scanning, runtime          |
| **Runtime Security**   | RHACS SecuredCluster  | eBPF collector (Falco di-skip — RHCOS immutable + RHACS cukup) |
| **SIEM**               | Wazuh                 | Security monitoring, compliance  |
| **Alerting**           | AlertManager → Gmail  | Email notifications              |

### 14.4 External Service Strategy

| Service               | Strategy            | Provider            |
| --------------------- | ------------------- | ------------------- |
| **BI-FAST**           | Simulator (Quarkus) | Self-built          |
| **Dukcapil**          | Simulator (Quarkus) | Self-built          |
| **QRIS**              | Simulator + Sandbox | Self-built + Xendit |
| **VA Simulator**      | Simulator (Quarkus) | Self-built          |
| **SMS OTP**           | Telesign (500 free) | telesign.com        |
| **Push Notification** | Firebase FCM        | Free unlimited      |

### 14.5 Rate Limiting Configuration

| Endpoint Category   | RPS/User   | Burst | Purpose                |
| ------------------- | ---------- | ----- | ---------------------- |
| **Authentication**  | 5/min      | 10    | Brute force protection |
| **OTP Request**     | 3/min      | 5     | SMS cost control       |
| **Transfer**        | 10/min     | 20    | Transaction protection |
| **Balance Inquiry** | 30/min     | 50    | High-frequency reads   |
| **Public API**      | 100/IP/min | 200   | General protection     |
| **Partner API**     | 1000/min   | 2000  | B2B high volume        |

### 14.6 User Onboarding Flow (Target: 2-3 minutes)

| Step      | Action                             | Target Time    |
| --------- | ---------------------------------- | -------------- |
| 1         | Phone number input                 | 5 sec          |
| 2         | OTP verification (4-digit)         | 15 sec         |
| 3         | KTP photo capture (AI-guided)      | 20 sec         |
| 4         | Selfie with liveness               | 15 sec         |
| 5         | Data confirmation (OCR pre-filled) | 30 sec         |
| 6         | PIN setup (6-digit)                | 15 sec         |
| 7         | Biometric setup (optional)         | 5 sec          |
| **Total** |                                    | **~2 minutes** |

### 14.7 Implementation Phases

```text
Phase 1: Foundation (Infrastructure)
├── 1. OpenShift cluster setup + namespaces (5 envs)
├── 2. PostgreSQL (CNPG) + Data Grid deployment
├── 3. AMQ Streams (Kafka) deployment
├── 4. Red Hat SSO (Keycloak) setup
├── 5. HashiCorp Vault deployment
├── 6. Wazuh + RHACS setup
└── 7. CI/CD pipeline (OpenShift Pipelines + GitOps)

Phase 2: Simulators & Gateway
├── 1. bi-fast-simulator
├── 2. dukcapil-simulator
├── 3. qris-simulator
└── 4. gateway-service (API Gateway)

Phase 3: Core Banking Services
├── 1. account-service (user registration, profile)
├── 2. auth-service (login, MFA, session)
├── 3. wallet-service (balance, ledger)
└── 4. transaction-service (transfer, payment)

Phase 4: Supporting Services
├── 1. kyc-service (eKYC flow, ML)
├── 2. notification-service (OTP, alerts)
├── 3. billing-service (bills, top-up)
└── 4. analytics-service (insights)

Phase 5: Frontend Applications
├── 1. Web App (Next.js 16) - frontend/web-app/
├── 2. Mobile App (Expo) - frontend/mobile/
└── 3. Developer Portal (Next.js 16) - frontend/developer-docs/

Phase 6: Additional Services
├── 1. backoffice-service (admin dashboard)
├── 2. partner-service (partner integration)
├── 3. promotion-service (campaigns, vouchers)
├── 4. support-service (customer support)
└── 5. compliance-service (regulatory, AML)

Phase 7: Integration
├── 1. TokoBapak Partner API
├── 2. Real BI-FAST integration
├── 3. Real QRIS integration
├── 4. Dispute Service implementation
├── 5. Product Catalog Service implementation
└── 6. Integration Service implementation
```

---

## Appendix

### A. Technology Versions

| Component       | Version   |
| --------------- | --------- |
| Java            | 21 LTS    |
| Spring Boot     | 4.1.x     |
| Quarkus         | 3.x (BOM platform) |
| Python          | 3.12      |
| FastAPI         | 0.115.x   |
| Next.js         | 16.x      |
| Expo            | 52.x      |
| Kafka           | AMQ Streams (Strimzi CRD) |
| PostgreSQL      | 16.x (CNPG 1.30) |
| Data Grid       | 8.x (Hot Rod / REST v2) |
| OpenShift       | 4.22+     |
| Service Mesh    | Istio (OSSM 3.4 target; belum live di sandbox147; STRICT UAT+) |

### B. Compliance Checklist

- [x] PCI DSS v4.0 Audit (94/100 — Feb 20, 2026, SEC-AUDIT-2026-002)
- [ ] ISO 27001 Certification
- [ ] SOC 2 Type II Report
- [x] OJK Compliance Audit (95/100 — Feb 20, 2026, SEC-AUDIT-2026-002)
- [ ] BI-FAST Participation
- [ ] QRIS Certification
- [ ] Penetration Test (Annual)
- [x] Security Audit (full platform audit — Feb 2026)

> Sumber: [PCI-DSS & UU PDP Audit Report](../security/PCI-DSS-UU-PDP-AUDIT-REPORT.md),
> [OJK/BI Regulatory Audit](../compliance/OJK_BI_REGULATORY_AUDIT.md). Overall score 95/100.

### C. References

- [Spring Boot Documentation](https://docs.spring.io/spring-boot/docs/current/reference/html/)
- [Quarkus Documentation](https://quarkus.io/guides/)
- [Apache Kafka Documentation](https://kafka.apache.org/documentation/)
- [Red Hat OpenShift Documentation](https://docs.openshift.com/)
- [Expo Documentation](https://docs.expo.dev/)
- [Bank Indonesia BI-FAST](https://www.bi.go.id/id/fungsi-utama/sistem-pembayaran/bi-fast/default.aspx)
- [OJK Digital Banking Guidelines](https://www.ojk.go.id/)

---

**Document Version**: 3.1.0
**Last Updated**: August 11, 2026
**Owner**: Engineering Team PayU
**Status**: Production-Ready (23 microservices + 5 simulators + web-app on OpenShift)
