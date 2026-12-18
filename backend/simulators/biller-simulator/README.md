# Biller Simulator

> Simulator layanan bill payment (PLN, PDAM, Telco, BPJS, e-wallet top-up) untuk integration testing PayU billing-service.

## Overview

Java 25 / Quarkus 3.x simulator. Database PostgreSQL di dev (`DB_USERNAME`, `DB_PASSWORD`, `DB_URL` default `jdbc:postgresql://localhost:5432/biller_simulator`); test memakai H2 (`src/test/resources/application.yaml`). Schema `drop-and-create`, seed akun dijalankan `DataInitializer` saat startup.

## API Endpoints

| Method | Endpoint | Deskripsi |
|:-------|:---------|:----------|
| POST | `/api/v1/biller/inquiry` | Inquiry tagihan pelanggan (`billerCode`, `customerNumber`) |
| POST | `/api/v1/biller/pay` | Proses pembayaran (`billerCode`, `customerNumber`, `amount`, `referenceNumber`) |
| GET | `/api/v1/biller/status/{referenceNumber}` | Cek status pembayaran |
| GET | `/api/v1/biller/health` | Health check (`{"status":"UP","service":"biller-simulator"}`) |

Response code: `00` sukses, `14` tidak ditemukan, `42` rate-limit, `94` duplikat pembayaran (HTTP 409), `51` dana/tagihan tidak cukup, `96` error internal, `62` blocked.

### Header Simulasi

- `X-Simulate`: `rate-limit` (HTTP 429), `5xx` (HTTP 500), `timeout` (HTTP 500 pada `/pay`), `blocked` (HTTP 403 pada `/inquiry`), atau `success`.
- `X-Idempotency-Key` pada `/pay`: dipakai untuk dedup; pembayaran dengan `referenceNumber` sama mengembalikan HTTP 409 `responseCode=94`.

## Seed Accounts (DataInitializer)

| Biller | Customer Number | Nama | Outstanding | Status |
|:-------|:----------------|:-----|:------------|:-------|
| PLN | `PLN-001234567890` | JOHN DOE | 350000 | ACTIVE |
| PLN | `PLN-009876543210` | JANE DOE | 0 | ACTIVE |
| PLN | `PLN-001111222233` | TEST BLOCKED USER | - | BLOCKED |
| PDAM | `PDAM-001234567890` | JOHN DOE | 125000 | ACTIVE |
| PDAM | `PDAM-009876543210` | JANE DOE | 89000 | ACTIVE |
| TELKOMSEL | `081234567890` | TELKOMSEL PREPAID | - | ACTIVE |
| XL | `081234567891` | XL PREPAID | - | ACTIVE |
| INDOSAT | `081234567892` | INDOSAT PREPAID | - | ACTIVE |
| TELKOM | `TELKOM-123456789` | JOHN DOE INDIHOME | 450000 | ACTIVE |
| BPJS | `BPJS-0000123456789` | JOHN DOE | 150000 | ACTIVE |
| GOPAY | `081234567890` | GOPAY USER | - | ACTIVE |
| OVO | `081234567890` | OVO USER | - | ACTIVE |
| DANA | `081234567890` | DANA USER | - | ACTIVE |
| LINKAJA | `081234567890` | LINKAJA USER | - | ACTIVE |

## Menjalankan

Dari `backend/simulators/biller-simulator` (butuh PostgreSQL untuk dev mode):

```bash
export DB_USERNAME=postgres DB_PASSWORD=postgres
mvn quarkus:dev
```

## Test

```bash
mvn test
./verify-pacts.sh
```

`BillerSimulatorTest` dan `PactVerificationTest` berjalan dengan H2; `verify-pacts.sh` memvalidasi JSON pact di `src/test/resources/pacts/`.
