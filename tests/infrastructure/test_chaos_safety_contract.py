"""Static safety contract for Litmus/Krkn manifests (single shared cluster)."""

import re
import unittest
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
CHAOS_ROOT = REPO_ROOT / "infrastructure" / "platform" / "chaos"
SECURITY_CHAOS = REPO_ROOT / "infrastructure" / "platform" / "security" / "chaos"
LITMUS_DIR = REPO_ROOT / "infrastructure" / "platform" / "security" / "litmus"


def _yaml_files(*roots):
    for root in roots:
        yield from root.rglob("*.yaml")


class ChaosSafetyContractTest(unittest.TestCase):
    def test_no_prod_or_legacy_payu_cid_chaos_overlays(self):
        overlays = CHAOS_ROOT / "overlays"
        self.assertFalse((overlays / "payu").exists())
        self.assertFalse((overlays / "payu-cid").exists())
        for env in ("payu-sit", "payu-uat", "payu-preprod"):
            self.assertTrue((overlays / env / "kustomization.yaml").is_file(), env)

    def test_no_chaos_resources_target_production_or_legacy_namespaces(self):
        forbidden = re.compile(
            r"^(\s*namespace:\s*['\"]?(payu|payu-cid)['\"]?\s*$"
            r"|\s*appns:\s*['\"]?(payu|payu-cid)['\"]?\s*$"
            r"|\s*name:\s*['\"]?payu(-cid)?-chaos['\"]?\s*$)"
        )
        offenders = []
        for path in _yaml_files(CHAOS_ROOT, SECURITY_CHAOS, LITMUS_DIR):
            lines = path.read_text(encoding="utf-8", errors="ignore").splitlines()
            for lineno, line in enumerate(lines, 1):
                if forbidden.search(line):
                    offenders.append(f"{path.relative_to(REPO_ROOT)}:{lineno}: {line.strip()}")
        self.assertEqual(offenders, [], "\n".join(offenders))

    def test_litmus_scc_does_not_grant_prod_or_legacy_accounts(self):
        scc = (LITMUS_DIR / "scc.yaml").read_text(encoding="utf-8")
        users = re.findall(r"^\s*-\s*(system:serviceaccount:\S+)\s*$", scc, re.M)
        self.assertIn("system:serviceaccount:payu-preprod:litmus-admin", users)
        self.assertIn("system:serviceaccount:payu-sit:litmus-admin", users)
        self.assertIn("system:serviceaccount:payu-uat:litmus-admin", users)
        for user in users:
            self.assertNotIn("system:serviceaccount:payu:", user)
            self.assertNotIn("system:serviceaccount:payu-cid:", user)
        self.assertNotIn("system:serviceaccount:payu-preprod:kraken-chaos", users)

    def test_chaos_verify_script_enforces_zero_prod_chaos(self):
        script = (REPO_ROOT / "scripts" / "chaos-verify.sh").read_text(encoding="utf-8")
        self.assertIn("3b) Zero chaos in production (payu)", script)
        self.assertIn("oc get chaosengine,chaosexperiment,chaosresult -n payu", script)
        self.assertIn("system:serviceaccount:(payu|payu-cid):", script)
        self.assertNotIn("for NS in payu-sit payu-uat payu-preprod payu;", script)
        self.assertNotIn("for NS in payu-preprod payu;", script)


if __name__ == "__main__":
    unittest.main()
