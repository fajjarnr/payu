# Vault Integration Guide

> **Status live sandbox2214 (2026-12-26):** Vault HA 3-node Raft live di `payu-vault` (failover tested: delete leader `vault-0` → `vault-1` elected leader, pod auto-unsealed via KMS) dengan TLS cert-manager, auto-unseal AWS KMS (`seal "awskms"`, `us-east-2`, key rotation aktif), dan snapshot CronJob ke S3 SSE-KMS terverifikasi. VSO `VaultConnection`/`VaultAuth` 5/5 healthy; `payu-cicd` VaultStaticSecrets `redhat-registry-pull`, `maven-settings`, `git-ssh-credentials` **SecretSynced** dari Vault KV (`secret/payu/cicd/{redhat-registry,maven-settings,git-ssh-credentials}`); plaintext `ci-secrets.yaml` sudah dihapus dari HEAD. Root token sudah di-revoke dan Secret root token dihapus; `vault-init-output` hanya menyimpan recovery keys. DR restore drill PASS pada 2026-12-26 (snapshot S3 dipulihkan ke instance scratch, `secret/payu/cicd/redhat-registry` terverifikasi via Kubernetes auth `vault-admin`). Bagian Podman Compose di bawah tetap **local development only**; manifest produksi ada di `infrastructure/platform/security/vault/promotion/`.

This document describes the HashiCorp Vault integration for managing secrets in the PayU Digital Banking Platform.

> **Update live sandbox2214 (2026-12-27):** Promotion secrets migrated to Vault/VSO: `scripts/seed_payu_vault_secrets.py` seeded `secret/payu/{sit,uat,preprod,prod}/{database,cache,keycloak,kafka-console,messaging,workloads}`; 14 VaultStaticSecret per env (56 total) `SecretSynced=True` in `payu-sit`/`payu-uat`/`payu-preprod`/`payu`; no static Secret manifest renders in promotion overlays; real cache CA/server/client TLS+PKCS12 material seeded. Dev remains ESO/static.

## Overview

Vault provides secure secret management, allowing applications to retrieve sensitive configuration without hardcoding credentials in configuration files or environment variables.

## Architecture

- **Vault Server**: Stores and manages secrets securely
- **Spring Cloud Vault**: Enables Spring Boot applications to retrieve secrets from Vault
- **Podman Compose**: Runs Vault in development environment
- **Environment Fallback**: Applications can fallback to environment variables if Vault is unavailable

## Local Development

### Starting Vault

```bash
podman compose -f infrastructure/local/podman/podman-compose.yml --profile secrets up -d vault
```

### Initializing Vault

Run the initialization script to populate Vault with secrets:

```bash
./infrastructure/local/podman/config/init-vault.sh
```

This script creates the following secret paths:

- `secret/account-service/db` - Database credentials for account-service
- `secret/auth-service/db` - Database credentials for auth-service
- `secret/transaction-service/db` - Database credentials for transaction-service
- `secret/wallet-service/db` - Database credentials for wallet-service
- `secret/auth-service/keycloak` - Keycloak configuration
- `secret/common/kafka` - Kafka bootstrap servers
- `secret/gateway-service/redis` - Redis configuration
- `secret/common/grafana` - Grafana admin credentials

### Accessing Vault UI

Navigate to `http://localhost:8200/ui` to access the Vault web UI.

Use the token: `dev-only-token` (for development only)

## Configuration

### Spring Boot Integration

Applications are configured to read secrets from Vault via `application.yaml`:

```yaml
spring:
  config:
    import: vault://
  cloud:
    vault:
      enabled: ${VAULT_ENABLED:true}
      uri: ${VAULT_URI:http://localhost:8200}
      token: ${VAULT_TOKEN:dev-only-token}
      kv:
        enabled: true
        backend: secret
        application-name: <service-name>
```

### Disabling Vault (for Testing)

To disable Vault and use environment variables:

```bash
export VAULT_ENABLED=false
```

## Secret Naming Convention

Secrets follow the pattern: `secret/<service-name>/<category>`

Examples:
- `secret/account-service/db` - Database credentials
- `secret/auth-service/keycloak` - Keycloak integration
- `secret/common/kafka` - Shared services

## Adding New Secrets

1. Write the secret to Vault:

```bash
vault kv put secret/<service-name>/<category> \
    key1="value1" \
    key2="value2"
```

2. Update the initialization script (`infrastructure/local/podman/config/init-vault.sh`) with the new secret

3. Reference the secret in your application:

```yaml
spring:
  datasource:
    url: ${DB_URL}
    username: ${DB_USERNAME}
    password: ${DB_PASSWORD}
```

Spring Cloud Vault will automatically inject these values from `secret/<service-name>/db`

## Production Considerations

Live sandbox2214 production-style topology:

1. **TLS**: cert-manager `payu-vault-ca` issue `vault-server-tls`/`vault-vso-trust`; Vault listener TLS 1.3, VSO verifies CA (`/etc/pki/payu/service-ca.crt`).
2. **Auth**: Kubernetes auth only; per-env roles `payu-sit`/`payu-uat`/`payu-preprod`/`payu-prod`/`payu-cicd` and `vault-snapshot`/`vault-admin`; static root token revoked after bootstrap.
3. **Auto-unseal**: AWS KMS (`seal "awskms"`, key rotation enabled) via CCO `CredentialsRequest` credentials; 3-node Raft HA with PDB/anti-affinity, leader failover tested (`vault-0` pod delete → `vault-1` leader, auto-unseal OK); file audit device enabled to stdout.
4. **Snapshots/DR**: CronJob `vault-raft-snapshot` every 6h to S3 bucket SSE-KMS (versioned, public access blocked); snapshot IAM policy includes `kms:Decrypt` for restore; init container retries `vault operator raft snapshot save` across ClusterIP Raft peers (verified 3/3 fresh Jobs Complete 2026-12-27); DR restore drill PASS 2026-12-26.
5. **Secrets**: `vault-init-output` holds recovery keys only (root token removed/revoked); runtime VSO secrets `redhat-registry-pull`, `maven-settings`, `git-ssh-credentials` synced from Vault (`secret/payu/cicd/*`); no plaintext CI secret manifest in Git; optional `ssh-privatekey` must be seeded in Vault before enabling `push-changes=true`.

## OpenShift Deployment

Apply `infrastructure/platform/security/vault/promotion/` (namespace, CCO CredentialsRequests for KMS/snapshot, cert-manager TLS, 3-node Raft StatefulSet, ESO/VSO auth, snapshot CronJob) and run the one-time `vault-init-job.yaml` (creates KV-v2, Kubernetes auth, per-env policies/roles). Do not store root token or recovery keys in Git; sanitize `vault-init-output` after bootstrap. DR drill manifest: `infrastructure/platform/security/vault/promotion/dr-drill.yaml`.

## Security Best Practices

1. Never commit Vault tokens to version control
2. Use short-lived tokens in production
3. Enable transit encryption for sensitive data
4. Implement secret versioning and rotation
5. Monitor Vault access logs
6. Use least-privilege access policies

## Troubleshooting

### Vault Connection Issues

Check Vault is running:
```bash
podman ps | grep vault
```

Check Vault status:
```bash
vault status
```

### Application Cannot Connect to Vault

Verify environment variables:
```bash
echo $VAULT_URI
echo $VAULT_TOKEN
```

Check application logs for Vault connection errors.

### Secrets Not Loading

Verify the secret path exists:
```bash
vault kv list secret/<service-name>
```

Check the secret structure:
```bash
vault kv get secret/<service-name>/<category>
```

## References

- [HashiCorp Vault Documentation](https://www.vaultproject.io/docs)
- [Spring Cloud Vault Documentation](https://cloud.spring.io/spring-cloud-vault/)
- [Vault Best Practices](https://www.vaultproject.io/docs/best-practices/best-practices)
