#!/usr/bin/env python3
"""Seed per-environment PayU runtime secrets into Vault KV for VaultStaticSecret.

Reads the current live Kubernetes Secrets for sit/uat/preprod so the migration
to VSO preserves existing credentials exactly, and generates strong random
material for prod (or any missing secret with --generate-missing). Generates
real TLS/PKCS12 material for the cache when the live secret still has empty
placeholder keystores. Never prints secret values.

Usage:
  scripts/seed_payu_vault_secrets.py --env sit
  scripts/seed_payu_vault_secrets.py --env uat
  scripts/seed_payu_vault_secrets.py --env preprod
  scripts/seed_payu_vault_secrets.py --env prod
"""
from __future__ import annotations

import argparse
import base64
import datetime
import json
import os
import secrets
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path
from typing import Any

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import rsa
from cryptography.hazmat.primitives.serialization import pkcs12
from cryptography.x509.oid import NameOID

VAULT_NS = "payu-vault"
VAULT_POD = "vault-0"
TOKEN_FILE = "/tmp/payu-vault-seed-token"
VAULT_ENV = (
    "export VAULT_ADDR=https://127.0.0.1:8200 "
    "VAULT_CACERT=/vault/ca/service-ca.crt "
    "VAULT_TLS_SERVER_NAME=vault.payu-vault.svc.cluster.local"
)
ENV_NAMESPACES = {
    "sit": "payu-sit",
    "uat": "payu-uat",
    "preprod": "payu-preprod",
    "prod": "payu",
}


def run(cmd: list[str], *, input_text: str | None = None, check: bool = True) -> subprocess.CompletedProcess:
    result = subprocess.run(
        cmd,
        input=input_text,
        text=True,
        capture_output=True,
        check=False,
    )
    if check and result.returncode != 0:
        raise RuntimeError(f"Command failed ({cmd[0]}): {result.stderr.strip()}")
    return result


def secret_data(namespace: str, name: str) -> dict[str, str] | None:
    result = run(
        ["oc", "get", "secret", name, "-n", namespace, "-o", "json"],
        check=False,
    )
    if result.returncode != 0:
        return None
    data = json.loads(result.stdout).get("data") or {}
    return {key: base64.b64decode(value).decode("utf-8") for key, value in data.items()}


def secret_raw(namespace: str, name: str) -> dict[str, str] | None:
    result = run(
        ["oc", "get", "secret", name, "-n", namespace, "-o", "json"],
        check=False,
    )
    if result.returncode != 0:
        return None
    return json.loads(result.stdout).get("data") or {}


def random_secret(length_bytes: int = 32) -> str:
    return secrets.token_hex(length_bytes)


def keytool_path() -> str:
    """Locate keytool (Java PKCS12 truststore needs a trustedCertEntry)."""
    found = shutil.which("keytool")
    if found:
        return found
    java = shutil.which("java")
    if java:
        candidate = Path(os.path.realpath(java)).parent / "keytool"
        if candidate.is_file():
            return str(candidate)
    raise RuntimeError("keytool is required to generate a Java-compatible PKCS12 truststore")


def build_pkcs12_truststore(ca_cert: x509.Certificate, password: str) -> bytes:
    """Build a Java-loadable PKCS12 truststore with the CA trustedCertEntry."""
    with tempfile.TemporaryDirectory() as tmp:
        cert_path = Path(tmp) / "ca.crt"
        cert_path.write_bytes(ca_cert.public_bytes(serialization.Encoding.PEM))
        store_path = Path(tmp) / "truststore.p12"
        result = subprocess.run(
            [
                keytool_path(), "-importcert", "-noprompt", "-alias", "payu-ca",
                "-file", str(cert_path), "-keystore", str(store_path),
                "-storetype", "PKCS12", "-storepass", password,
            ],
            capture_output=True,
            text=True,
            check=False,
        )
        if result.returncode != 0:
            raise RuntimeError("keytool failed to create cache truststore")
        return store_path.read_bytes()


def generate_tls_material(namespace: str, env: str) -> dict[str, str]:
    """Return Vault fields for cache server/client TLS (PEM + base64 PKCS12)."""
    now = datetime.datetime.now(datetime.timezone.utc)
    ca_key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    ca_name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, f"PayU Cache CA {env}")])
    ca_cert = (
        x509.CertificateBuilder()
        .subject_name(ca_name)
        .issuer_name(ca_name)
        .public_key(ca_key.public_key())
        .serial_number(x509.random_serial_number())
        .not_valid_before(now - datetime.timedelta(minutes=5))
        .not_valid_after(now + datetime.timedelta(days=1095))
        .add_extension(x509.BasicConstraints(ca=True, path_length=1), critical=True)
        .sign(ca_key, hashes.SHA256())
    )

    def leaf(common_name: str, dns_names: list[str]) -> tuple[Any, x509.Certificate]:
        key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
        cert = (
            x509.CertificateBuilder()
            .subject_name(x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, common_name)]))
            .issuer_name(ca_cert.subject)
            .public_key(key.public_key())
            .serial_number(x509.random_serial_number())
            .not_valid_before(now - datetime.timedelta(minutes=5))
            .not_valid_after(now + datetime.timedelta(days=825))
            .add_extension(x509.BasicConstraints(ca=False, path_length=None), critical=True)
            .add_extension(
                x509.ExtendedKeyUsage(
                    [x509.oid.ExtendedKeyUsageOID.SERVER_AUTH, x509.oid.ExtendedKeyUsageOID.CLIENT_AUTH]
                ),
                critical=False,
            )
            .add_extension(x509.SubjectAlternativeName([x509.DNSName(d) for d in dns_names]), critical=False)
            .sign(ca_key, hashes.SHA256())
        )
        return key, cert

    server_key, server_cert = leaf(
        "payu-cache",
        ["payu-cache", f"payu-cache.{namespace}", f"payu-cache.{namespace}.svc", f"payu-cache.{namespace}.svc.cluster.local"],
    )
    client_key, client_cert = leaf(f"payu-client-{env}", ["payu-client"])

    def pem_key(key: Any) -> str:
        return key.private_bytes(
            encoding=serialization.Encoding.PEM,
            format=serialization.PrivateFormat.TraditionalOpenSSL,
            encryption_algorithm=serialization.NoEncryption(),
        ).decode("utf-8")

    def pem_cert(cert: x509.Certificate) -> str:
        return cert.public_bytes(serialization.Encoding.PEM).decode("utf-8")

    keystore_password = random_secret(16)
    truststore_password = random_secret(16)
    keystore_p12 = pkcs12.serialize_key_and_certificates(
        name=b"payu-client",
        key=client_key,
        cert=client_cert,
        cas=[ca_cert],
        encryption_algorithm=serialization.BestAvailableEncryption(keystore_password.encode()),
    )
    truststore_p12 = build_pkcs12_truststore(ca_cert, truststore_password)
    return {
        "server-tls": {
            "tls.crt": pem_cert(server_cert),
            "tls.key": pem_key(server_key),
            "ca.crt": pem_cert(ca_cert),
            "client.crt": pem_cert(client_cert),
        },
        "client-tls": {
            "keystore-password": keystore_password,
            "truststore-password": truststore_password,
            "keystore.p12": base64.b64encode(keystore_p12).decode("ascii"),
            "truststore.p12": base64.b64encode(truststore_p12).decode("ascii"),
            "client.crt": pem_cert(client_cert),
        },
        "client-ca": {
            "truststore-password": truststore_password,
            "truststore.p12": base64.b64encode(truststore_p12).decode("ascii"),
        },
    }


def build_payloads(env: str, namespace: str, generate_missing: bool) -> dict[str, dict[str, str]]:
    generated = env == "prod" or generate_missing

    def require(name: str) -> dict[str, str] | None:
        data = secret_data(namespace, name)
        if data is None and not generated:
            raise RuntimeError(f"Live secret {namespace}/{name} is required for --env {env}")
        if data is None:
            print(f"[seed] {namespace}/{name} absent; generating production values", file=sys.stderr)
        return data

    app = require("payu-database-app")
    superuser = require("payu-database-superuser")
    services = require("db-secrets")
    cache_creds = require("payu-cache-credentials")
    cache_tls_raw = secret_raw(namespace, "payu-cache-client-tls") or {}
    server_tls_raw = secret_raw(namespace, "payu-cache-server-tls") or {}
    keycloak_admin = require("payu-keycloak-admin")
    keycloak_db = require("payu-keycloak-db")
    keycloak_clients = require("payu-keycloak-client-secrets")
    kafka_console = require("payu-kafka-console-oidc")
    artemis = require("payu-broker-credentials-secret")
    runtime = require("payu-secrets")

    # Reuse live PKCS12/PEM material when it is real; otherwise generate fresh TLS.
    live_keystore = base64.b64decode(cache_tls_raw.get("keystore.p12", "") or "")
    live_truststore = base64.b64decode(cache_tls_raw.get("truststore.p12", "") or "")
    server_pem = {
        key: base64.b64decode(server_tls_raw[key]).decode("utf-8")
        for key in ("tls.crt", "tls.key", "ca.crt")
        if key in server_tls_raw and server_tls_raw[key]
    }
    if live_keystore and live_truststore and len(server_pem) == 3:
        keystore_password = base64.b64decode(cache_tls_raw["keystore-password"]).decode("utf-8")
        truststore_password = base64.b64decode(cache_tls_raw["truststore-password"]).decode("utf-8")
        _, client_cert, _ = pkcs12.load_key_and_certificates(
            live_keystore, keystore_password.encode()
        )
        if client_cert is None:
            raise RuntimeError("Live cache keystore has no client certificate")
        ca_cert = x509.load_pem_x509_certificate(server_pem["ca.crt"].encode("utf-8"))
        # Rebuild with keytool: the legacy cryptography-only PKCS12 lacked the
        # trustedCertEntry Java/Infinispan Hot Rod clients require.
        truststore_b64 = base64.b64encode(
            build_pkcs12_truststore(ca_cert, truststore_password)
        ).decode("ascii")
        tls = {
            "server-tls": {
                **server_pem,
                "client.crt": client_cert.public_bytes(serialization.Encoding.PEM).decode("utf-8"),
            },
            "client-tls": {
                "keystore-password": keystore_password,
                "truststore-password": truststore_password,
                "keystore.p12": cache_tls_raw["keystore.p12"],
                "truststore.p12": truststore_b64,
                "client.crt": client_cert.public_bytes(serialization.Encoding.PEM).decode("utf-8"),
            },
            "client-ca": {
                "truststore-password": truststore_password,
                "truststore.p12": truststore_b64,
            },
        }
    else:
        tls = generate_tls_material(namespace, env)

    if generated:
        app_password = random_secret(24)
        super_password = random_secret(24)
        db_services = {
            "DB_USERNAME": "payu",
            "DB_PASSWORD": app_password,
            "ANALYTICS_DATABASE_URL": (
                f"postgresql+asyncpg://payu:{app_password}@payu-database-rw.{namespace}.svc.cluster.local:5432/payu_analytics"
            ),
            "KYC_DATABASE_URL": (
                f"postgresql+asyncpg://payu:{app_password}@payu-database-rw.{namespace}.svc.cluster.local:5432/payu_kyc"
            ),
        }
        payloads = {
            "database/app": {"username": "payu", "password": app_password, "dbname": "payu_account"},
            "database/superuser": {"username": "postgres", "password": super_password},
            "database/services": db_services,
            "cache/credentials": {"username": "developer", "password": random_secret(24)},
            **{f"cache/{key}": value for key, value in tls.items()},
            "keycloak/credentials": {
                "KEYCLOAK_ADMIN_USERNAME": "keycloak-admin",
                "KEYCLOAK_ADMIN_PASSWORD": random_secret(24),
            },
            "keycloak/database": {"POSTGRES_USERNAME": "payu", "POSTGRES_PASSWORD": random_secret(24)},
            "keycloak/clients": {
                "payu-backend-client-secret": random_secret(24),
                "payu-web-client-secret": random_secret(24),
            },
            "kafka-console": {"oidc-client-secret": random_secret(24)},
            "messaging/artemis": {
                "AMQ_USER": "admin",
                "AMQ_PASSWORD": random_secret(24),
                "AMQ_CLUSTER_USER": "cluster-admin",
                "AMQ_CLUSTER_PASSWORD": random_secret(24),
            },
            "workloads/runtime": {
                "JWT_SECRET": random_secret(32),
                "WEBHOOK_SECRET": random_secret(32),
                "ENCRYPTION_KEY": random_secret(32),
                "ENCRYPTION_SALT": random_secret(32),
                "secret-key": random_secret(32),
                "encryption-key": random_secret(32),
                "BLIND_INDEX_KEY": random_secret(32),
                "BLIND_INDEX_PREVIOUS_KEYS": "",
                "ENCRYPTION_PREVIOUS_KEYS": "",
                "WS_TICKET_SECRET": random_secret(32),
                "REFUND_EVENT_HMAC_SECRET": random_secret(32),
            },
        }
        return payloads

    def pick(data: dict[str, str], key: str) -> str:
        if key not in data:
            raise RuntimeError(f"Missing key {key} in live secret for {env}")
        return data[key]

    return {
        "database/app": {
            "username": pick(app, "username"),
            "password": pick(app, "password"),
            "dbname": pick(app, "dbname"),
        },
        "database/superuser": {
            "username": pick(superuser, "username"),
            "password": pick(superuser, "password"),
        },
        "database/services": dict(services),
        "cache/credentials": {
            "username": pick(cache_creds, "username"),
            "password": pick(cache_creds, "password"),
        },
        "cache/server-tls": tls["server-tls"],
        "cache/client-tls": tls["client-tls"],
        "cache/client-ca": tls["client-ca"],
        "keycloak/credentials": {
            "KEYCLOAK_ADMIN_USERNAME": pick(keycloak_admin, "username"),
            "KEYCLOAK_ADMIN_PASSWORD": pick(keycloak_admin, "password"),
        },
        "keycloak/database": {
            "POSTGRES_USERNAME": pick(keycloak_db, "username"),
            "POSTGRES_PASSWORD": pick(keycloak_db, "password"),
        },
        "keycloak/clients": {
            "payu-backend-client-secret": pick(keycloak_clients, "payu-backend-client-secret"),
            "payu-web-client-secret": pick(keycloak_clients, "payu-web-client-secret"),
        },
        "kafka-console": {"oidc-client-secret": pick(kafka_console, "client-secret")},
        "messaging/artemis": {
            "AMQ_USER": pick(artemis, "AMQ_USER"),
            "AMQ_PASSWORD": pick(artemis, "AMQ_PASSWORD"),
            "AMQ_CLUSTER_USER": pick(artemis, "AMQ_CLUSTER_USER"),
            "AMQ_CLUSTER_PASSWORD": pick(artemis, "AMQ_CLUSTER_PASSWORD"),
        },
        "workloads/runtime": dict(runtime),
    }


def login_vault() -> str:
    jwt = run(
        ["oc", "create", "token", "vault-admin", "-n", VAULT_NS, "--duration=10m", "--audience=vault"]
    ).stdout.strip()
    login = run(
        [
            "oc", "exec", "-i", "-n", VAULT_NS, VAULT_POD, "--", "sh", "-c",
            f"{VAULT_ENV}; vault write -format=json auth/kubernetes/login role=vault-admin jwt=\"$(cat)\"",
        ],
        input_text=jwt,
    )
    token = json.loads(login.stdout).get("auth", {}).get("client_token")
    if not token:
        raise RuntimeError("Vault admin login failed")
    return token


def seed(env: str, payloads: dict[str, dict[str, str]], dry_run: bool) -> None:
    prefix = f"secret/payu/{env}"
    if dry_run:
        for path in payloads:
            print(f"[dry-run] {prefix}/{path} keys={len(payloads[path])}")
        return
    token = login_vault()
    run(
        ["oc", "exec", "-i", "-n", VAULT_NS, VAULT_POD, "--", "sh", "-c",
         f"umask 077; cat > {TOKEN_FILE}"],
        input_text=token,
    )
    try:
        for path, data in payloads.items():
            result = run(
                [
                    "oc", "exec", "-i", "-n", VAULT_NS, VAULT_POD, "--", "sh", "-c",
                    f"{VAULT_ENV}; export VAULT_TOKEN=\"$(cat {TOKEN_FILE})\"; "
                    f"exec vault kv put -format=json {prefix}/{path} -",
                ],
                input_text=json.dumps(data),
            )
            version = json.loads(result.stdout).get("data", {}).get("version", "?")
            print(f"[seed] {prefix}/{path} version={version} keys={len(data)}")
    finally:
        run(
            ["oc", "exec", "-n", VAULT_NS, VAULT_POD, "--", "sh", "-c", f"rm -f {TOKEN_FILE}"],
            check=False,
        )


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--env", choices=sorted(ENV_NAMESPACES), required=True)
    parser.add_argument("--generate-missing", action="store_true")
    parser.add_argument("--dry-run", action="store_true")
    args = parser.parse_args()
    namespace = ENV_NAMESPACES[args.env]
    payloads = build_payloads(args.env, namespace, args.generate_missing)
    seed(args.env, payloads, args.dry_run)
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except Exception as exc:  # fail closed without printing secret material
        print(f"[seed] ERROR: {exc}", file=sys.stderr)
        raise SystemExit(1)
