"""Static contract for non-prod (SIT/UAT/PREPROD) environment overlays."""

import unittest
from pathlib import Path

import yaml

REPO_ROOT = Path(__file__).resolve().parents[2]
ENVS = {
    "sit": "payu-sit",
    "uat": "payu-uat",
    "preprod": "payu-preprod",
}
SANDBOX_DOMAIN = "apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com"
OLD_DOMAINS = ("apps.payu.ocp.fajjjar.my.id", "apps.fajjjar.my.id", "preprod.payu.fajjjar.my.id")
EXPECTED_SERVICES = 30


def _load(rel):
    return yaml.safe_load((REPO_ROOT / rel).read_text(encoding="utf-8"))


class NonProdEnvironmentContractTest(unittest.TestCase):
    def test_root_workload_overlays_include_account_service(self):
        for env_dir in ENVS.values():
            resources = _load(f"infrastructure/workloads/overlays/{env_dir}/kustomization.yaml")["resources"]
            self.assertIn("../../base/account-service", resources, env_dir)
            self.assertIn("../../base", resources, env_dir)

    def test_workload_images_are_pinned_per_env_namespace(self):
        for env, env_dir in ENVS.items():
            images = _load(f"infrastructure/workloads/overlays/{env_dir}/kustomization.yaml")["images"]
            self.assertEqual(len(images), EXPECTED_SERVICES, env_dir)
            names = sorted(i["newName"].split("/")[-1] for i in images)
            self.assertEqual(len(set(names)), EXPECTED_SERVICES, env_dir)
            for entry in images:
                self.assertIn(f"/{env_dir}/", entry["newName"], env_dir)
                self.assertRegex(entry.get("digest", ""), r"^sha256:[0-9a-f]{64}$", env_dir)
                self.assertNotIn("newTag", entry, env_dir)

    def test_nonprod_overlays_use_sandbox_cluster_domain(self):
        for env, env_dir in ENVS.items():
            roots = [
                f"infrastructure/workloads/overlays/{env_dir}/kustomization.yaml",
                f"infrastructure/platform/identity/overlays/{env}/kustomization.yaml",
                f"infrastructure/platform/identity/overlays/{env}/sso-route.yaml",
            ]
            for rel in roots:
                text = (REPO_ROOT / rel).read_text(encoding="utf-8")
                self.assertIn(SANDBOX_DOMAIN, text, rel)
                for old in OLD_DOMAINS:
                    self.assertNotIn(old, text, f"{rel} still contains {old}")

    def test_fresh_bootstrap_keeps_barman_plugin_disabled(self):
        for env in ("sit", "uat", "preprod"):
            text = (REPO_ROOT / f"infrastructure/platform/data/overlays/{env}/kustomization.yaml").read_text(encoding="utf-8")
            if env in ("sit", "uat"):
                self.assertTrue("enabled: false" in text or "value: false" in text, env)
                self.assertNotIn("enabled: true", text, env)
                self.assertNotIn("value: true", text, env)
        preprod_resources = _load("infrastructure/platform/data/overlays/preprod/kustomization.yaml")["resources"]
        self.assertNotIn("objectstore.yaml", preprod_resources)
        base_cluster = yaml.safe_load(
            (REPO_ROOT / "infrastructure/platform/data/cnpg/cnpg-cluster.yaml").read_text(encoding="utf-8")
        )
        self.assertFalse(base_cluster["spec"]["plugins"][0]["enabled"])


if __name__ == "__main__":
    unittest.main()
