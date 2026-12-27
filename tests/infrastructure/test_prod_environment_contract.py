"""Static contract for production (payu) workload image pins."""

import re
import unittest
from pathlib import Path

import yaml

REPO_ROOT = Path(__file__).resolve().parents[2]
PROD_OVERLAY = REPO_ROOT / "infrastructure/workloads/overlays/payu-prod"
ROOT = PROD_OVERLAY / "kustomization.yaml"


def _load(path):
    return yaml.safe_load(path.read_text(encoding="utf-8"))


class ProdEnvironmentContractTest(unittest.TestCase):
    def test_root_images_are_digest_pinned_to_prod_namespace(self):
        doc = _load(ROOT)
        images = doc.get("images", [])
        self.assertEqual(29, len(images))
        for entry in images:
            self.assertTrue(entry["newName"].startswith(
                "image-registry.openshift-image-registry.svc:5000/payu/"), entry)
            self.assertRegex(entry.get("digest", ""), r"^sha256:[0-9a-f]{64}$")
            self.assertNotIn("newTag", entry)

    def test_prod_overlays_use_sandbox_cluster_domain(self) -> None:
        domain = "apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com"
        expected_files = {
            "infrastructure/platform/identity/overlays/prod/kustomization.yaml": [
                f"https://sso-prod.{domain}",
                f"https://app-prod.{domain}",
            ],
            "infrastructure/platform/messaging/overlays/prod/kustomization.yaml": [
                f"payu-kafka-console-payu.{domain}",
            ],
            "infrastructure/workloads/overlays/payu-prod/kustomization.yaml": [
                f"https://sso-prod.{domain}",
                f"https://app-prod.{domain}",
            ],
            "infrastructure/workloads/overlays/payu-prod/gateway-route.yaml": [
                f"gateway-prod.{domain}",
            ],
            "infrastructure/workloads/overlays/payu-prod/sso-route.yaml": [
                f"sso-prod.{domain}",
            ],
            "infrastructure/workloads/overlays/payu-prod/web-app/kustomization.yaml": [
                f"https://sso-prod.{domain}",
            ],
            "infrastructure/workloads/overlays/payu-prod/account-service/kustomization.yaml": [
                f"https://sso-prod.{domain}",
            ],
        }
        stale = (
            "sso-prod.apps.fajjjar.my.id",
            "www.payu.fajjjar.my.id",
            "gateway.payu.fajjjar.my.id",
            "sso.apps.fajjjar.my.id",
            "payu-kafka-console-payu.apps.payu.ocp.fajjjar.my.id",
            "https://payu.fajjjar.my.id",
        )
        for rel, needles in expected_files.items():
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            for needle in needles:
                self.assertIn(needle, text, f"{rel}: missing {needle}")
            for old in stale:
                self.assertNotIn(old, text, f"{rel}: stale {old}")

    def test_auth_service_prod_preprod_use_local_keycloak_and_web_client_env(self) -> None:
        expected = {
            "infrastructure/workloads/overlays/payu-prod/kustomization.yaml": "payu",
            "infrastructure/workloads/overlays/payu-prod/auth-service/kustomization.yaml": "payu",
            "infrastructure/workloads/overlays/payu-preprod/kustomization.yaml": "payu-preprod",
            "infrastructure/workloads/overlays/payu-preprod/auth-service/kustomization.yaml": "payu-preprod",
        }
        for rel, ns in expected.items():
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertIn(
                f"http://payu-keycloak-service.{ns}.svc.cluster.local:8080", text, rel
            )
            self.assertIn("PAYU_KEYCLOAK_WEB_CLIENT_ID", text, rel)
            self.assertIn("PAYU_KEYCLOAK_WEB_CLIENT_SECRET", text, rel)
            self.assertIn("payu-web-client-secret", text, rel)

    def test_quarkus_services_prod_preprod_use_local_keycloak_auth_server_url(self) -> None:
        expected = {
            "infrastructure/workloads/overlays/payu-prod/kustomization.yaml": "payu",
            "infrastructure/workloads/overlays/payu-prod/gateway-service/kustomization.yaml": "payu",
            "infrastructure/workloads/overlays/payu-prod/api-portal-service/kustomization.yaml": "payu",
            "infrastructure/workloads/overlays/payu-prod/notification-service/kustomization.yaml": "payu",
            "infrastructure/workloads/overlays/payu-preprod/kustomization.yaml": "payu-preprod",
            "infrastructure/workloads/overlays/payu-preprod/gateway-service/kustomization.yaml": "payu-preprod",
            "infrastructure/workloads/overlays/payu-preprod/api-portal-service/kustomization.yaml": "payu-preprod",
            "infrastructure/workloads/overlays/payu-preprod/notification-service/kustomization.yaml": "payu-preprod",
        }
        for rel, ns in expected.items():
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertIn(
                f"http://payu-keycloak-service.{ns}.svc.cluster.local:8080/realms/payu",
                text,
                rel,
            )

    def test_prod_data_overlay_provides_resp_redis_for_velocity_guard(self) -> None:
        overlay = REPO_ROOT / "infrastructure/platform/data/overlays/prod"
        kustomization = (overlay / "kustomization.yaml").read_text(encoding="utf-8")
        self.assertIn("redis-standalone.yaml", kustomization)
        redis = (overlay / "redis-standalone.yaml").read_text(encoding="utf-8")
        self.assertIn("name: payu-cache-resp", redis)
        self.assertIn("port: 11222", redis)
        self.assertIn("name: payu-cache-credentials", redis)
        self.assertIn("app.kubernetes.io/component: database", redis)

    def test_per_service_images_are_digest_pinned_to_prod_namespace(self):
        dirs = sorted(p for p in PROD_OVERLAY.iterdir() if (p / "kustomization.yaml").is_file())
        self.assertEqual(30, len(dirs))
        for service_dir in dirs:
            doc = _load(service_dir / "kustomization.yaml")
            images = doc.get("images", [])
            self.assertEqual(1, len(images), service_dir.name)
            entry = images[0]
            self.assertIn(f"/payu/{service_dir.name}", entry["newName"], service_dir.name)
            self.assertRegex(entry.get("digest", ""), r"^sha256:[0-9a-f]{64}$", service_dir.name)
            self.assertNotIn("newTag", entry, service_dir.name)
            self.assertTrue(
                re.match(r"image-registry\.openshift-image-registry\.svc:5000/payu-dev/", entry["name"]),
                service_dir.name,
            )


if __name__ == "__main__":
    unittest.main()
