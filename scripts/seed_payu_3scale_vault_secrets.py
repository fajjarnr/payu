#!/usr/bin/env python3
"""Seed live 3scale runtime secrets into Vault for VaultStaticSecret.

Copies the current Kubernetes Secret values for payu-api-management into
secret/payu/prod/3scale/<name> without printing secret values. Idempotent:
existing Vault values are overwritten with the live values so VSO converges
without rotating credentials.
"""
from __future__ import annotations

import base64
import json
import subprocess
import sys

VAULT_NS = "payu-vault"
VAULT_POD = "vault-1"
NAMESPACE = "payu-api-management"
SECRETS = (
    "system-seed",
    "system-events-hook",
    "system-database",
    "system-redis",
    "backend-redis",
    "redis-3scale-credentials",
    "apicast-payu-env",
)
VAULT_ENV = (
    "export VAULT_ADDR=https://127.0.0.1:8200 "
    "VAULT_CACERT=/vault/ca/service-ca.crt "
    "VAULT_TLS_SERVER_NAME=vault.payu-vault.svc.cluster.local; "
)


def run(cmd: list[str], *, input_text: str | None = None) -> subprocess.CompletedProcess[str]:
    result = subprocess.run(cmd, input=input_text, text=True, capture_output=True, check=False)
    if result.returncode != 0:
        raise RuntimeError(f"command failed ({cmd[0]}): {result.stderr.strip()}")
    return result


def vault_login() -> str:
    jwt = run(
        ["oc", "create", "token", "vault-admin", "-n", VAULT_NS, "--audience=vault", "--duration=10m"]
    ).stdout.strip()
    login = run(
        [
            "oc", "exec", "-n", VAULT_NS, VAULT_POD, "--", "sh", "-c",
            VAULT_ENV + 'vault write -format=json auth/kubernetes/login role=vault-admin jwt="$1"',
            "sh", jwt,
        ]
    )
    token = json.loads(login.stdout).get("auth", {}).get("client_token", "")
    if not token:
        raise RuntimeError("Vault login returned no client token")
    return token


def secret_payload(name: str) -> dict[str, str]:
    raw = json.loads(
        run(["oc", "get", "secret", name, "-n", NAMESPACE, "-o", "json"]).stdout
    )
    return {
        key: base64.b64decode(value).decode("utf-8")
        for key, value in (raw.get("data") or {}).items()
    }


def ensure_policy_and_role(token: str) -> None:
    policy = (
        'path "secret/data/payu/prod/3scale/*" { capabilities = ["read"] }\n'
        'path "secret/metadata/payu/prod/3scale/*" { capabilities = ["read", "list"] }\n'
    )
    run(
        [
            "oc", "exec", "-i", "-n", VAULT_NS, VAULT_POD, "--", "sh", "-c",
            VAULT_ENV + 'VAULT_TOKEN="$1" vault policy write payu-3scale-prod -',
            "sh", token,
        ],
        input_text=policy,
    )
    run(
        [
            "oc", "exec", "-n", VAULT_NS, VAULT_POD, "--", "sh", "-c",
            VAULT_ENV + 'VAULT_TOKEN="$1" vault write auth/kubernetes/role/payu-api-management '
            'bound_service_account_names=vault-secrets-operator '
            'bound_service_account_namespaces=payu-api-management audience=vault '
            'token_policies=payu-3scale-prod token_ttl=900 token_max_ttl=1800',
            "sh", token,
        ]
    )


def main() -> int:
    token = vault_login()
    ensure_policy_and_role(token)
    for name in SECRETS:
        payload = secret_payload(name)
        if not payload:
            raise RuntimeError(f"live secret {name} is empty")
        run(
            [
                "oc", "exec", "-i", "-n", VAULT_NS, VAULT_POD, "--", "sh", "-c",
                VAULT_ENV + f'VAULT_TOKEN="$1" vault kv put -format=json secret/payu/prod/3scale/{name} -',
                "sh", token,
            ],
            input_text=json.dumps(payload),
        )
        print(f"[seed] secret/payu/prod/3scale/{name} keys={len(payload)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
