# Billing Service

> Spring Boot service for bill payments (PLN, PDAM, Pulsa, etc.)

## 🏗️ Architecture

This service uses **Spring Boot 4.1.0** with a hexagonal layered architecture:

```
src/main/java/id/payu/billing/
├── adapter/            # External adapters
├── application/        # Use cases / services
├── config/             # Configuration
├── domain/             # Entities and business logic
├── exception/          # Error handling
├── infrastructure/     # Persistence/messaging infrastructure
└── interfaces/         # REST endpoints and DTOs
```

## ✨ Features

- **PLN** - Electricity bill payment
- **PDAM** - Water bill payment
- **Pulsa** - Mobile top-up (Telkomsel, XL, Indosat, etc.)
- **Internet** - Internet/Cable TV payment

## 🛠️ Tech Stack

| Technology | Version | Purpose |
|------------|---------|---------|
| Java | 25 | Runtime |
| Spring Boot | 4.1.0 | Framework |
| Spring Data JPA | - | PostgreSQL ORM |
| Spring Kafka | - | Event streaming |
| Resilience4j | - | Circuit breaker |

## 🚀 Running Locally

```bash
# Development mode
mvn spring-boot:run

# Build JAR
mvn package

# Run tests
mvn test
```

## 📦 API Endpoints

| Method | Endpoint | Description |
|--------|----------|-------------|
| GET | `/api/v1/billers` | List available billers |
| GET | `/api/v1/billers/{code}` | Get biller details |
| POST | `/api/v1/payments` | Create bill payment |
| GET | `/api/v1/payments/{id}` | Get payment status |

---

*Part of PayU Digital Banking Platform*
