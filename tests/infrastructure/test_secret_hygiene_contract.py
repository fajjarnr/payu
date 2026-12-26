"""Static + fail-fast contract for credential redaction in helper scripts."""

import os
import subprocess
import unittest
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]

KEYCLOAK_SECRET = "EONue" + "7dM1Zx4_Q=="
VAULT_SECRET = "payu-root-" + "token-2026-lab"


class SecretHygieneContractTest(unittest.TestCase):
    def test_redacted_literals_absent_from_repo_docs_scripts(self):
        roots = (
            "scripts",
            "tests/infrastructure",
            "infrastructure",
            "docs/operations",
            "docs/guides",
            "docs/roadmap",
            "docs/architecture",
        )
        offenders = []
        for root_name in roots:
            root = REPO_ROOT / root_name
            if not root.exists():
                continue
            for path in root.rglob("*"):
                if not path.is_file():
                    continue
                if any(part in {"node_modules", "target", ".git", "dist", "build"} for part in path.parts):
                    continue
                if path.suffix.lower() in {".png", ".jpg", ".jpeg", ".gif", ".pdf", ".jar", ".class", ".pyc"}:
                    continue
                text = path.read_text(encoding="utf-8", errors="ignore")
                for secret in (KEYCLOAK_SECRET, VAULT_SECRET):
                    if secret in text:
                        offenders.append(f"{path.relative_to(REPO_ROOT)}: leaked credential literal")
        self.assertEqual([], offenders, "\n".join(offenders))

    def test_keycloak_seeder_requires_env_and_uses_current_paths(self):
        path = REPO_ROOT / "scripts" / "setup" / "keycloak-seeder.sh"
        text = path.read_text(encoding="utf-8")
        for token in (
            "KEYCLOAK_ADMIN_PASSWORD:?",
            "KEYCLOAK_CUSTOMER_PASSWORD:?",
            "KEYCLOAK_ADMIN_USER_PASSWORD:?",
            "KEYCLOAK_URL:-http://localhost:8099",
            "KEYCLOAK_ADMIN_USERNAME:-admin",
            "KEYCLOAK_REALM:-payu",
            "/realms/master/protocol/openid-connect/token",
            "/admin/realms/${REALM}/users",
        ):
            self.assertIn(token, text)
        for forbidden in (
            "password123",
            "admin123",
            "Login Credentials:",
            "/auth/realms",
            "/auth/admin/realms",
            "keycloak-dev.payu.fajjjar.my.id",
        ):
            self.assertNotIn(forbidden, text)
        for line in text.splitlines():
            if line.lstrip().startswith("echo"):
                self.assertNotIn("$PASSWORD", line)
                self.assertNotIn("${PASSWORD}", line)

        def run_without(env_overrides):
            env = dict(os.environ)
            for key, value in env_overrides.items():
                if value is None:
                    env.pop(key, None)
                else:
                    env[key] = value
            return subprocess.run(
                ["bash", str(path)],
                cwd=REPO_ROOT,
                env=env,
                capture_output=True,
                text=True,
                timeout=30,
                check=False,
            )

        result = run_without({"KEYCLOAK_ADMIN_PASSWORD": None})
        self.assertNotEqual(0, result.returncode)
        self.assertIn("KEYCLOAK_ADMIN_PASSWORD", result.stderr)

        result = run_without({"KEYCLOAK_ADMIN_PASSWORD": "fixture-admin", "KEYCLOAK_CUSTOMER_PASSWORD": None})
        self.assertNotEqual(0, result.returncode)
        self.assertIn("KEYCLOAK_CUSTOMER_PASSWORD", result.stderr)

        result = run_without({
            "KEYCLOAK_ADMIN_PASSWORD": "fixture-admin",
            "KEYCLOAK_CUSTOMER_PASSWORD": "fixture-customer",
            "KEYCLOAK_ADMIN_USER_PASSWORD": None,
        })
        self.assertNotEqual(0, result.returncode)
        self.assertIn("KEYCLOAK_ADMIN_USER_PASSWORD", result.stderr)
        self.assertNotIn("fixture-admin", result.stdout + result.stderr)

    def test_vault_dr_restore_requires_env_before_cluster_call(self):
        path = REPO_ROOT / "scripts" / "vault-dr-restore.sh"
        text = path.read_text(encoding="utf-8")
        self.assertIn("VAULT_TOKEN:?", text)
        self.assertIn("VAULT_TOKEN=<token> ./scripts/vault-dr-restore.sh", text)
        self.assertLess(text.index("VAULT_TOKEN:?"), text.index("oc get pods"))

        env = {k: v for k, v in os.environ.items() if k != "VAULT_TOKEN"}
        result = subprocess.run(
            ["bash", str(path)],
            cwd=REPO_ROOT,
            env=env,
            capture_output=True,
            text=True,
            timeout=30,
            check=False,
        )
        self.assertNotEqual(0, result.returncode)
        self.assertIn("VAULT_TOKEN", result.stderr)

    def test_k6_runbook_is_scoped_and_uses_repo_relative_live_paths(self):
        path = REPO_ROOT / "tests" / "performance" / "k6" / "RUNBOOK.md"
        text = path.read_text(encoding="utf-8")
        top = text[:text.index("## Status")]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", top)
        self.assertIn("BUKAN status live", top)
        for forbidden in (
            "/auth/realms",
            "gateway-dev.payu.fajjjar.my.id",
            "/home/ubuntu/payu",
            "customer1/password123",
            "/actuator/health",
        ):
            self.assertNotIn(forbidden, text)
        for token in (
            "/realms/payu/.well-known/openid-configuration",
            "/realms/payu/protocol/openid-connect/token",
            "/q/health",
            "sso-dev.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com",
            "KEYCLOAK_CUSTOMER_PASSWORD",
            "infrastructure/local/podman/containers/manage-podman.sh",
        ):
            self.assertIn(token, text)
        self.assertTrue((REPO_ROOT / "infrastructure" / "local" / "podman" / "containers"
                         / "manage-podman.sh").is_file())
        self.assertTrue((REPO_ROOT / "tests" / "performance" / "k6" / "config.local.js").is_file())

    def test_k6_perf_configs_have_no_hardcoded_credentials(self):
        forbidden = (
            "P@ssw0rd123",
            "TestPassword123!",
            "password123",
            "pass123",
            "SecurePass123!",
            "BaselinePass123!",
            "AuthTestPass123!",
            "Test1234!",
            "payu-backend-d3v-0nly",
            "payu-gateway-secret-dev-only",
        )
        for base in ("tests/performance/k6", "tests/performance/k6-baseline"):
            for path in (REPO_ROOT / base).rglob("*"):
                if not path.is_file() or path.suffix.lower() not in {".js", ".md", ".json"}:
                    continue
                text = path.read_text(encoding="utf-8", errors="ignore")
                for token in forbidden:
                    self.assertNotIn(token, text, f"{path.relative_to(REPO_ROOT)}: {token}")

        for rel in (
            "tests/performance/k6/config.js",
            "tests/performance/k6/config.local.js",
        ):
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertIn("__ENV.K6_EXISTING_TEST_PASSWORD", text, rel)
            self.assertNotIn("password: __ENV.K6_EXISTING_TEST_PASSWORD ||", text, rel)
        for rel in ("tests/performance/k6/smoke-test.js", "tests/performance/k6/load-test.js"):
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertIn("K6_EXISTING_TEST_PASSWORD", text, rel)
            self.assertIn("required", text, rel)
        auth = (REPO_ROOT / "tests/performance/k6/lib/auth.js").read_text(encoding="utf-8")
        self.assertIn("password: __ENV.K6_TEST_PASSWORD", auth)

        guide = (REPO_ROOT / "tests/performance/k6/CRUD_TESTS_GUIDE.md").read_text(encoding="utf-8")
        self.assertIn("cd tests/performance/k6", guide)
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", guide)
        self.assertIn("K6_EXISTING_TEST_PASSWORD", guide)
        self.assertNotIn("/home/ubuntu/payu", guide)
        self.assertNotIn("kubectl ", guide)

        for rel in ("tests/performance/k6/README.md", "tests/performance/k6/RUNBOOK.md"):
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertIn("K6_EXISTING_TEST_PASSWORD", text, rel)

    def test_e2e_crud_and_seed_scripts_require_env_credentials(self):
        forbidden = (
            "P@ssw0rd123",
            "Test1234!",
            "payu-backend-d3v-0nly",
            "admin-password-2026!",
        )
        scan = [
            *sorted((REPO_ROOT / "scripts" / "e2e").glob("*.sh")),
            REPO_ROOT / "scripts" / "e2e" / "README.md",
            REPO_ROOT / "scripts" / "crud-test.sh",
            REPO_ROOT / "scripts" / "crud-full-test.sh",
            REPO_ROOT / "scripts" / "setup" / "seed-data.sh",
            REPO_ROOT / "scripts" / "setup" / "setup-dev.sh",
        ]
        for path in scan:
            text = path.read_text(encoding="utf-8")
            for token in forbidden:
                self.assertNotIn(token, text, f"{path.relative_to(REPO_ROOT)}: {token}")

        env_sh = (REPO_ROOT / "scripts" / "e2e" / "env.sh").read_text(encoding="utf-8")
        self.assertIn("E2E_CUSTOMER_PASSWORD:?", env_sh)
        for path in sorted((REPO_ROOT / "scripts" / "e2e").glob("*.sh")):
            if path.name == "env.sh":
                continue
            text = path.read_text(encoding="utf-8")
            if "openid-connect/token" in text:
                self.assertIn("E2E_CUSTOMER_PASSWORD", text, path.name)

        for rel in ("scripts/crud-test.sh", "scripts/crud-full-test.sh"):
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertIn("KEYCLOAK_CLIENT_SECRET:?", text, rel)
            self.assertIn("E2E_CUSTOMER_PASSWORD:?", text, rel)

        seed = (REPO_ROOT / "scripts" / "setup" / "seed-data.sh").read_text(encoding="utf-8")
        self.assertIn("KEYCLOAK_TEST_USER_PASSWORD:?", seed)
        self.assertIn("infrastructure/platform/identity/keycloak/payu-realm-export.json", seed)
        self.assertNotIn("@infrastructure/keycloak/payu-realm-export.json", seed)
        self.assertTrue(
            (REPO_ROOT / "infrastructure" / "platform" / "identity" / "keycloak"
             / "payu-realm-export.json").is_file()
        )
        self.assertIn("--verify|-v)", seed)
        verify_fn = seed.split("verify_seed_data() {", 1)[1].split("\n}\n", 1)[0]
        self.assertIn("KEYCLOAK_ADMIN_PASSWORD:?", verify_fn)
        self.assertNotIn("KEYCLOAK_ADMIN_PWD", verify_fn)
        env = dict(os.environ)
        env["POSTGRES_PASSWORD"] = "dummy"
        env["KEYCLOAK_TEST_USER_PASSWORD"] = "dummy"
        env["KEYCLOAK_URL"] = "http://127.0.0.1:1"
        env.pop("KEYCLOAK_ADMIN_PASSWORD", None)
        result = subprocess.run(
            ["bash", str(REPO_ROOT / "scripts" / "setup" / "seed-data.sh"), "--verify"],
            cwd=REPO_ROOT,
            env=env,
            capture_output=True,
            text=True,
            timeout=30,
            check=False,
        )
        self.assertNotEqual(0, result.returncode)
        self.assertIn("KEYCLOAK_ADMIN_PASSWORD", result.stderr)
        self.assertNotIn("Verifying database records", result.stdout + result.stderr)
        readme = (REPO_ROOT / "scripts" / "e2e" / "README.md").read_text(encoding="utf-8")
        for token in ("E2E_CUSTOMER_PASSWORD", "KEYCLOAK_ADMIN_PASSWORD"):
            self.assertIn(token, readme)

    def test_simulators_health_script_decoupled_from_auth_env(self):
        path = REPO_ROOT / "scripts" / "e2e" / "simulators.sh"
        text = path.read_text(encoding="utf-8")
        self.assertNotIn("env.sh", text)
        self.assertNotIn("E2E_CUSTOMER_PASSWORD", text)
        self.assertNotIn("E2E_SECRET_FILE", text)
        self.assertIn('PAYU_ENV="${PAYU_ENV:-payu-dev}"', text)
        for env in ("payu-dev", "payu-sit", "payu-uat", "payu-preprod"):
            self.assertIn(env, text)
        env = dict(os.environ)
        env.pop("E2E_CUSTOMER_PASSWORD", None)
        env["PAYU_ENV"] = "payu-bogus"
        result = subprocess.run(
            ["bash", str(path)],
            cwd=REPO_ROOT,
            env=env,
            capture_output=True,
            text=True,
            timeout=30,
            check=False,
        )
        self.assertNotEqual(0, result.returncode)
        self.assertIn("unknown PAYU_ENV=payu-bogus", result.stderr)
        self.assertNotIn("E2E_CUSTOMER_PASSWORD", result.stderr)

    def test_api_portal_e2e_script_decoupled_from_auth_env(self):
        path = REPO_ROOT / "scripts" / "e2e" / "api-portal.sh"
        text = path.read_text(encoding="utf-8")
        self.assertNotIn("env.sh", text)
        self.assertNotIn("E2E_CUSTOMER_PASSWORD", text)
        self.assertNotIn("E2E_SECRET_FILE", text)
        self.assertIn('PAYU_ENV="${PAYU_ENV:-payu-dev}"', text)
        for env_name in ("payu-dev", "payu-sit", "payu-uat", "payu-preprod"):
            self.assertIn(env_name, text)
        env = dict(os.environ)
        env.pop("E2E_CUSTOMER_PASSWORD", None)
        env["PAYU_ENV"] = "payu-bogus"
        result = subprocess.run(
            ["bash", str(path)],
            cwd=REPO_ROOT,
            env=env,
            capture_output=True,
            text=True,
            timeout=30,
            check=False,
        )
        self.assertNotEqual(0, result.returncode)
        self.assertIn("unknown PAYU_ENV=payu-bogus", result.stderr)
        self.assertNotIn("E2E_CUSTOMER_PASSWORD", result.stderr)

    def test_e2e_env_uses_live_sandbox_hosts(self):
        env_sh = (REPO_ROOT / "scripts" / "e2e" / "env.sh").read_text(encoding="utf-8")
        for host in (
            "sso-dev.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com",
            "payu-dev.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com",
            "sso-sit.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com",
            "app-sit.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com",
            "sso-uat.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com",
            "app-uat.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com",
            "sso-preprod.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com",
            "app-preprod.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com",
        ):
            self.assertIn(host, env_sh)
        self.assertNotIn("fajjjar", env_sh)
        for path in sorted((REPO_ROOT / "scripts" / "e2e").glob("*.sh")):
            text = path.read_text(encoding="utf-8")
            self.assertNotIn("apps.payu.ocp.fajjjar.my.id", text, path.name)
            self.assertNotIn("payu-product-payu-apicast-production.apps.payu.ocp", text, path.name)
        readme = (REPO_ROOT / "scripts" / "e2e" / "README.md").read_text(encoding="utf-8")
        self.assertNotIn("fajjjar", readme)
        self.assertIn("sso-dev.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com", readme)
        self.assertIn("APIcast", readme)

    def test_k6_readme_uses_live_sso_paths(self):
        path = REPO_ROOT / "tests" / "performance" / "k6" / "README.md"
        text = path.read_text(encoding="utf-8")
        self.assertNotIn("keycloak-dev.payu.fajjjar.my.id", text)
        self.assertNotIn("gateway-dev.payu.fajjjar.my.id", text)
        self.assertNotIn("/auth/realms", text)
        self.assertIn("/realms/payu/.well-known/openid-configuration", text)
        self.assertIn("sso-dev.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com", text)


if __name__ == "__main__":
    unittest.main()
