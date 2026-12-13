"""Static contract: SERVICES.md coverage table vs the filesystem (loop 194).

The "Services Requiring Immediate Test Coverage" table in
docs/roadmap/SERVICES.md is an old audit snapshot (its own note says
not to use it as current status), but its falsifiable claims — a
module exists, a test column is ZERO, a service is "Unit only" —
drifted silently (loop-48 errata caught only outbox/saga/ab-testing;
lending/fx/cms/statement ZERO-integration claims were wrong too).
A future loop chasing those rows would waste its budget, so this
contract pins the falsifiable claims against the tree:

- every row's module exists (backend/<name> or backend/shared/<name>)
- a unit cell containing ZERO implies zero Java files under src/test
- an integration cell containing ZERO implies zero *IntegrationTest.java
- a unit cell of "Unit only" implies zero *IntegrationTest.java

Subjective cells ("Minimal", "Full", priorities) are NOT pinned —
only claims a filesystem walk can decide. Counts are not pinned
either (they rot); only ZERO-vs-nonzero equivalence.
"""

import re
import unittest
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
SERVICES_MD = REPO_ROOT / "docs" / "roadmap" / "SERVICES.md"

ROW_RE = re.compile(r"^\|\s*`([^`]+)`\s*\|([^|]*)\|([^|]*)\|", re.MULTILINE)


def _coverage_rows():
    text = SERVICES_MD.read_text(encoding="utf-8")
    start = text.index("Services Requiring Immediate Test Coverage")
    end = text.index("Errata", start)
    return ROW_RE.findall(text[start:end])


def _module_dir(name):
    for base in (REPO_ROOT / "backend", REPO_ROOT / "backend" / "shared"):
        candidate = base / name
        if candidate.is_dir():
            return candidate
    return None


def _test_files(module):
    test_dir = module / "src" / "test"
    if not test_dir.is_dir():
        return []
    return list(test_dir.rglob("*.java"))


def _integration_files(module):
    return [f for f in _test_files(module) if f.name.endswith("IntegrationTest.java")]


class ServicesDocContractTest(unittest.TestCase):
    def test_every_row_names_an_existing_module(self):
        rows = _coverage_rows()
        self.assertTrue(rows, "coverage table not found / empty")
        for name, _unit, _it in rows:
            self.assertIsNotNone(
                _module_dir(name), f"{name}: row exists but no backend module directory"
            )

    def test_zero_claims_match_filesystem(self):
        for name, unit_cell, it_cell in _coverage_rows():
            module = _module_dir(name)
            if module is None:
                continue  # existence test above reports it
            if "ZERO" in unit_cell:
                self.assertEqual(
                    0, len(_test_files(module)),
                    f"{name}: unit cell claims ZERO but test files exist",
                )
            if "ZERO" in it_cell or "Unit only" in unit_cell:
                self.assertEqual(
                    0, len(_integration_files(module)),
                    f"{name}: integration/unit-only claim contradicts *IntegrationTest.java files",
                )

    def test_overview_rows_match_backend_tree(self):
        # Loop 195 characterization guard: the Services Overview table
        # (## Services Overview -> ## Service Details) must name exactly
        # the modules on disk — backend/* service dirs plus
        # backend/simulators/*. Adding/removing a module without a doc
        # row (or vice versa) turns this red.
        text = SERVICES_MD.read_text(encoding="utf-8")
        start = text.index("## Services Overview")
        end = text.index("## Service Details", start)
        rows = set(re.findall(r"^\| \*\*([^*]+)\*\*", text[start:end], re.MULTILINE))

        backend = REPO_ROOT / "backend"
        excluded = {"shared", "simulators"}
        expected = {
            d.name for d in backend.iterdir()
            if d.is_dir() and not d.name.startswith(".") and d.name not in excluded
        }
        expected.update(d.name for d in (backend / "simulators").iterdir() if d.is_dir())
        self.assertEqual(expected, rows)

    def test_commands_block_has_no_phantom_tooling(self):
        # Loop 195: the Test Commands block instructed ./mvnw (no mvnw
        # anywhere in backend/; system mvn is the build) and
        # `pytest --cov=src` (both Python pyprojects pin --cov=app).
        text = SERVICES_MD.read_text(encoding="utf-8")
        start = text.index("### Test Commands Quick Reference")
        end = text.index("### Test Categories", start)
        block = text[start:end]
        self.assertNotIn("./mvnw", block)
        self.assertNotIn("--cov=src", block)
        # Positive pins (loop-195 audit P3): negative-only checks pass
        # vacuously on an emptied block.
        self.assertIn("mvn test", block)
        self.assertIn("--cov=app", block)


if __name__ == "__main__":
    unittest.main()
