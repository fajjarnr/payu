# VA Simulator

> Simulator layanan Virtual Account (VA) payment collection untuk integration testing PayU payment-service.

## Overview

Java 25 / Quarkus 3.x simulator. PostgreSQL di dev (`POSTGRES_USER` default `payu`, wajib `POSTGRES_PASSWORD`, `POSTGRES_HOST` default `localhost`, `POSTGRES_PORT` default `5432`, `POSTGRES_DB` default `payu_va_simulator`); test memakai H2 (`src/test/resources/application.yml`). Schema strategy `update`. Tidak ada seed data bawaan; VA dibuat lewat `/api/v1/va/register`.

## API Endpoints

| Method | Endpoint | Deskripsi |
|:-------|:---------|:----------|
| POST | `/api/v1/va/register` | Registrasi VA baru (HTTP 201) |
| POST | `/api/v1/va/inquiry` | Inquiry status VA |
| POST | `/api/v1/va/pay` | Pembayaran ke VA |
| GET | `/api/v1/va/{vaNumber}` | Detail VA |
| GET | `/api/v1/health` | Health check (`status=UP`, `service=va-simulator`) |

Response code: `00` sukses, `13` amount tidak sesuai (HTTP 400), `14` tidak ditemukan (404), `42` rate-limit (429), `54` kedaluwarsa (410), `62` blocked (403), `68` accepted (202), `94` sudah dibayar (409), `99` error internal (500).

### Header & Callback

- `X-Simulate`: `rate-limit` → HTTP 429 (`responseCode=42`), `5xx` → HTTP 500 (`responseCode=99` pada inquiry/pay), atau `success`.
- `X-Idempotency-Key`: di-echo pada response `/va/pay` dan dipakai untuk callback signing (bukan dedup server-side).
- Callback URL `VA_CALLBACK_URL` (default `http://localhost:8083/api/v1/payments/va/callback`) membutuhkan `PAYU_CALLBACK_SIGNATURE_SECRET` (`payu.callback.signature.secret`) — tanpa itu pemrosesan pembayaran/callback gagal.

## Menjalankan

### Prerequisites

- Java 25+
- Maven 3.9+
- PostgreSQL 16+ (atau Docker)

Dari `backend/simulators/va-simulator` (butuh PostgreSQL untuk dev mode):

```bash
export POSTGRES_PASSWORD=postgres
mvn quarkus:dev
```

Health: `http://localhost:8080/api/v1/health`, Metrics: `http://localhost:8080/metrics`.

## Docker

```bash
docker build -f Containerfile -t payu/va-simulator:1.0.0 .
docker run -d --name va-simulator \
  -e POSTGRES_PASSWORD=postgres \
  -p 8080:8080 \
  payu/va-simulator:1.0.0
```

## Test

```bash
mvn test
./verify-pacts.sh
```

`VaSimulatorResourceTest` dan `PactVerificationTest` berjalan dengan H2 (`src/test/resources/application.yml`); `verify-pacts.sh` memvalidasi JSON pact di `src/test/resources/pacts/`.

## Metrics

Micrometer Prometheus tersedia di `/metrics` (Quarkus health UI di `/health`, health API di `/api/v1/health`).
