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
