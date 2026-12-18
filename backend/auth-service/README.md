# Auth Service

> Identity & Access Management Service acting as a bridge to Red Hat SSO (Keycloak).

## Overview
The Auth Service handles:
- OIDC Authorization Code + PKCE callback exchange (LOGIN-003; password grant removed)
- User registration syncing with Keycloak Admin API
- Token refresh/validation/logout and RFC 8628 device authorization

## Tech Stack
- **Framework**: Spring Boot 4.1.0
- **Language**: Java 25
- **IAM**: Red Hat SSO 7.x / Keycloak 26+
- **API Client**: Keycloak Admin Client

## API Endpoints

| Method | Endpoint | Description |
|--------|----------|-------------|
| POST | `/api/v1/auth/callback` | OIDC authorization-code + PKCE exchange (LOGIN-003) |
| POST | `/api/v1/auth/refresh` | Refresh access token |
| POST | `/api/v1/auth/device` | Initiate RFC 8628 device authorization |
| POST | `/api/v1/auth/device/token` | Poll device token (returns 202 while pending) |
| POST | `/api/v1/auth/register` | Register user in IAM |
| DELETE | `/api/v1/auth/users/{userId}` | Delete user in IAM (saga compensation) |
| GET | `/api/v1/auth/validate` | Validate session |
| POST | `/api/v1/auth/logout` | Logout and revoke session (LOGIN-002) |

## Configuration
| Environment Variable | Default | Description |
|----------------------|---------|-------------|
| `KEYCLOAK_SERVER_URL` | `http://localhost:8099` | Keycloak base URL (dev/local default) |
| `KEYCLOAK_REALM` | `payu` | Keycloak realm |
| `KEYCLOAK_CLIENT_ID` | `payu-backend` | Confidential service client for Admin/API operations |
| `KEYCLOAK_CLIENT_SECRET` | required | Service client secret (Vault/env outside dev) |
| `PAYU_KEYCLOAK_WEB_CLIENT_ID` | `payu-web-app` | Web BFF client ID |
| `PAYU_KEYCLOAK_WEB_CLIENT_SECRET` | required | Web BFF client secret for PKCE callback exchange |

## Dependencies
Requires a running Keycloak instance.

```bash
docker run -d --name keycloak \
  -p 8099:8080 \
  -e KEYCLOAK_ADMIN=admin \
  -e KEYCLOAK_ADMIN_PASSWORD=admin \
  quay.io/keycloak/keycloak:26.0.12 \
  start-dev
```

## Running Locally

```bash
cd backend/auth-service
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```
