"""Static contract: GATEWAY_ARCH.md SIMP rows vs the filesystem (loop 195).

The SIMP table ("Yang Tetap Direkomendasikan Dihapus/Disederhanakan")
carried three falsifiable claims that had silently rotted:

- SIMP-001 recommended deleting `ab-testing-service`, a module
  deleted long ago (CHANGELOG records the whole-directory removal).
- SIMP-002 recommended deleting `GamificationService.java`, already
  executed (CHANGELOG removal entry + V5 drop migration; keep-set
  LoyaltyPointsService/CashbackService present).
- SIMP-003 named `investment-service` for robo-advisory, but the
  implementation lives in analytics-service while investment is
  verified robo-free — the recommendation pointed at the wrong
  service and read as already-done platform-wide.

This contract pins only what a filesystem walk can decide: closed
rows carry the file's GAP convention (~~ID~~ + ✅) AND their targets
are actually gone; the still-open SIMP-003 names the service that
actually hosts robo-advisory. Recommendation prose itself is not
pinned (judgment, not fact).
"""

import unittest
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
GATEWAY_ARCH = REPO_ROOT / "docs" / "roadmap" / "GATEWAY_ARCH.md"


def _simp_row(simp_id):
    text = GATEWAY_ARCH.read_text(encoding="utf-8")
    start = text.index("Yang Tetap Direkomendasikan Dihapus")
    end = text.index("Pertanyaan Arsitektur", start)
    for line in text[start:end].splitlines():
        if line.startswith("|") and simp_id in line:
            return line
    return None


def _cells(line):
    # | id | fitur | service | alasan | rekomendasi |
    return [c.strip() for c in line.strip().strip("|").split("|")]


class GatewayArchSimpContractTest(unittest.TestCase):
    def test_simp001_closed_historical_and_module_absent(self):
        row = _simp_row("SIMP-001")
        self.assertIsNotNone(row, "SIMP-001 row missing from SIMP table")
        self.assertIn("~~SIMP-001~~", row)
        self.assertIn("✅", row)
        self.assertFalse(
            (REPO_ROOT / "backend" / "ab-testing-service").exists(),
            "SIMP-001 closed but backend/ab-testing-service exists again",
        )

    def test_simp002_closed_historical_and_removal_evidence(self):
        row = _simp_row("SIMP-002")
        self.assertIsNotNone(row, "SIMP-002 row missing from SIMP table")
        self.assertIn("~~SIMP-002~~", row)
        self.assertIn("✅", row)

        promotion_src = REPO_ROOT / "backend" / "promotion-service" / "src"
        self.assertEqual(
            [], list(promotion_src.rglob("GamificationService.java")),
            "SIMP-002 closed but GamificationService.java exists again",
        )
        self.assertTrue(
            (promotion_src / "main" / "resources" / "db" / "migration"
             / "V5__drop_gamification_tables.sql").exists(),
            "SIMP-002 evidence migration V5 missing",
        )
        for keep in ("LoyaltyPointsService.java", "CashbackService.java"):
            self.assertTrue(
                list(promotion_src.rglob(keep)),
                f"SIMP-002 keep-set {keep} missing",
            )

    def test_simp003_targets_analytics_and_investment_is_robo_free(self):
        row = _simp_row("SIMP-003")
        self.assertIsNotNone(row, "SIMP-003 row missing from SIMP table")
        # Still OPEN (loop-195 audit P3): no completed markers, and the
        # endpoint the recommendation targets must still exist — if the
        # module is ever removed, SIMP-003 should flip to closed-historical
        # in the same change that deletes it.
        self.assertNotIn("~~SIMP-003~~", row)
        cells = _cells(row)
        self.assertEqual("`analytics-service`", cells[2])
        analytics_api = (REPO_ROOT / "backend" / "analytics-service" / "src"
                         / "app" / "api" / "v1" / "analytics.py").read_text(
                             encoding="utf-8", errors="ignore")
        self.assertIn('"/robo-advisory"', analytics_api)

        self.assertTrue(
            (REPO_ROOT / "backend" / "analytics-service" / "src" / "app"
             / "ml" / "robo_advisory.py").exists(),
            "robo_advisory.py missing from analytics-service",
        )
        investment_src = REPO_ROOT / "backend" / "investment-service" / "src"
        offenders = [
            str(p.relative_to(REPO_ROOT))
            for p in investment_src.rglob("*")
            if p.is_file() and "robo" in p.read_text(encoding="utf-8", errors="ignore").lower()
        ]
        self.assertEqual([], offenders, "investment-service must stay robo-free")


if __name__ == "__main__":
    unittest.main()
