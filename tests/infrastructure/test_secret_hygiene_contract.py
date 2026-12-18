"""Static + fail-fast contract for credential redaction in scripts."""

import os
import subprocess
import unittest
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]

KEYCLOAK_SECRET = "EONue" + "7dM1Zx4_Q=="
VAULT_SECRET = "payu-root-" + "token-2026-lab"


class SecretHygieneContractTest(unittest.TestCase):
    def test_redacted_literals_absent_from_repo_docs_scripts(self):
        roots = ("scripts", "tests/infrastructure", "infrastructure", "docs/operations", "docs/guides", "docs/roadmap", "docs/architecture")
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
        self.assertIn("KEYCLOAK_ADMIN_PASSWORD:?", text)
        self.assertIn("KEYCLOAK_URL:-http://localhost:8099", text)
        self.assertIn("KEYCLOAK_ADMIN_USERNAME:-admin", text)
        self.assertIn("KEYCLOAK_REALM:-payu", text)
        self.assertIn("/realms/master/protocol/openid-connect/token", text)
        self.assertIn("/admin/realms/${REALM}/users", text)
        self.assertNotIn("/auth/realms", text)
        self.assertNotIn("/auth/admin/realms", text)
        self.assertNotIn("keycloak-dev.payu.fajjjar.my.id", text)

        env = {k: v for k, v in os.environ.items() if k != "KEYCLOAK_ADMIN_PASSWORD"}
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
        self.assertIn("KEYCLOAK_ADMIN_PASSWORD", result.stderr)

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

    def test_k6_readme_uses_live_sso_paths(self):
        path = REPO_ROOT / "tests" / "performance" / "k6" / "README.md"
        text = path.read_text(encoding="utf-8")
        self.assertNotIn("keycloak-dev.payu.fajjjar.my.id", text)
        self.assertNotIn("gateway-dev.payu.fajjjar.my.id", text)
        self.assertNotIn("/auth/realms", text)
        self.assertIn("/realms/payu/.well-known/openid-configuration", text)
        self.assertIn("sso-dev.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com", text)


if __name__ == "__main__":
    unittest.main()
