"""Static contract for script entrypoints after the scripts/<group>/ refactor."""

import subprocess
import unittest
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]


class ScriptPathsContractTest(unittest.TestCase):
    def test_nested_scripts_resolve_repo_root(self):
        nested = (
            "scripts/validation/pre-commit-check.sh",
            "scripts/validation/validate-skills.sh",
            "scripts/setup/setup-dev.sh",
            "scripts/setup/seed-data.sh",
            "scripts/setup/setup.sh",
            "scripts/podman/build-all-podman.sh",
            "scripts/podman/build-service-podman.sh",
            "scripts/podman/scan-images-podman.sh",
        )
        for rel in nested:
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertNotIn('BASH_SOURCE[0]}")/.." && pwd', text, rel)
            self.assertNotIn('dirname "$0")/.."', text, rel)
            self.assertNotIn('PROJECT_ROOT="$(cd "$SCRIPT_DIR/../"', text, rel)

        pre_commit = (REPO_ROOT / "scripts/validation/pre-commit-check.sh").read_text(encoding="utf-8")
        self.assertIn('BASH_SOURCE[0]}")/../.." && pwd', pre_commit)
        self.assertIn("scripts/validation/validate-skills.sh", pre_commit)
        self.assertTrue((REPO_ROOT / "scripts/validation/validate-skills.sh").is_file())

        validate_skills = (REPO_ROOT / "scripts/validation/validate-skills.sh").read_text(encoding="utf-8")
        self.assertIn('BASH_SOURCE[0]}")/../.." && pwd', validate_skills)
        self.assertIn('.agents/skills/REGISTRY.yaml', validate_skills)
        self.assertTrue((REPO_ROOT / ".agents/skills/REGISTRY.yaml").is_file())
        result = subprocess.run(
            ["bash", "scripts/validation/validate-skills.sh"],
            cwd=REPO_ROOT,
            capture_output=True,
            text=True,
            timeout=60,
            check=False,
        )
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)

        for rel in (
            "scripts/podman/build-all-podman.sh",
            "scripts/podman/build-service-podman.sh",
            "scripts/podman/scan-images-podman.sh",
        ):
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertIn('$SCRIPT_DIR/../.."', text, rel)

        build_service = (REPO_ROOT / "scripts/podman/build-service-podman.sh").read_text(encoding="utf-8")
        self.assertIn("infrastructure/local/quadlet", build_service)
        self.assertNotIn('"$PROJECT_ROOT/infrastructure/quadlet"', build_service)
        self.assertTrue((REPO_ROOT / "infrastructure/local/quadlet").is_dir())

    def test_usage_paths_match_moved_scripts(self):
        expected = {
            "scripts/setup/setup.sh": ["./scripts/setup/setup.sh"],
            "scripts/setup/setup-dev.sh": ["./scripts/setup/setup-dev.sh", "./scripts/setup/setup.sh"],
            "scripts/setup/verify-env.sh": [
                "./scripts/setup/verify-env.sh",
                "./scripts/setup/setup.sh",
                "./scripts/setup/setup-dev.sh",
            ],
            "scripts/setup/seed-data.sh": ["./scripts/setup/seed-data.sh"],
            "scripts/validation/validate-api.sh": ["./scripts/validation/validate-api.sh"],
            "scripts/validation/validate-openapi.py": ["./scripts/validation/validate-openapi.py"],
            "scripts/testing/run-e2e-container.sh": ["./scripts/testing/run-e2e-container.sh"],
            "scripts/podman/podman-aliases.sh": ["scripts/podman/podman-aliases.sh"],
        }
        for rel, tokens in expected.items():
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            for token in tokens:
                self.assertIn(token, text, f"{rel}: {token}")
            self.assertTrue((REPO_ROOT / rel).is_file())

        legacy = (
            "./scripts/setup.sh",
            "./scripts/setup-dev.sh",
            "./scripts/verify-env.sh",
            "./scripts/seed-data.sh",
            "./scripts/validate-api.sh",
            "./scripts/validate-openapi.py",
            "./scripts/run-e2e-container.sh",
            "./setup.sh",
            "/home/ubuntu/payu/scripts/podman-aliases.sh",
            "scripts/validate-skills.sh",
        )
        nested = (
            "scripts/setup/setup.sh",
            "scripts/setup/setup-dev.sh",
            "scripts/setup/verify-env.sh",
            "scripts/setup/seed-data.sh",
            "scripts/validation/validate-api.sh",
            "scripts/validation/validate-openapi.py",
            "scripts/validation/pre-commit-check.sh",
            "scripts/testing/run-e2e-container.sh",
            "scripts/podman/podman-aliases.sh",
        )
        for rel in nested:
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            for token in legacy:
                self.assertNotIn(token, text, f"{rel}: stale {token}")


if __name__ == "__main__":
    unittest.main()
