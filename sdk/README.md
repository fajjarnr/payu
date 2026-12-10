# PayU SDK

Official SDKs for PayU Payment Gateway integration.

## Overview

PayU SDKs provide easy integration with the PayU Payment Gateway for processing payments, transfers, and wallet operations.

## Available SDKs

### TypeScript/JavaScript

```bash
npm install @payu/sdk
```

### Java

```xml
<dependency>
    <groupId>id.payu</groupId>
    <artifactId>payu-java-sdk</artifactId>
    <version>1.18.74</version>
</dependency>
```

### Python

```bash
pip install ./sdk/python   # or: uv pip install ./sdk/python
```

Client library version = generated API version (`1.18.74`, repo `VERSION`):
TypeScript `@payu/sdk@1.18.74`, Java `id.payu:payu-java-sdk:1.18.74`,
Python `payu_sdk==1.18.74`.

## SDK generation (reproducible)

Canonical spec snapshot: `sdk/openapi/payu-gateway.json` (36 paths surface of
gateway-service `/q/openapi`, `info.version=1.18.74`; snapshot taken 2026-12-10
from the running payu-dev gateway via `oc port-forward` with the admin cert
context — the default kubeconfig context token was expired).
Refresh the snapshot the same way (port-forward to `gateway-service` in
payu-dev, GET `/q/openapi` YAML, convert to JSON, set `info.version` to repo
`VERSION`), then regenerate:

```bash
bash scripts/generate-sdks.sh
```

- Generator pinned: `@openapitools/openapi-generator-cli` **7.28.0** via `npx`
  (`version-manager set 7.28.0` once per machine; the npm wrapper version is
  not installable as `@7.28.0`, the pin selects the generator jar version).
- **Python** (`sdk/python/payu_sdk`): fully generated, committed. Post-process
  in the script stamps `__version__`/`VERSION` from the spec version.
  Smoke: import + `Configuration(host=...)` (needs pydantic>=2, urllib3,
  python-dateutil — see `sdk/python/requirements.txt`).
- **TypeScript**: hand-written facade (`src/client.ts`, `errors.ts`,
  `interceptors/`) + hand-maintained `src/generated/api.ts|models.ts` are the
  public API (`client.payments/transfers/wallets/transactions`). Trade-off
  (explicit): the current gateway surface has no Payments/Wallets/Transfers
  resources, so a raw typescript-axios regeneration would delete that public
  API and break consumers/tests. The script therefore generates TS to
  `/tmp/sdk-ts-gen` as reference only and does **not** overwrite the facade.
  When the gateway exposes those resources, migrate the facade onto the
  generated clients in one deliberate change.
- **Java**: hand-written client (`sdk/java`) remains canonical; no generated
  Java is emitted (same facade reason). Verified with `mvn test`.

Verified 2026-12-10: TS jest 3/3, Java `mvn test` 8/8, Python import+config
smoke OK (via `uv run --with pydantic` — host pip/apt unavailable in that env).

## Quick Start

### TypeScript

```typescript
import { PayUClient } from '@payu/sdk';

const client = new PayUClient({
  apiKey: 'your-api-key',
  apiSecret: 'your-api-secret',
  environment: 'sandbox' // or 'production'
});

// Create a payment
const payment = await client.payments.create({
  amount: 100000,
  currency: 'IDR',
  description: 'Test payment',
  callbackUrl: 'https://your-app.com/callback'
});

console.log('Payment created:', payment.id);
```

### Java

```java
import id.payu.sdk.PayUClient;
import id.payu.sdk.PayUEnvironment;

PayUClient client = PayUClient.builder()
    .apiKey("your-api-key")
    .apiSecret("your-api-secret")
    .environment(PayUEnvironment.SANDBOX)
    .build();

// Create a payment
CreatePaymentRequest request = CreatePaymentRequest.builder()
    .amount(100000)
    .currency("IDR")
    .description("Test payment")
    .callbackUrl("https://your-app.com/callback")
    .build();

PaymentResponse payment = client.payments().create(request);
System.out.println("Payment created: " + payment.getId());
```

## Authentication

All API requests are authenticated using HMAC-SHA256 signatures. The SDK automatically handles signing requests with your API key and secret.

## Error Handling

### TypeScript

```typescript
import { PayUError, PayUValidationError, PayUAuthError } from '@payu/sdk';

try {
  const payment = await client.payments.create({...});
} catch (error) {
  if (error instanceof PayUValidationError) {
    console.log('Validation failed:', error.fieldErrors);
  } else if (error instanceof PayUAuthError) {
    console.log('Authentication failed');
  } else if (error instanceof PayUError) {
    console.log('PayU error:', error.code, error.message);
  }
}
```

### Java

```java
try {
    PaymentResponse payment = client.payments().create(request);
} catch (PayUValidationException e) {
    System.out.println("Validation failed: " + e.getFieldErrors());
} catch (PayUAuthException e) {
    System.out.println("Authentication failed");
} catch (PayUException e) {
    System.out.println("PayU error: " + e.getCode() + " - " + e.getMessage());
}
```

## Sandbox Testing

Use the sandbox environment for testing without moving real money:

### Test Accounts

| Bank | Account Number | Account Name |
|------|---------------|--------------|
| BCA | 1234567890 | John Doe (Test) |
| BNI | 0987654321 | Jane Smith (Test) |
| Mandiri | 1122334455 | Bob Wilson (Test) |

### Test Merchants

| Merchant ID | Category |
|-------------|----------|
| TEST-MERCHANT-001 | Retail |
| TEST-MERCHANT-002 | Food & Beverage |
| TEST-MERCHANT-003 | Services |

### Test Scenarios

- **Success**: Use any valid test account
- **Insufficient Funds**: Amount > 999,999,999
- **Invalid Account**: Account number 0000000000
- **Pending**: Use Mandiri test account (1122334455)

## Features

- **Automatic Retries**: Exponential backoff for transient failures
- **Request Signing**: HMAC-SHA256 authentication
- **Type Safety**: Full TypeScript/Java type definitions
- **Error Handling**: Comprehensive error types
- **Sandbox Support**: Test environment with deterministic responses

## API Coverage

- Payments
  - Create payment
  - Get payment status
  - Cancel payment
  - Refund payment
- Transfers
  - Create transfer
  - Get transfer status
- Wallets
  - Get balance
  - Top up
  - Withdraw
- Budgets
  - Create budget
  - Check spending
  - Get budget status

## Documentation

Full API documentation: https://docs.payu.fajjjar.my.id

## License

MIT License - see LICENSE file for details.

## Support

- Email: dev@payu.fajjjar.my.id
- Issues: https://github.com/payu/sdk/issues
