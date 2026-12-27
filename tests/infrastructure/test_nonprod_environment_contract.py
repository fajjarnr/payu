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
SANDBOX_DOMAIN = "apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com"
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

    def test_per_service_workload_images_match_root_pins(self):
        for env, env_dir in ENVS.items():
            root = _load(f"infrastructure/workloads/overlays/{env_dir}/kustomization.yaml")
            root_by_name = {i["newName"].split("/")[-1]: i for i in root["images"]}
            dirs = sorted(
                p for p in (REPO_ROOT / "infrastructure/workloads/overlays" / env_dir).iterdir()
                if (p / "kustomization.yaml").is_file()
            )
            self.assertEqual(EXPECTED_SERVICES, len(dirs), env_dir)
            for service_dir in dirs:
                doc = _load(str(service_dir / "kustomization.yaml"))
                images = doc.get("images", [])
                self.assertEqual(1, len(images), f"{env_dir}/{service_dir.name}")
                entry = images[0]
                name = service_dir.name
                self.assertIn(f"/{env_dir}/{name}", entry["newName"], f"{env_dir}/{name}")
                self.assertRegex(entry.get("digest", ""), r"^sha256:[0-9a-f]{64}$", f"{env_dir}/{name}")
                self.assertNotIn("newTag", entry, f"{env_dir}/{name}")
                self.assertEqual(root_by_name[name]["digest"], entry["digest"], f"{env_dir}/{name}")

    def test_dev_per_service_tags_match_root_pins(self):
        env_dir = "payu-dev"
        root = _load(f"infrastructure/workloads/overlays/{env_dir}/kustomization.yaml")
        root_by_name = {i["newName"].split("/")[-1]: i for i in root["images"]}
        dirs = sorted(
            p for p in (REPO_ROOT / "infrastructure/workloads/overlays" / env_dir).iterdir()
            if (p / "kustomization.yaml").is_file()
        )
        self.assertEqual(EXPECTED_SERVICES, len(dirs), env_dir)
        for service_dir in dirs:
            entry = _load(str(service_dir / "kustomization.yaml"))["images"][0]
            name = service_dir.name
            self.assertEqual(root_by_name[name].get("newTag"), entry.get("newTag"), f"{env_dir}/{name}")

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

    def test_nonprod_root_overlays_delete_hpa_and_pdb(self):
        import re

        expected = {
            "sit": {"partner-service-hpa": True, "partner-service-pdb": True},
            "uat": {"partner-service-hpa": True, "partner-service-pdb": True},
            "preprod": {"partner-service-hpa": False, "partner-service-pdb": False},
        }
        for env, env_dir in ENVS.items():
            doc = _load(f"infrastructure/workloads/overlays/{env_dir}/kustomization.yaml")
            delete_targets = {}
            for patch in doc.get("patches", []):
                target = patch.get("target") or {}
                body = patch.get("patch") or ""
                if "$patch: delete" in body and target.get("kind") in (
                    "HorizontalPodAutoscaler",
                    "PodDisruptionBudget",
                ):
                    delete_targets[target["kind"]] = target.get("name", "")
            for kind, (other_sample, partner_sample) in {
                "HorizontalPodAutoscaler": ("account-service-hpa", "partner-service-hpa"),
                "PodDisruptionBudget": ("account-service-pdb", "partner-service-pdb"),
            }.items():
                self.assertIn(kind, delete_targets, env)
                regex = delete_targets[kind]
                self.assertTrue(re.fullmatch(regex, other_sample) is not None, (env, kind, regex))
                matched = re.fullmatch(regex, partner_sample) is not None
                self.assertEqual(matched, expected[env][partner_sample], (env, kind, regex))
        preprod_text = (REPO_ROOT / "infrastructure/workloads/overlays/payu-preprod/kustomization.yaml").read_text(encoding="utf-8")
        self.assertIn("PARTNER-PROD-007: HPA min 3 max 10, PDB minAvailable 2 for preprod", preprod_text)
        self.assertIn("name: partner-service-hpa", preprod_text)
        self.assertIn("minReplicas: 3", preprod_text)
        self.assertIn("maxReplicas: 10", preprod_text)
        self.assertIn("name: partner-service-pdb", preprod_text)
        self.assertIn("minAvailable: 2", preprod_text)

    def test_barman_pitr_and_scheduled_backups_enabled(self):
        prefixes = {"dev": "payu-dev", "sit": "payu-sit", "uat": "payu-uat",
                    "preprod": "payu-preprod", "prod": "payu-prod"}
        for env, prefix in prefixes.items():
            resources = _load(f"infrastructure/platform/data/overlays/{env}/kustomization.yaml")["resources"]
            self.assertIn("objectstore.yaml", resources, env)
            self.assertIn("scheduled-backup.yaml", resources, env)
            store = _load(f"infrastructure/platform/data/overlays/{env}/objectstore.yaml")
            cfg = store["spec"]["configuration"]
            self.assertEqual(f"s3://payu-database-backups-869675794759-9l5kc/{prefix}", cfg["destinationPath"], env)
            self.assertEqual("https://s3.us-east-2.amazonaws.com", cfg["endpointURL"], env)
            self.assertEqual("aws_access_key_id", cfg["s3Credentials"]["accessKeyId"]["key"], env)
            self.assertEqual("aws_secret_access_key", cfg["s3Credentials"]["secretAccessKey"]["key"], env)
            schedules = {
                doc["metadata"]["name"]: doc["spec"]
                for doc in yaml.safe_load_all(
                    (REPO_ROOT / f"infrastructure/platform/data/overlays/{env}/scheduled-backup.yaml").read_text(encoding="utf-8")
                )
                if doc
            }
            self.assertEqual("volumeSnapshot", schedules["payu-database-daily"]["method"], env)
            barman = schedules["payu-database-barman-daily"]
            self.assertEqual("plugin", barman["method"], env)
            self.assertEqual("barman-cloud.cloudnative-pg.io", barman["pluginConfiguration"]["name"], env)
            self.assertEqual(
                "payu-database-backup",
                barman["pluginConfiguration"]["parameters"]["barmanObjectName"],
                env,
            )
        base_cluster = yaml.safe_load(
            (REPO_ROOT / "infrastructure/platform/data/cnpg/cnpg-cluster.yaml").read_text(encoding="utf-8")
        )
        self.assertTrue(base_cluster["spec"]["plugins"][0]["enabled"])
        cluster_config = _load("infrastructure/foundation/cluster-config/kustomization.yaml")["resources"]
        self.assertIn("db-backup-credentials.yaml", cluster_config)
        requests = [doc for doc in yaml.safe_load_all(
            (REPO_ROOT / "infrastructure/foundation/cluster-config/db-backup-credentials.yaml").read_text(encoding="utf-8")
        ) if doc]
        self.assertEqual(5, len(requests))
        self.assertEqual(
            {"payu-db-backup-dev", "payu-db-backup-sit", "payu-db-backup-uat",
             "payu-db-backup-preprod", "payu-db-backup-prod"},
            {doc["metadata"]["name"] for doc in requests},
        )


if __name__ == "__main__":
    unittest.main()
