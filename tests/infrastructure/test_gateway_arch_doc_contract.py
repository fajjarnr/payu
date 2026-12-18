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

import re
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
        # Loop 198: the robo-free claim also covers the service's own
        # descriptive surfaces — container LABEL and catalog-info — which
        # previously advertised a robo-advisory feature investment never had.
        for surface in ("Containerfile.runtime", "Containerfile", "catalog-info.yaml",
                        "README.md", "pom.xml"):
            path = REPO_ROOT / "backend" / "investment-service" / surface
            self.assertTrue(path.is_file(), f"descriptive surface missing: {surface}")
            if "robo" in path.read_text(encoding="utf-8", errors="ignore").lower():
                offenders.append(str(path.relative_to(REPO_ROOT)))
        self.assertEqual([], offenders, "investment-service must stay robo-free")

        # Loop 198: no Kafka topic may be documented for the phantom
        # investment robo producer (zero producers/consumers repo-wide).
        kafka_doc = (REPO_ROOT / "docs" / "operations"
                     / "KAFKA_TOPIC_STANDARDS.md").read_text(
                         encoding="utf-8", errors="ignore")
        self.assertNotIn("portfolio.rebalanced", kafka_doc)
        self.assertNotIn("Mutual funds, gold, robo-advisory", kafka_doc)

def _gap006_row():
    text = GATEWAY_ARCH.read_text(encoding="utf-8")
    for line in text.splitlines():
        if line.startswith("|") and "GAP-006" in line:
            return line
    return None


def _count_idempotent_annotations():
    # Counting rule pinned with the GAP-006 errata numbers: occurrences of
    # "@Idempotent(" on non-comment lines in backend/*/src/main/**,
    # excluding backend/shared/** (the annotation definition lives there).
    backend = REPO_ROOT / "backend"
    total = 0
    services = set()
    for java in backend.glob("*/src/main/**/*.java"):
        if "shared" in java.relative_to(backend).parts:
            continue
        hits = 0
        for line in java.read_text(encoding="utf-8", errors="ignore").splitlines():
            stripped = line.lstrip()
            if stripped.startswith("//") or stripped.startswith("*"):
                continue
            hits += stripped.count("@Idempotent(")
        if hits:
            total += hits
            services.add(java.relative_to(backend).parts[0])
    return total, len(services)


def _financial_paths():
    src = (REPO_ROOT / "backend" / "gateway-service" / "src" / "main" / "java"
           / "id" / "payu" / "gateway" / "adapter" / "filter"
           / "IdempotencyFilter.java").read_text(encoding="utf-8", errors="ignore")
    lines = src.splitlines()
    decl = next(i for i, l in enumerate(lines, 1) if "FINANCIAL_PATHS = Set.of(" in l)
    block = []
    for line in lines[decl:]:
        if ");" in line:
            break
        block.append(line)
    entries = sum(l.count('"/') for l in block)
    return entries, decl


class GatewayArchDriftContractTest(unittest.TestCase):
    """Loop 196: residual falsifiable drift outside the SIMP table."""

    def test_gap006_errata_counts_match_filesystem(self):
        row = _gap006_row()
        self.assertIsNotNone(row, "GAP-006 row missing")
        errata = row.split("Errata", 1)[1]
        m_uses = re.search(r"(\d+) penggunaan", errata)
        m_svcs = re.search(r"di (\d+) service", errata)
        m_entries = re.search(r"(\d+) entri", errata)
        m_line = re.search(r"IdempotencyFilter\.java:(\d+)", errata)
        for m, name in ((m_uses, "uses"), (m_svcs, "services"),
                        (m_entries, "FINANCIAL_PATHS entries"), (m_line, "decl line")):
            self.assertIsNotNone(m, f"GAP-006 errata missing {name} count")
        total, n_services = _count_idempotent_annotations()
        entries, decl = _financial_paths()
        self.assertEqual(total, int(m_uses.group(1)), "errata @Idempotent count stale")
        self.assertEqual(n_services, int(m_svcs.group(1)), "errata service count stale")
        self.assertEqual(entries, int(m_entries.group(1)), "errata FINANCIAL_PATHS count stale")
        self.assertEqual(decl, int(m_line.group(1)), "errata FINANCIAL_PATHS line stale")

    def test_target_diagram_hosts_are_real_services(self):
        text = GATEWAY_ARCH.read_text(encoding="utf-8")
        start = text.index("Target Integration Architecture")
        section = text[start:text.index("Partner Payment Model Summary", start)]
        for stale in ("[future] subscription-service", "[future] webhook-service",
                      "[future] settlement-service"):
            self.assertNotIn(stale, section)
        # Functions live in existing hosts (GAP-001/003/008 completed).
        self.assertIn("billing-service (subscription", section)
        self.assertIn("partner-service (webhook", section)
        self.assertIn("wallet-service (settlement", section)
        # Pin the named host classes, not just the service directories.
        for host_class in (
            "backend/billing-service/src/main/java/id/payu/billing/adapter/web/SubscriptionController.java",
            "backend/partner-service/src/main/java/id/payu/partner/application/service/WebhookDispatcherService.java",
            "backend/partner-service/src/main/java/id/payu/partner/adapter/messaging/FinancialEventConsumer.java",
            "backend/wallet-service/src/main/java/id/payu/wallet/adapter/web/SettlementController.java",
        ):
            self.assertTrue((REPO_ROOT / host_class).is_file(), host_class)

    def test_gap002_errata_counts_match_filesystem(self):
        # Loop 199: GAP-002's dated "23 microservices" completion claim is
        # kept; the appended errata must match a recount under its stated
        # rule (substring `tenantId` in >=1 .java file under src/main, per
        # top-level backend service dir excluding shared/simulators).
        row = next((l for l in GATEWAY_ARCH.read_text(encoding="utf-8").splitlines()
                    if l.startswith("|") and "GAP-002" in l), None)
        self.assertIsNotNone(row, "GAP-002 row missing")
        self.assertIn("Errata 2026-12-13 (loop 199)", row)
        errata = row.split("Errata 2026-12-13 (loop 199)", 1)[1]
        m = re.search(r"= (\d+) dari (\d+) microservice", errata)
        self.assertIsNotNone(m, "GAP-002 errata counts missing")

        backend = REPO_ROOT / "backend"
        services = [d for d in backend.iterdir() if d.is_dir()
                    and d.name not in ("shared", "simulators")
                    and not d.name.startswith(".")]
        hits = 0
        for svc in services:
            main = svc / "src" / "main"
            if main.is_dir() and any(
                    "tenantId" in p.read_text(encoding="utf-8", errors="ignore")
                    for p in main.rglob("*.java")):
                hits += 1
        self.assertEqual(hits, int(m.group(1)), "errata tenantId service count stale")
        self.assertEqual(len(services), int(m.group(2)), "errata denominator stale")

    def test_phase6_artifacts_exist(self):
        # Loop 199 characterization: Phase 6 checklist artifacts (IMP-021..025)
        # verified present; IMP-023's "80%+" is not filesystem-decidable and
        # stays unpinned — only annotation presence per named service.
        self.assertTrue((REPO_ROOT / "infrastructure" / "platform" / "devportal"
                         / "backstage").is_dir(), "IMP-021 devportal dir missing")
        catalogs = list((REPO_ROOT / "backend").glob("*/catalog-info.yaml"))
        # Catalog completeness: every backend microservice (24, incl.
        # loan-origination-process — the last holdout, added with this pin)
        # carries a catalog-info.yaml, and the devportal app-config
        # registers each one by explicit URL (no glob discovery there).
        self.assertEqual(len(catalogs), 24, "IMP-022 catalog-info count stale")
        import yaml
        app_config = (REPO_ROOT / "infrastructure" / "platform" / "devportal"
                      / "backstage" / "app-config.yaml").read_text(encoding="utf-8")
        targets = [loc["target"] for loc in
                   yaml.safe_load(app_config)["catalog"]["locations"]]
        names = [re.search(r"backend/([a-z0-9-]+)/catalog-info\.yaml$", t).group(1)
                 for t in targets]
        self.assertEqual(len(names), len(set(names)),
                         "duplicate devportal location registration")
        self.assertEqual(
            set(names), {p.parent.name for p in catalogs},
            "devportal locations must register every catalog-info.yaml")
        for svc in ("gateway-service", "account-service", "partner-service",
                    "transaction-service", "wallet-service"):
            main = REPO_ROOT / "backend" / svc / "src" / "main"
            found = any("@Operation" in p.read_text(encoding="utf-8", errors="ignore")
                        for p in main.rglob("*.java"))
            self.assertTrue(found, f"IMP-023: {svc} has no @Operation in src/main")
        self.assertTrue(
            (REPO_ROOT / ".agents" / "resources" / "templates"
             / "payu-microservice-template" / "template.yaml").is_file(),
            "IMP-024 template missing")
        mkdocs = (REPO_ROOT / "mkdocs.yml").read_text(encoding="utf-8", errors="ignore")
        self.assertIn("material", mkdocs, "IMP-025 mkdocs material theme missing")

    def test_imp002_coa_seed_counts(self):
        # IMP-002 errata recount (GATEWAY_ARCH Phase 7): distinct codes and
        # category values over the chart_of_accounts seed INSERTs in
        # V8+V106+V115, tuple-parsed (fields: id, code, name, description,
        # account_type, category, ...). Code 1500 collides (V106
        # LOAN_RECEIVABLE vs V115 CLEARING_SUSPENSE, ON CONFLICT DO NOTHING:
        # 29 attempted rows -> 28 codes; categories 24 attempted -> 23
        # effective, first-wins by migration order). Future COA seed
        # migrations must extend the file list AND the GATEWAY_ARCH errata.
        mig = REPO_ROOT / "backend" / "wallet-service" / "src" / "main" / "resources" / "db" / "migration"
        files = [
            mig / "V8__create_journal_entries_and_chart_of_accounts.sql",
            mig / "V106__add_loan_receivable_coa.sql",
            mig / "V115__init_clearing_accounts.sql",
        ]

        def tuples(sql):
            out = []
            for m in re.finditer(r"INSERT INTO chart_of_accounts\s*\(([^)]*)\)\s*VALUES(.*?);", sql, re.S):
                cols = [c.strip() for c in m.group(1).split(",")]
                # Strip -- line comments (outside quotes) first: section
                # headers like "-- ASSETS (1xxx)" contain parentheses the
                # tuple scanner would otherwise take for row starts.
                raw = m.group(2)
                body_chars, inq, i = [], False, 0
                while i < len(raw):
                    c = raw[i]
                    if c == "'":
                        inq = not inq
                        body_chars.append(c)
                    elif not inq and raw[i:i + 2] == "--":
                        while i < len(raw) and raw[i] != "\n":
                            i += 1
                        continue
                    else:
                        body_chars.append(c)
                    i += 1
                body = "".join(body_chars)
                # ON CONFLICT (code) is not a row tuple — cut it.
                body = re.split(r"\sON\s+CONFLICT\b", body, flags=re.I)[0]
                i = 0
                while i < len(body):
                    if body[i] == "(":
                        depth = 0
                        inq = False
                        j = i
                        while j < len(body):
                            c = body[j]
                            if c == "'":
                                inq = not inq
                            elif not inq and c == "(":
                                depth += 1
                            elif not inq and c == ")":
                                depth -= 1
                                if depth == 0:
                                    break
                            j += 1
                        out.append((cols, body[i + 1:j]))
                        i = j + 1
                    else:
                        i += 1
            return out

        def fields(t):
            parts, cur, inq = [], "", False
            i = 0
            while i < len(t):
                c = t[i]
                if c == "'":
                    if inq and i + 1 < len(t) and t[i + 1] == "'":
                        cur += "''"
                        i += 2
                        continue
                    inq = not inq
                    cur += c
                elif c == "," and not inq:
                    parts.append(cur.strip())
                    cur = ""
                else:
                    cur += c
                i += 1
            parts.append(cur.strip())
            return parts

        codes, cats, seen, eff_cats = [], [], set(), set()
        for f in files:
            for cols, t in tuples(f.read_text(encoding="utf-8")):
                p = fields(t)
                self.assertEqual(len(p), len(cols), f"malformed COA tuple in {f.name}")
                code = p[cols.index("code")].strip("'")
                raw_cat = p[cols.index("category")]
                cat = None if raw_cat.upper() == "NULL" else raw_cat.strip("'")
                codes.append(code)
                if cat:
                    cats.append(cat)
                if code not in seen:
                    seen.add(code)
                    if cat:
                        eff_cats.add(cat)
        self.assertEqual(len(codes), 29, "IMP-002 attempted COA rows stale")
        self.assertEqual(len(set(codes)), 28, "IMP-002 distinct COA codes stale")
        self.assertEqual(len(set(cats)), 24, "IMP-002 attempted COA categories stale")
        self.assertEqual(len(eff_cats), 23, "IMP-002 effective COA categories stale")

    def test_webhook_and_sharding_rows_qualified(self):
        text = GATEWAY_ARCH.read_text(encoding="utf-8")
        start = text.index("Arsitektur yang Sudah Tepat")
        section = text[start:text.index("Target Integration Architecture", start)]
        webhook_row = next((l for l in section.splitlines() if "WebhookProcessor" in l), None)
        sharding_row = next((l for l in section.splitlines() if "sharding" in l.lower()), None)
        self.assertIsNotNone(webhook_row, "WebhookProcessor row missing")
        self.assertIsNotNone(sharding_row, "sharding row missing")
        self.assertIn("WebhookDispatcherService", webhook_row)
        self.assertIn("enabled=false", sharding_row)
        for cls in ("backend/partner-service/src/main/java/id/payu/partner/application/service/WebhookDispatcherService.java",
                    "backend/partner-service/src/main/java/id/payu/partner/adapter/messaging/FinancialEventConsumer.java",
                    "backend/transaction-service/src/main/java/id/payu/transaction/config/ShardingConfig.java",
                    "backend/transaction-service/src/main/java/id/payu/transaction/service/ShardRouter.java",
                    "backend/transaction-service/src/main/resources/db/migration/V5__sharding_init.sql"):
            self.assertTrue((REPO_ROOT / cls).is_file(), cls)
        yml = (REPO_ROOT / "backend" / "transaction-service" / "src" / "main"
               / "resources" / "application.yml").read_text(encoding="utf-8", errors="ignore")
        self.assertRegex(yml, r"sharding:\s*\n\s*enabled: false")

    def test_3scale_banner_present(self):
        # The \u00a73scale section must keep its old-cluster snapshot banner
        # reflecting the actual partially bootstrapped sandbox147 cluster
        # (payu-api-management namespace exists, APIManager still gated
        # undeployed by DEPLOY-010) and old snapshot text.
        text = GATEWAY_ARCH.read_text(encoding="utf-8")
        start = text.index("3scale API Management — Deployment Workflow")
        section_head = text[start:text.index("The 3scale stack lives", start)]
        self.assertNotIn("Status di OCP 5.0.4", section_head)
        self.assertIn("sandbox147", section_head)
        self.assertIn("4.22.25", section_head)
        self.assertNotIn("4.20.49", section_head)
        self.assertIn("upgrade 4.18.59 → 4.22.25 selesai", section_head)
        self.assertIn("worker MCP `Updated=True 5/5`", section_head)
        self.assertIn("464/464", section_head)
        self.assertNotIn("E2E gate belum hijau", section_head)
        self.assertIn("bootstrap parsial", section_head)
        self.assertIn("snapshot cluster lama", section_head)
        self.assertIn("DEPLOY-010", section_head)
        self.assertTrue((REPO_ROOT / "infrastructure" / "platform" / "api-management"
                         / "3scale" / "payu-capabilities.yaml").is_file())

    def _sudah_tepat_section(self):
        text = GATEWAY_ARCH.read_text(encoding="utf-8")
        start = text.index("Arsitektur yang Sudah Tepat")
        return text[start:text.index("Target Integration Architecture", start)]

    def test_sudah_tepat_auth_row_matches_mechanism(self):
        # auth-service: Keycloak-backed auth + PIN step-up is the live
        # mechanism; risk-based MFA exists only as permitted-but-unhandled
        # paths and bookkeeping (no evaluateRisk, unused metric).
        section = self._sudah_tepat_section()
        self.assertIn("`auth-service` (Keycloak-backed auth + PIN step-up)", section)
        self.assertNotIn("`auth-service` risk-based MFA", section)
        auth_main = REPO_ROOT / "backend" / "auth-service" / "src" / "main" / "java"
        step_up = next(auth_main.rglob("StepUpController.java"))
        self.assertIn('"/internal/v1/auth/step-up"',
                      step_up.read_text(encoding="utf-8", errors="ignore"))
        risk = next(auth_main.rglob("RiskEvaluationService.java"))
        risk_body = risk.read_text(encoding="utf-8", errors="ignore")
        self.assertNotIn("evaluateRisk(", risk_body)
        # Device recording is commented out; only known-IP recording is live.
        device_lines = [l for l in risk_body.splitlines() if "addKnownDevice" in l]
        self.assertTrue(device_lines, "addKnownDevice premise changed; recount")
        self.assertTrue(all(l.lstrip().startswith("//") for l in device_lines),
                        "known-device recording became active; auth row qualifier must be revisited")
        self.assertIn("addKnownIp(context.ipAddress())", risk_body)
        callers = [str(p.relative_to(REPO_ROOT)) for p in auth_main.rglob("*.java")
                   if "recordMfaChallenge" in p.read_text(encoding="utf-8", errors="ignore")]
        self.assertEqual(
            ["backend/auth-service/src/main/java/id/payu/auth/application/metrics/BusinessMetrics.java"],
            callers)

    def test_sudah_tepat_compliance_row_matches_mechanism(self):
        # compliance-service is regulatory audit reporting; AML is an enum
        # label only, with no screening/watchlist/sanctions mechanism.
        section = self._sudah_tepat_section()
        self.assertNotIn("`compliance-service` AML", section)
        self.assertIn("regulatory audit reporting", section)
        compliance_main = (REPO_ROOT / "backend" / "compliance-service"
                           / "src" / "main" / "java")
        standard = next(compliance_main.rglob("ComplianceStandard.java"))
        self.assertRegex(standard.read_text(encoding="utf-8", errors="ignore"),
                         r"(?m)^\s*AML\b")
        for controller in ("ComplianceAuditController.java", "GdprAuditController.java"):
            self.assertTrue(next(compliance_main.rglob(controller)).is_file(), controller)

    def test_phase4_has_no_rotting_unit_count(self):
        # The GAP-011 "34 unit tests" figure is not reproducible under any
        # stated counting rule today; drop it, add no replacement number.
        text = GATEWAY_ARCH.read_text(encoding="utf-8")
        self.assertNotIn("34 unit tests", text)

    def test_ratelimit_row_no_longer_present_tense_bug(self):
        text = GATEWAY_ARCH.read_text(encoding="utf-8")
        start = text.index("Arsitektur yang Sudah Tepat")
        section = text[start:text.index("Target Integration Architecture", start)]
        row = next((l for l in section.splitlines() if "RateLimitAspect" in l), None)
        self.assertIsNotNone(row, "RateLimitAspect row missing")
        self.assertNotIn("ada bug (BUG-BE-090,091)", row)
        for claim in ("BUG-BE-090", "BUG-BE-091", "IMP-005", "LOGIN-004"):
            self.assertIn(claim, row)

    def test_diagram_compliance_label_matches_sudah_tepat_row(self):
        # The architecture diagram must not label compliance-service as
        # doing AML: the Sudah Tepat row (test_sudah_tepat_compliance_
        # row_matches_mechanism) records AML screening is not implemented
        # (enum label only). Diagram and row must agree.
        text = GATEWAY_ARCH.read_text(encoding="utf-8")
        self.assertNotIn("compliance-service (AML,", text)
        self.assertIn("compliance-service (regulatory audit reporting)", text)
        standard = next((REPO_ROOT / "backend" / "compliance-service" / "src" / "main").rglob("ComplianceStandard.java"))
        self.assertRegex(standard.read_text(encoding="utf-8", errors="ignore"), r"(?m)^\s*AML\b")

    def test_sudah_tepat_outbox_row_states_at_least_once(self):
        # outbox-starter publishes at-least-once (OutboxPublisher javadoc:
        # crash after Kafka ack can duplicate on retry; consumers must
        # stay idempotent). The justification row must not claim
        # exactly-once delivery.
        section = self._sudah_tepat_section()
        row = next((l for l in section.splitlines() if "outbox-starter" in l), None)
        self.assertIsNotNone(row, "outbox-starter row missing")
        self.assertNotIn("exactly-once", row.lower())
        self.assertIn("at-least-once kafka delivery", row.lower())
        publisher = next((REPO_ROOT / "backend" / "shared" / "outbox-starter"
                          / "src" / "main").rglob("OutboxPublisher.java"))
        body = publisher.read_text(encoding="utf-8", errors="ignore")
        self.assertIn("at-least-once", body)
        self.assertIn("must remain idempotent", body)

    def test_3scale_diagram_not_marked_deployed(self):
        # The architecture diagram must not render 3scale as deployed:
        # the section banner (test_3scale_banner_present) marks it an
        # undeployed old-cluster snapshot gated on DEPLOY-010.
        text = GATEWAY_ARCH.read_text(encoding="utf-8")
        self.assertNotIn("✅ 3scale (APIcast)", text)
        self.assertIn("[future] 3scale (APIcast)", text)

    def test_imp016_analytics_row_matches_repository(self):
        # IMP-016 claims Hot Rod-backed analytics with 90d retention, not
        # Redis: only concrete repository is HotRodApiAnalyticsRepository
        # (Redis/TimescaleDB javadoc is future-only design).
        text = GATEWAY_ARCH.read_text(encoding="utf-8")
        row = next(l for l in text.splitlines() if "Implement IMP-016" in l)
        self.assertNotIn("Redis-backed", row)
        self.assertIn("Hot Rod", row)
        self.assertIn("HotRodApiAnalyticsRepository", row)
        self.assertIn("future-only", row)
        impl = next((REPO_ROOT / "backend" / "gateway-service" / "src" / "main")
                    .rglob("HotRodApiAnalyticsRepository.java"))
        body = impl.read_text(encoding="utf-8", errors="ignore")
        self.assertIn("implements ApiAnalyticsRepository", body)
        self.assertIn("HotRodCacheClient", body)
        retention = re.search(r"DETAILED_RETENTION_DAYS\s*=\s*(\d+)", body)
        self.assertIsNotNone(retention)
        self.assertIn(f"{retention.group(1)}d", row)
        all_impls = []
        for base in (REPO_ROOT / "backend").iterdir():
            main = base / "src" / "main"
            if main.is_dir():
                for f in main.rglob("*.java"):
                    if "implements ApiAnalyticsRepository" in f.read_text(encoding="utf-8", errors="ignore"):
                        all_impls.append(f.name)
        self.assertEqual(["HotRodApiAnalyticsRepository.java"], all_impls)

    def test_bug_be_002_row_matches_auth_state_sources(self):
        # "Fully moved to Redis" is qualified by errata: Redis TTL 180s
        # challenge stores have in-memory fallbacks, WebAuthn REGISTRATIONS
        # is in-memory-only, and DPoP jti uses Hot Rod DistributedCache with
        # a ConcurrentHashMap fallback (not Redis).
        text = GATEWAY_ARCH.read_text(encoding="utf-8")
        row = next(l for l in text.splitlines() if "BUG-BE-002" in l)
        self.assertIn("Errata 2026-12-17", row)
        self.assertIn("tidak absolut", row)
        for token in ("stepup:challenge:", "bio:challenge:", "REGISTRATIONS",
                      "in-memory-only", "DistributedCache", "Hot Rod", "fallbackJti"):
            self.assertIn(token, row)
        auth_main = REPO_ROOT / "backend" / "auth-service" / "src" / "main" / "java"
        stepup = next(auth_main.rglob("StepUpController.java")).read_text(encoding="utf-8", errors="ignore")
        for token in ("StringRedisTemplate", "stepup:challenge:", "Duration.ofSeconds(180)", "InMemoryFallback"):
            self.assertIn(token, stepup)
        biometric = next(auth_main.rglob("BiometricController.java")).read_text(encoding="utf-8", errors="ignore")
        for token in ("StringRedisTemplate", "bio:challenge:", "Duration.ofSeconds(180)", "InMemory", "REGISTRATIONS", "ConcurrentHashMap"):
            self.assertIn(token, biometric)
        reg_lines = [l for l in biometric.splitlines() if "REGISTRATIONS" in l]
        self.assertTrue(any("ConcurrentHashMap" in l for l in reg_lines))
        self.assertFalse(any("redis" in l.lower() for l in reg_lines))
        dpop = next(auth_main.rglob("DPoPProofValidator.java")).read_text(encoding="utf-8", errors="ignore")
        for token in ("DistributedCache", "fallbackJti", "ConcurrentHashMap"):
            self.assertIn(token, dpop)

    def test_bug_be_035_row_matches_partner_token_store(self):
        # Partner token store is cache-starter DistributedCache (Hot Rod),
        # not Redis RESP; legacy redisKey/log names are qualified.
        text = GATEWAY_ARCH.read_text(encoding="utf-8")
        row = next(l for l in text.splitlines() if "BUG-BE-035" in l)
        self.assertIn("~~Fix BUG-BE-035 — Partner token store → Redis~~ ✅ Fixed", row)
        self.assertIn("Errata 2026-12-17", row)
        for token in ("DistributedCache", "cache-starter", "Hot Rod",
                      "snapbi:token:", "redisKey", "Redis store"):
            self.assertIn(token, row)
        partner_main = REPO_ROOT / "backend" / "partner-service" / "src" / "main" / "java"
        token_service = next(partner_main.rglob("SnapBiTokenService.java")).read_text(encoding="utf-8", errors="ignore")
        for token in ("DistributedCache", "snapbi:token:", "distributedCache.put",
                      "distributedCache.get", "distributedCache.evict"):
            self.assertIn(token, token_service)
        java_files = list(partner_main.rglob("*.java"))
        self.assertTrue(java_files)
        for f in java_files:
            body = f.read_text(encoding="utf-8", errors="ignore")
            for forbidden in ("org.springframework.data.redis", "StringRedisTemplate", "RedisTemplate"):
                self.assertNotIn(forbidden, body, f"{f}: {forbidden}")
        pom = (REPO_ROOT / "backend" / "partner-service" / "pom.xml").read_text(encoding="utf-8", errors="ignore")
        self.assertIn("cache-starter", pom)
        for forbidden in ("spring-data-redis", "lettuce", "jedis"):
            self.assertNotIn(forbidden, pom)
        cache_main = REPO_ROOT / "backend" / "shared" / "cache-starter" / "src" / "main"
        implementers = []
        subclasses = []
        for f in cache_main.rglob("*.java"):
            body = f.read_text(encoding="utf-8", errors="ignore")
            if re.search(r"\bimplements\s+DistributedCache\b", body):
                implementers.append(f.name)
            if re.search(r"\bextends\s+DistributedCacheService\b", body):
                subclasses.append(f.name)
        self.assertEqual(["DistributedCacheService.java"], implementers)
        self.assertEqual(["HotRodDistributedCacheServiceImpl.java"], subclasses)

    def test_gap004_rate_card_row_matches_domain_scope(self):
        # GAP-004 is domain-only per 2026-12-17: RateCard/FeeTier/FeeType/
        # FeeCalculationResult + RateCardTest; no runtime API/persistence
        # or migration references.
        text = GATEWAY_ARCH.read_text(encoding="utf-8")
        row = next(l for l in text.splitlines() if l.startswith("| ~~GAP-004~~ |"))
        self.assertIn("COMPLETED Feb 28", row)
        self.assertIn("Errata 2026-12-17", row)
        for token in ("controller", "repository", "persistence", "migrasi", "tenantId"):
            self.assertIn(token, row)
        domain = REPO_ROOT / "backend" / "partner-service" / "src" / "main" / "java" / "id" / "payu" / "partner" / "domain"
        rc = (domain / "RateCard.java").read_text(encoding="utf-8", errors="ignore")
        self.assertIn("calculateFee", rc)
        self.assertIn("tenantId", rc)
        m = re.search(r"calculateFee\s*\([^)]*\)\s*\{", rc)
        self.assertIsNotNone(m)
        i = m.end()
        depth = 1
        while depth and i < len(rc):
            if rc[i] == "{":
                depth += 1
            elif rc[i] == "}":
                depth -= 1
            i += 1
        fee_body = rc[m.end():i - 1]
        self.assertIn("minimumFee", fee_body)
        self.assertIn("maximumFee", fee_body)
        fee_type = (domain / "FeeType.java").read_text(encoding="utf-8", errors="ignore")
        enum_body = fee_type[fee_type.index("{") + 1:fee_type.index("}")]
        values = set(re.findall(r"\b[A-Z][A-Z_]*\b", enum_body))
        self.assertEqual({"FLAT", "PERCENTAGE", "TIERED"}, values)
        self.assertTrue((domain / "FeeCalculationResult.java").is_file())
        self.assertTrue((REPO_ROOT / "backend" / "partner-service" / "src" / "test" / "java" / "id" / "payu" / "partner" / "domain" / "RateCardTest.java").is_file())
        refs = set()
        for base in (REPO_ROOT / "backend").iterdir():
            main = base / "src" / "main"
            if not main.is_dir():
                continue
            for f in main.rglob("*.java"):
                if "RateCard" in f.read_text(encoding="utf-8", errors="ignore"):
                    refs.add(str(f.relative_to(REPO_ROOT)))
        self.assertEqual({
            "backend/partner-service/src/main/java/id/payu/partner/domain/RateCard.java",
            "backend/partner-service/src/main/java/id/payu/partner/domain/FeeTier.java",
        }, refs)
        for base in (REPO_ROOT / "backend").iterdir():
            res = base / "src" / "main" / "resources"
            if not res.is_dir():
                continue
            for f in res.rglob("*"):
                if f.is_file() and f.suffix in (".sql", ".xml", ".yml", ".yaml", ".properties"):
                    body = f.read_text(encoding="utf-8", errors="ignore").lower()
                    self.assertNotIn("rate_card", body, f)
                    self.assertNotIn("ratecard", body, f)

    def test_gap008_subscription_event_types_match_source(self):
        # Historical GAP-008 row listed renewed/cancelled/payment_failed;
        # actual SubscriptionEvent constants are created/charge.succeeded/
        # charge.failed/subscription.due on two topics.
        text = GATEWAY_ARCH.read_text(encoding="utf-8")
        row = next(l for l in text.splitlines() if l.startswith("| ~~GAP-008~~ |"))
        self.assertIn(
            "**COMPLETED Feb 28**: Subscription event webhooks dengan `SubscriptionEventAdapter`, "
            "event types: `subscription.created`, `subscription.renewed`, `subscription.cancelled`, "
            "`subscription.payment_failed`.",
            row,
        )
        self.assertIn("Errata 2026-12-17", row)
        for token in ("subscription.created", "charge.succeeded", "charge.failed",
                      "subscription.due", "payu.billing.subscription-event.v1",
                      "payu.billing.subscription-due.v1"):
            self.assertIn(token, row)
        billing_main = REPO_ROOT / "backend" / "billing-service" / "src" / "main"
        event = next(billing_main.rglob("SubscriptionEvent.java")).read_text(encoding="utf-8", errors="ignore")
        for const in ("subscription.created", "charge.succeeded", "charge.failed", "subscription.due"):
            self.assertIn(f'"{const}"', event)
        adapter = next(billing_main.rglob("SubscriptionEventAdapter.java")).read_text(encoding="utf-8", errors="ignore")
        for token in ("payu.billing.subscription-event.v1", "payu.billing.subscription-due.v1",
                      "CHARGE_SUCCEEDED", "CHARGE_FAILED", "SUBSCRIPTION_DUE"):
            self.assertIn(token, adapter)
        billing_texts = [f.read_text(encoding="utf-8", errors="ignore")
                         for f in billing_main.rglob("*.java")]
        self.assertTrue(billing_texts)
        for old in ("subscription.renewed", "subscription.cancelled", "subscription.payment_failed"):
            self.assertFalse(any(old in t for t in billing_texts), old)

    def test_gap003_settlement_row_matches_source(self):
        # GAP-003 claimed OVERRIDDEN state + alert; actual manualOverride goes
        # FAILED->COMPLETED with OVERRIDE prefix, OVERRIDDEN is never assigned,
        # and discrepancy handling only logs WARN + fails the batch.
        text = GATEWAY_ARCH.read_text(encoding="utf-8")
        row = next(l for l in text.splitlines() if l.startswith("| ~~GAP-003~~ |"))
        self.assertIn(
            "**COMPLETED Feb 28**: Settlement batch job dengan state machine "
            "(PENDING→PROCESSING→COMPLETED/FAILED/OVERRIDDEN), reconciliation report, "
            "discrepancy detection + alert.",
            row,
        )
        self.assertIn("Errata 2026-12-17", row)
        errata = row.split("Errata 2026-12-17", 1)[1]
        for token in ("manualOverride", "FAILED", "COMPLETED", "OVERRIDE: ",
                      "OVERRIDDEN", "job terjadwal hanya", "tidak ada wiring alert/notifikasi"):
            self.assertIn(token, errata)
        wallet_main = REPO_ROOT / "backend" / "wallet-service" / "src" / "main" / "java"
        batch = next(wallet_main.rglob("SettlementBatch.java")).read_text(encoding="utf-8", errors="ignore")
        self.assertIn("public void manualOverride", batch)
        m = re.search(r"manualOverride\s*\([^)]*\)\s*\{", batch)
        self.assertIsNotNone(m)
        i = m.end()
        depth = 1
        while depth and i < len(batch):
            if batch[i] == "{":
                depth += 1
            elif batch[i] == "}":
                depth -= 1
            i += 1
        body = batch[m.end():i - 1]
        self.assertIn("SettlementStatus.FAILED", body)
        self.assertIn("this.status = SettlementStatus.COMPLETED", body)
        self.assertIn('"OVERRIDE: "', body)
        self.assertNotIn("SettlementStatus.OVERRIDDEN", body)
        domain_status = (wallet_main / "id" / "payu" / "wallet" / "domain" / "model" / "SettlementStatus.java").read_text(encoding="utf-8", errors="ignore")
        entity_status = (wallet_main / "id" / "payu" / "wallet" / "adapter" / "persistence" / "entity" / "SettlementStatus.java").read_text(encoding="utf-8", errors="ignore")
        self.assertIn("OVERRIDDEN", domain_status)
        self.assertIn("OVERRIDDEN", entity_status)
        for f in wallet_main.rglob("*.java"):
            src = f.read_text(encoding="utf-8", errors="ignore")
            self.assertIsNone(
                re.search(r"(?:status\s*=\s*|\.status\s*\(\s*|setStatus\s*\(\s*)SettlementStatus\.OVERRIDDEN\b", src),
                f,
            )
        settlement_files = [
            next(wallet_main.rglob("SettlementBatch.java")),
            next(wallet_main.rglob("SettlementService.java")),
            next(wallet_main.rglob("SettlementController.java")),
            next(wallet_main.rglob("Discrepancy.java")),
        ]
        for f in settlement_files:
            low = f.read_text(encoding="utf-8", errors="ignore").lower()
            self.assertNotIn("alert", low, f)
            self.assertNotIn("notify", low, f)
        service = next(wallet_main.rglob("SettlementService.java")).read_text(encoding="utf-8", errors="ignore")
        for token in ("generateReconciliationReport", "detectDiscrepancies", "batch.addDiscrepancy"):
            self.assertIn(token, service)
        m2 = re.search(r"public void scheduledDailySettlement\s*\([^)]*\)\s*\{", service)
        self.assertIsNotNone(m2)
        j = m2.end()
        depth = 1
        while depth and j < len(service):
            if service[j] == "{":
                depth += 1
            elif service[j] == "}":
                depth -= 1
            j += 1
        sched_body = service[m2.end():j - 1]
        self.assertIn("log.warn", sched_body)
        self.assertIn('failSettlement(batch.getId(), "Discrepancies detected during reconciliation")', sched_body)
        self.assertNotIn("alert", sched_body.lower())
        self.assertNotIn("notify", sched_body.lower())

    def test_gap009_dispute_refund_states_match_source(self):
        # GAP-009 historical sentence omits RefundStatus.CANCELLED and
        # DisputeStatus.REJECTED; Dispute.reject() guard actually allows
        # OPEN/INVESTIGATING/ESCALATED and blocks RESOLVED/REJECTED.
        text = GATEWAY_ARCH.read_text(encoding="utf-8")
        row = next(l for l in text.splitlines() if l.startswith("| ~~GAP-009~~ |"))
        self.assertIn(
            "**COMPLETED Feb 28**: New `dispute-service` with full refund "
            "(PENDING→PROCESSING→COMPLETED/FAILED) and dispute "
            "(OPEN→INVESTIGATING→RESOLVED/ESCALATED) lifecycle.",
            row,
        )
        self.assertIn("Errata 2026-12-17", row)
        errata = row.split("Errata 2026-12-17", 1)[1]
        for token in ("CANCELLED", "PENDING", "REJECTED", "ESCALATED",
                      "Dispute.reject()", "OPEN", "INVESTIGATING", "RESOLVED"):
            self.assertIn(token, errata)
        dispute_java = REPO_ROOT / "backend" / "dispute-service" / "src" / "main" / "java"

        def enum_constants(src):
            body = src[src.index("{") + 1:src.index("}", src.index("{"))]
            body = re.sub(r"/\*.*?\*/", "", body, flags=re.S)
            body = re.sub(r"//.*", "", body)
            return set(re.findall(r"\b[A-Z][A-Z_]*\b", body))

        refund_status = next(dispute_java.rglob("RefundStatus.java")).read_text(encoding="utf-8", errors="ignore")
        self.assertEqual({"PENDING", "PROCESSING", "COMPLETED", "FAILED", "CANCELLED"},
                         enum_constants(refund_status))
        dispute_status = next(dispute_java.rglob("DisputeStatus.java")).read_text(encoding="utf-8", errors="ignore")
        self.assertEqual({"OPEN", "INVESTIGATING", "RESOLVED", "REJECTED", "ESCALATED"},
                         enum_constants(dispute_status))

        def method_body(src, signature):
            m = re.search(signature + r"\s*\([^)]*\)\s*\{", src)
            self.assertIsNotNone(m)
            i = m.end()
            depth = 1
            while depth and i < len(src):
                if src[i] == "{":
                    depth += 1
                elif src[i] == "}":
                    depth -= 1
                i += 1
            return src[m.end():i - 1]

        refund = next(dispute_java.rglob("Refund.java")).read_text(encoding="utf-8", errors="ignore")
        cancel_body = method_body(refund, r"public void cancel")
        self.assertIn("status != RefundStatus.PENDING", cancel_body)
        self.assertIn("this.status = RefundStatus.CANCELLED", cancel_body)
        dispute = next(dispute_java.rglob("Dispute.java")).read_text(encoding="utf-8", errors="ignore")
        reject_body = method_body(dispute, r"public void reject")
        self.assertIn("status == DisputeStatus.RESOLVED || status == DisputeStatus.REJECTED", reject_body)
        self.assertIn("this.status = DisputeStatus.REJECTED", reject_body)
        self.assertNotIn("DisputeStatus.ESCALATED", reject_body)

    def test_gap011_split_payment_execution_matches_source(self):
        # GAP-011 claims atomic execution + largest-remainder rounding:
        # actual flow is non-transactional checkpoint-then-transfer saga with
        # reconcile sweep, and percentage remainder goes to last recipient.
        text = GATEWAY_ARCH.read_text(encoding="utf-8")
        row = next(l for l in text.splitlines() if l.startswith("| ~~GAP-011~~ |"))
        self.assertIn(
            "**COMPLETED Feb 26**: Multi-merchant split payment in `wallet-service` "
            "with percentage/fixed/mixed types, largest-remainder rounding, atomic "
            "execution, full reversal support.",
            row,
        )
        self.assertIn("Errata 2026-12-17", row)
        errata = row.split("Errata 2026-12-17", 1)[1]
        for token in ("bukan atomik", "checkpoint", "reconcileExecution",
                      "RECONCILIATION_REQUIRED", "reconcile()", "non-atomic by design",
                      "computePercentageSplit", "recipient terakhir", "reverseExecution"):
            self.assertIn(token, errata)
        wallet_main = REPO_ROOT / "backend" / "wallet-service" / "src" / "main" / "java"
        service = next(wallet_main.rglob("SplitPaymentService.java")).read_text(encoding="utf-8", errors="ignore")

        def method_body(src, signature):
            m = re.search(signature + r"\s*\([^)]*\)\s*\{", src)
            self.assertIsNotNone(m, signature)
            i = m.end()
            depth = 1
            while depth and i < len(src):
                if src[i] == "{":
                    depth += 1
                elif src[i] == "}":
                    depth -= 1
                i += 1
            return src[m.end():i - 1]

        lines = service.splitlines()
        for marker in ("public SplitPaymentExecution executeSplit(",
                       "private SplitPaymentExecution doExecuteSplit(",
                       "private SplitPaymentExecution reconcileExecution("):
            idx = next(i for i, l in enumerate(lines) if marker in l)
            self.assertNotIn("@Transactional", "\n".join(lines[max(0, idx - 3):idx]), marker)
        do_exec = method_body(service, r"private SplitPaymentExecution doExecuteSplit")
        self.assertIn("persistencePort.saveExecution(execution);", do_exec)
        self.assertIn("reconcileExecution(execution)", do_exec)
        self.assertLess(do_exec.index("persistencePort.saveExecution(execution);"),
                        do_exec.index("reconcileExecution(execution)"))
        reconcile = method_body(service, r"private SplitPaymentExecution reconcileExecution")
        self.assertIn("walletUseCase.transfer(", reconcile)
        self.assertIn("leg.markCredited", reconcile)
        self.assertIn("execution.reconciliationRequired", reconcile)
        self.assertIn("persistencePort.saveExecution(execution);", reconcile)
        self.assertLess(reconcile.index("leg.markCredited"),
                        reconcile.index("persistencePort.saveExecution(execution);"))
        self.assertRegex(reconcile, r"execution\.reconciliationRequired\([^;]*\);\s*return persistencePort\.saveExecution\(execution\);")
        sweep = method_body(service, r"public void reconcile")
        self.assertIn("SplitExecutionStatus.PROCESSING", sweep)
        self.assertIn("SplitExecutionStatus.RECONCILIATION_REQUIRED", sweep)
        reverse = method_body(service, r"public SplitPaymentExecution reverseExecution")
        for token in ("execution.reverse();", "walletUseCase.reserveBalance(",
                      "walletUseCase.commitReservation(", "leg.markReversed();",
                      "walletUseCase.credit(", "createReversalJournal(execution, reason);"):
            self.assertIn(token, reverse)
        adapter = next(wallet_main.rglob("SplitPaymentPersistenceAdapter.java")).read_text(encoding="utf-8", errors="ignore")
        self.assertIn("non-atomic by design", adapter)
        rule = next(wallet_main.rglob("SplitPaymentRule.java")).read_text(encoding="utf-8", errors="ignore")
        pct = method_body(rule, r"private void computePercentageSplit")
        self.assertIn("if (i == sorted.size() - 1)", pct)
        self.assertIn("amt = total.subtract(allocated);", pct)
        amounts = method_body(rule, r"public List<SplitLegAmount> computeAmounts")
        self.assertIn("legs.set(0, new SplitLegAmount(first.recipient, first.amount.add(remaining)));", amounts)

    def test_gap010_fx_settlement_row_matches_source(self):
        # GAP-010 claims partner currency preference + auto-conversion at
        # settlement: actual 15m rate validity exists, but wallet FX conversion
        # is only in PocketService and SettlementService uses batch currency
        # ("IDR") with no FX conversion; partner has no preferred currency.
        text = GATEWAY_ARCH.read_text(encoding="utf-8")
        row = next(l for l in text.splitlines() if l.startswith("| ~~GAP-010~~ |"))
        self.assertIn(
            "**COMPLETED Feb 28**: FX rate locking 15m window, partner currency "
            "preference, auto-conversion at settlement time.",
            row,
        )
        self.assertIn("Errata 2026-12-17", row)
        errata = row.split("Errata 2026-12-17", 1)[1]
        for token in ("RATE_VALIDITY_MINUTES", "FxRateProviderAdapter",
                      "PocketService.getTotalBalanceInCurrency",
                      "SettlementService.processDailySettlement", "IDR",
                      "preferredCurrency", "tidak ada"):
            self.assertIn(token, errata)
        fx_main = REPO_ROOT / "backend" / "fx-service" / "src" / "main"
        fx_service = next(fx_main.rglob("FxRateService.java")).read_text(encoding="utf-8", errors="ignore")
        self.assertIn("RATE_VALIDITY_MINUTES = 15", fx_service)
        self.assertIn("public FxConversion convertCurrency", fx_service)
        fx_yml = (fx_main / "resources" / "application.yml").read_text(encoding="utf-8", errors="ignore")
        self.assertIn("max-age: ${FX_PROVIDER_MAX_AGE:5m}", fx_yml)
        wallet_main = REPO_ROOT / "backend" / "wallet-service" / "src" / "main" / "java"
        adapter = next(wallet_main.rglob("FxRateProviderAdapter.java")).read_text(encoding="utf-8", errors="ignore")
        self.assertIn("plusMinutes(15)", adapter)
        pocket = next(wallet_main.rglob("PocketService.java")).read_text(encoding="utf-8", errors="ignore")
        self.assertIn("getTotalBalanceInCurrency", pocket)
        self.assertIn("fxRateProviderPort.getCurrentRate", pocket)
        call_sites = [f.name for f in wallet_main.rglob("*.java")
                      if ".getCurrentRate(" in f.read_text(encoding="utf-8", errors="ignore")]
        self.assertEqual(["PocketService.java"], call_sites)
        settlement = next(wallet_main.rglob("SettlementService.java")).read_text(encoding="utf-8", errors="ignore")
        self.assertIn('createSettlementBatch(partnerId, settlementDate, "IDR")', settlement)
        for forbidden in ("FxRateProvider", "getCurrentRate", "exchangeRate"):
            self.assertNotIn(forbidden, settlement)
        partner_java = list((REPO_ROOT / "backend" / "partner-service" / "src" / "main").rglob("*.java"))
        self.assertTrue(partner_java)
        for f in partner_java:
            src = f.read_text(encoding="utf-8", errors="ignore")
            for forbidden in ("preferredCurrency", "defaultCurrency", "currencyPreference"):
                self.assertNotIn(forbidden, src, f)


if __name__ == "__main__":
    unittest.main()
