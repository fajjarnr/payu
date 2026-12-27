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

import json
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

    def test_wallet_flyway_no_false_count(self):
        # Loop 197: Service Details §3 claimed "Flyway Migrations (3: ...)"
        # while the wallet migration dir holds dozens of files. The exact
        # count is not pinned (it rots); the specific falsehood must stay gone
        # and the Flyway claim itself must remain in the wallet section.
        text = SERVICES_MD.read_text(encoding="utf-8")
        self.assertNotIn("Migrations (3:", text)
        start = text.index("#### 3. wallet-service")
        section = text[start:text.index("#### 4.", start)]
        self.assertIn("Flyway Migrations", section)
        migrations = list(
            (REPO_ROOT / "backend" / "wallet-service" / "src" / "main"
             / "resources" / "db" / "migration").glob("*.sql"))
        self.assertGreater(len(migrations), 3,
                           "wallet migration count premise changed; recount the doc claim")

    def test_overview_quarkus_versions_match_poms(self):
        # Loop 197 characterization pin: every Quarkus framework cell in the
        # Services Overview table must equal the quarkus-bom parent version
        # in that module's pom (backend/<name> or backend/simulators/<name>).
        text = SERVICES_MD.read_text(encoding="utf-8")
        start = text.index("## Services Overview")
        end = text.index("## Service Details", start)
        checked = 0
        for line in text[start:end].splitlines():
            m = re.match(r"^\| \*\*([^*]+)\*\*\s*\|[^|]*\|\s*Quarkus (\d+\.\d+\.\d+)\s*\|", line)
            if not m:
                continue
            name, cell_version = m.groups()
            pom = None
            for candidate in (REPO_ROOT / "backend" / name / "pom.xml",
                              REPO_ROOT / "backend" / "simulators" / name / "pom.xml"):
                if candidate.is_file():
                    pom = candidate
                    break
            self.assertIsNotNone(pom, f"{name}: Quarkus overview row without pom")
            pom_text = pom.read_text(encoding="utf-8", errors="ignore")
            pm = re.search(r"<artifactId>quarkus-bom</artifactId>\s*<version>([^<]+)</version>", pom_text)
            self.assertIsNotNone(pm, f"{name}: quarkus-bom version not found in pom")
            self.assertEqual(cell_version, pm.group(1).strip(),
                             f"{name}: overview Quarkus {cell_version} != pom {pm.group(1)}")
            checked += 1
        self.assertGreaterEqual(checked, 8, "quarkus overview rows vanished; pin is vacuous")

    def _service_details_span(self):
        text = SERVICES_MD.read_text(encoding="utf-8")
        start = text.index("## Service Details")
        return text[start:text.index("## Testing Infrastructure", start)]

    def test_service_details_list_all_five_simulators(self):
        span = self._service_details_span()
        sim_span = span[span.index("### External Service Simulators"):]
        for heading in (
            "#### 19. bi-fast-simulator (Port 8080)",
            "#### 20. dukcapil-simulator (Port 8080)",
            "#### 21. qris-simulator (Port 8080)",
            "#### 22. biller-simulator (Port 8080)",
            "#### 23. va-simulator (Port 8080)",
        ):
            self.assertIn(heading, sim_span)
        for name in ("bi-fast-simulator", "dukcapil-simulator", "qris-simulator",
                     "biller-simulator", "va-simulator"):
            containerfile = (REPO_ROOT / "backend" / "simulators" / name / "Containerfile").read_text(encoding="utf-8")
            self.assertIn("EXPOSE 8080", containerfile, name)
        biller_span = sim_span[sim_span.index("#### 22. biller-simulator"):sim_span.index("#### 23. va-simulator")]
        for path in ("/api/v1/biller/inquiry", "/api/v1/biller/pay",
                     "/api/v1/biller/status/{referenceNumber}", "/api/v1/biller/health"):
            self.assertIn(path, biller_span)
        va_span = sim_span[sim_span.index("#### 23. va-simulator"):]
        for path in ("/api/v1/va/register", "/api/v1/va/inquiry", "/api/v1/va/pay",
                     "/api/v1/va/{vaNumber}", "/api/v1/health"):
            self.assertIn(path, va_span)

    def test_service_details_have_no_rotting_unit_counts(self):
        # Loop 200: Service Details bullets carried exact unit-test counts
        # (128/82/142) that no longer match the tree and rot by construction.
        # Numbers are dropped (wallet/billing bullets already count-free);
        # only ZERO-vs-nonzero of each test tree is pinned.
        span = self._service_details_span()
        self.assertIsNone(re.search(r"Unit tests \d+", span),
                          "Service Details still carries a rotting unit-test count")
        self.assertGreaterEqual(span.count("Unit tests"), 3,
                                "unit-test bullets vanished; pin is vacuous")
        for svc in ("account-service", "auth-service", "transaction-service"):
            test_dir = REPO_ROOT / "backend" / svc / "src" / "test"
            self.assertTrue(test_dir.is_dir() and list(test_dir.rglob("*.java")),
                            f"{svc}: test tree premise changed")

    def test_statement_mechanism_matches_code(self):
        # Loop 200: statement generation is @Async REST-triggered with
        # S3-compatible storage — not Kafka-driven.
        span = self._service_details_span()
        self.assertNotIn("via Kafka", span)
        stmt = REPO_ROOT / "backend" / "statement-service" / "src" / "main"
        self.assertTrue((stmt / "java/id/payu/statement/adapter/storage"
                         / "S3StorageAdapter.java").is_file())
        service = (stmt / "java/id/payu/statement/application/service"
                   / "StatementService.java").read_text(encoding="utf-8", errors="ignore")
        self.assertRegex(service, r"(?m)^\s*@Async\s*$")
        self.assertIn("`@Async`", span)
        self.assertIn("S3-compatible", span)
        listeners = [p for p in stmt.rglob("*.java")
                     if "@KafkaListener" in p.read_text(encoding="utf-8", errors="ignore")]
        self.assertEqual([], listeners, "statement-service gained a Kafka listener; doc must revisit")

    def test_billing_paths_are_full_mappings(self):
        # Loop 200: billing bullet listed bare paths; controllers map
        # /api/v1/billers and /api/v1/payments.
        span = self._service_details_span()
        self.assertIn("/api/v1/billers", span)
        self.assertIn("/api/v1/payments", span)
        web = (REPO_ROOT / "backend" / "billing-service" / "src" / "main"
               / "java/id/payu/billing/adapter/web")
        self.assertIn('"/api/v1/billers"',
                      (web / "BillerController.java").read_text(encoding="utf-8", errors="ignore"))
        self.assertIn('"/api/v1/payments"',
                      (web / "PaymentController.java").read_text(encoding="utf-8", errors="ignore"))

    def _testing_infra_span(self):
        text = SERVICES_MD.read_text(encoding="utf-8")
        start = text.index("## Testing Infrastructure")
        return text[start:text.index("## Summary", start)]

    def test_testing_infra_scripts_exist(self):
        # Characterization: the Test Commands block names real scripts.
        span = self._testing_infra_span()
        for script in ("run-all-tests.sh", "test-single-service.sh"):
            self.assertIn(script, span)
            self.assertTrue((REPO_ROOT / "scripts" / script).is_file(), script)
        for e2e in ("backend/kyc-service/tests/e2e/test_kyc_workflow.py",
                    "backend/analytics-service/tests/e2e/test_analytics_workflow.py"):
            self.assertTrue((REPO_ROOT / e2e).is_file(), e2e)

    def test_jacoco_command_is_qualified(self):
        # The blanket `jacoco:report` command only works for services whose
        # pom binds the report goal; the doc must say so.
        span = self._testing_infra_span()
        self.assertIn("jacoco:report", span)
        self.assertIn("binds", span)
        backend = REPO_ROOT / "backend"
        bound = [p.parent.name for p in backend.glob("*/pom.xml")
                 if "jacoco-maven-plugin" in p.read_text(encoding="utf-8", errors="ignore")
                 and "<goal>report</goal>" in p.read_text(encoding="utf-8", errors="ignore")]
        self.assertEqual(13, len(bound), "jacoco report-goal pom set changed; recount the doc qualification")

    def test_known_issues_rows_are_current(self):
        span = self._testing_infra_span()
        # Stale affected-services list (backoffice has no Testcontainers,
        # nine users were omitted) must be gone.
        self.assertNotIn("billing, notification, partner, backoffice", span)
        # Both "fix" rows were already applied in code.
        sec_cfg = (REPO_ROOT / "backend" / "shared" / "security-starter" / "src" / "main"
                   / "java/id/payu/security/config/SecurityAutoConfiguration.java")
        self.assertIn('name = "encryption-enabled"',
                      sec_cfg.read_text(encoding="utf-8", errors="ignore"))
        self.assertGreaterEqual(span.count("Sudah diterapkan"), 2,
                                "closed Known Issues rows must be marked applied")

    def test_dated_warning_errata_and_summary_ticket_ids(self):
        text = SERVICES_MD.read_text(encoding="utf-8")
        # The dated warning bullet stays (snapshot), but an errata must note
        # its TODOS pointer no longer resolves.
        self.assertIn("Errata 2026-12-13", text)
        todos = (REPO_ROOT / "docs" / "roadmap" / "TODOS.md").read_text(
            encoding="utf-8", errors="ignore")
        self.assertNotIn("INTEGRATION-CTX", todos)
        # Summary is undated/current: closed ticket IDs must not be cited.
        summary = text[text.index("## Summary"):]
        self.assertNotIn("ACCOUNT-007", summary)
        self.assertNotIn("CB-006", summary)

    def test_integration_service_has_no_iso20022_claim(self):
        # integration-service speaks SWIFT MT / SOAP / OJK formats; no
        # ISO20022 (pacs/camt) support exists in its source tree.
        text = SERVICES_MD.read_text(encoding="utf-8")
        self.assertIsNone(re.search(r"iso20022", text, re.IGNORECASE))
        self.assertIn("Swift MT", text)
        integration_main = (REPO_ROOT / "backend" / "integration-service"
                            / "src" / "main")
        offenders = [str(p.relative_to(REPO_ROOT)) for p in integration_main.rglob("*")
                     if p.is_file()
                     and re.search(r"iso20022|pacs\.|camt\.",
                                   p.read_text(encoding="utf-8", errors="ignore"), re.IGNORECASE)]
        self.assertEqual([], offenders)
        message_type = next(integration_main.rglob("MessageType.java"))
        body = message_type.read_text(encoding="utf-8", errors="ignore")
        self.assertIn("SWIFT_MT103", body)
        self.assertIn("SWIFT_MT940", body)

    def test_product_catalog_has_no_dynamic_fee_claim(self):
        # product-catalog stores generic admin-editable parameters; there is
        # no fee calculation anywhere in its main source tree.
        text = SERVICES_MD.read_text(encoding="utf-8")
        self.assertNotIn("Dynamic fee calculation", text)
        catalog_main = (REPO_ROOT / "backend" / "product-catalog-service"
                        / "src" / "main")
        definition = next(catalog_main.rglob("ProductDefinition.java"))
        self.assertIn("updateParameters",
                      definition.read_text(encoding="utf-8", errors="ignore"))
        fee_hits = [str(p.relative_to(REPO_ROOT)) for p in catalog_main.rglob("*.java")
                    if re.search(r"fee",
                                 p.read_text(encoding="utf-8", errors="ignore"), re.IGNORECASE)]
        self.assertEqual([], fee_hits)

    def _service_section(self, heading, next_heading):
        text = SERVICES_MD.read_text(encoding="utf-8")
        start = text.index(heading)
        return text[start:text.index(next_heading, start)]

    def test_compliance_kafka_mechanism_matches_code(self):
        # compliance carries Kafka client configuration only; no listener or
        # template use exists in src/main (health proves intent).
        span = self._service_section("#### 5. compliance-service", "#### 6.")
        self.assertIn("NOT_CONFIGURED", span)
        self.assertIn("spring-kafka", span)
        yml = (REPO_ROOT / "backend" / "compliance-service" / "src" / "main"
               / "resources" / "application.yml").read_text(encoding="utf-8", errors="ignore")
        self.assertIn("MdcKafkaProducerInterceptor", yml)
        self.assertIn("MdcKafkaConsumerInterceptor", yml)
        main = (REPO_ROOT / "backend" / "compliance-service" / "src" / "main" / "java")
        hits = [str(p.relative_to(REPO_ROOT)) for p in main.rglob("*.java")
                if re.search(r"KafkaListener|KafkaTemplate|ConsumerRecord",
                             p.read_text(encoding="utf-8", errors="ignore"))]
        self.assertEqual([], hits)
        health = next(main.rglob("HealthController.java"))
        self.assertIn("NOT_CONFIGURED",
                      health.read_text(encoding="utf-8", errors="ignore"))

    def test_cms_content_types_match_allowable_values(self):
        # CMS content types are BANNER/PROMO/ALERT/POPUP; there is no
        # notification content type.
        span = self._service_section("#### 15. cms-service", "#### 16.")
        self.assertNotIn("In-app notification content", span)
        self.assertIn("ALERT", span)
        request = next((REPO_ROOT / "backend" / "cms-service" / "src" / "main").rglob("ContentRequest.java"))
        body = request.read_text(encoding="utf-8", errors="ignore")
        self.assertIn('allowableValues = {"BANNER", "PROMO", "ALERT", "POPUP"}', body)
        for content_type in ("BANNER", "PROMO", "ALERT", "POPUP"):
            self.assertIn(content_type, span)
            self.assertIn(content_type, body)

    def test_analytics_recommendations_are_rule_based(self):
        # Recommendations come from threshold rules; ML libraries are
        # declared in requirements but never imported in src/app.
        span = self._service_section("#### 18. analytics-service", "#### 19.")
        self.assertNotIn("ML Recommendations", span)
        # Overview row must not keep the stale ML label either (L-722:
        # fix every copy of the same claim).
        self.assertNotIn("ml recommendations", SERVICES_MD.read_text(encoding="utf-8").lower())
        self.assertIn("Rule-based", span)
        self.assertIn("requirements.txt", span)
        requirements = (REPO_ROOT / "backend" / "analytics-service"
                        / "requirements.txt").read_text(encoding="utf-8", errors="ignore")
        for declared in ("scikit-learn", "pandas", "torch"):
            self.assertIn(declared, requirements)
        app = REPO_ROOT / "backend" / "analytics-service" / "src" / "app"
        imports = [str(p.relative_to(REPO_ROOT)) for p in app.rglob("*.py")
                   if re.search(r"sklearn|torch|pandas",
                                p.read_text(encoding="utf-8", errors="ignore"))]
        self.assertEqual([], imports)
        engine = next(app.rglob("recommendation_engine.py"))
        body = engine.read_text(encoding="utf-8", errors="ignore")
        self.assertIn("> 20", body)
        self.assertIn("> 30", body)

    def test_pact_interaction_count_matches_committed_artifacts(self):
        # Platform matrix claimed 40 pact interactions; the committed
        # simulator pact JSONs (the only pact artifacts in-repo) hold 36
        # (9+7+6+7+7). Partner-service defines 2 more interactions in its
        # consumer test at test time — generated, not committed — so the
        # row counts committed artifacts only.
        pact_files = sorted((REPO_ROOT / "backend" / "simulators").glob(
            "*/src/test/resources/pacts/*.json"))
        self.assertEqual(len(pact_files), 5, "expected one pact file per simulator")
        total = sum(len(json.loads(f.read_text(encoding="utf-8"))["interactions"])
                    for f in pact_files)
        self.assertEqual(total, 36, "committed pact interaction count stale")
        text = SERVICES_MD.read_text(encoding="utf-8")
        row = next(line for line in text.splitlines() if "**API Contracts**" in line)
        self.assertIn(f"{total} interaksi pact ter-commit di 5 simulator", row)
        self.assertNotIn("40 interaksi", text)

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

    def test_fx_rate_updates_are_not_daily(self):
        # fx rates refresh on a 15-minute cron (FxRateUpdateScheduler
        # default and application.yml pin the same expression), not daily.
        span = self._service_section("#### 11. fx-service", "#### 12.")
        self.assertNotIn("Daily rate updates", span)
        self.assertIn("every 15 minutes", span)
        scheduler = next((REPO_ROOT / "backend" / "fx-service" / "src" / "main").rglob("FxRateUpdateScheduler.java"))
        self.assertIn("*/15", scheduler.read_text(encoding="utf-8", errors="ignore"))
        yml = (REPO_ROOT / "backend" / "fx-service" / "src" / "main"
               / "resources" / "application.yml").read_text(encoding="utf-8", errors="ignore")
        self.assertIn('update-rates-cron: "0 */15 * * * *"', yml)

    def test_product_catalog_has_no_fees_catalog_claim(self):
        # Both copies (overview row + detail heading) must drop the
        # "products & fees catalog" claim: fees exist only as generic
        # parameter values in seed data, never as calculation.
        text = SERVICES_MD.read_text(encoding="utf-8")
        self.assertNotIn("products & fees catalog", text)
        self.assertIn("Banking products catalog", text)

    def test_wallet_detail_names_existing_test_classes(self):
        # The wallet detail bullet named WalletServiceTest, which does
        # not exist; the classes that do are WalletControllerTest,
        # WalletServiceTransferTest, and ArchitectureTest.
        span = self._service_section("#### 3. wallet-service", "#### 4.")
        self.assertNotIn("(WalletServiceTest,", span)
        self.assertIn("WalletControllerTest", span)
        self.assertIn("WalletServiceTransferTest", span)
        self.assertIn("ArchitectureTest", span)
        test_root = REPO_ROOT / "backend" / "wallet-service" / "src" / "test"
        for name in ("WalletControllerTest.java", "WalletServiceTransferTest.java", "ArchitectureTest.java"):
            self.assertTrue(next(test_root.rglob(name)).is_file(), name)

    def test_header_cluster_status_matches_deployed_state(self):
        # Header status is a present-tense sync line, not a dated
        # snapshot: it must describe the cluster that actually exists
        # (sandbox2214 OCP 4.22.27: non-prod bootstrapped, 9 node Ready,
        # 0 PayU ArgoCD apps, prod 0 workload).
        header = "\n".join(SERVICES_MD.read_text(encoding="utf-8").splitlines()[:8])
        self.assertNotIn("5.0.4", header)
        self.assertNotIn("4.22.25", header)
        self.assertNotIn("4.18.59", header)
        self.assertNotIn("33 deployment/env", header)
        self.assertNotIn("Argo CD per-service Synced", header)
        self.assertIn("4.22.27", header)
        self.assertIn("sandbox2214", header)
        self.assertIn("node Ready", header)
        self.assertIn("bootstrapped non-prod", header)
        self.assertIn("`payu-dev` 32/32", header)
        self.assertIn("`payu-preprod` 35/35", header)
        self.assertIn("CNPG `payu-database` 3/3 healthy", header)
        self.assertIn("Service Mesh 3.4", header)
        self.assertIn("`payu` (prod) 30/30 Rollout Healthy", header)
        self.assertIn("lab waiver 2026-12-27", header)
        self.assertNotIn("belum di-bootstrap", header)
        self.assertNotIn("0 namespace `payu-*`", header)
        self.assertIn("0 PayU ArgoCD Application/ApplicationSet", header)
        # Premise guard: repo defines the five env namespaces and the dev
        # web-app overlay referenced by the historical sandbox147 snapshot.
        ns = (REPO_ROOT / "infrastructure" / "foundation" / "namespaces"
              / "base" / "namespaces.yaml").read_text(encoding="utf-8")
        for name in ("payu-dev", "payu-sit", "payu-uat", "payu-preprod", "payu"):
            self.assertIn(f"name: {name}", ns, name)
        dev_overlay = (
            REPO_ROOT / "infrastructure" / "workloads" / "overlays" / "payu-dev" / "web-app" / "kustomization.yaml"
        ).read_text(encoding="utf-8")
        self.assertIn('newTag: "1.18.164"', dev_overlay)

    def test_notification_detail_matches_code(self):
        # SMS/Push providers default fail-closed (NONE); the REST path
        # is /api/v1/notifications; billing-payment-events is disabled
        # and split-bill events send IN_APP to the resolved recipient.
        text = SERVICES_MD.read_text(encoding="utf-8")
        self.assertNotIn("Multi-channel", text)
        span = self._service_section("#### 7. notification-service", "#### 8.")
        self.assertIn("/api/v1/notifications", span)
        self.assertIn("fail-closed", span)
        yml = (REPO_ROOT / "backend" / "notification-service" / "src" / "main"
               / "resources" / "application.yml").read_text(encoding="utf-8", errors="ignore")
        self.assertIn("SMS_PROVIDER:NONE", yml)
        self.assertIn("PUSH_PROVIDER:NONE", yml)
        self.assertRegex(yml, r"billing-payment-events:[\s\S]{0,400}?enabled: false")
        resource = next((REPO_ROOT / "backend" / "notification-service" / "src" / "main").rglob("NotificationResource.java"))
        self.assertIn('@Path("/api/v1/notifications")',
                      resource.read_text(encoding="utf-8", errors="ignore"))
        for channel in ("wallet-events:", "transaction-events:", "payment-events:"):
            self.assertIn(channel, yml)
        service = next((REPO_ROOT / "backend" / "notification-service" / "src" / "main").rglob("NotificationService.java"))
        service_body = service.read_text(encoding="utf-8", errors="ignore")
        self.assertIn("case PUSH, IN_APP -> pushSender.send", service_body)
        self.assertIn("List.of(NotificationChannel.PUSH, NotificationChannel.EMAIL, NotificationChannel.SMS)",
                      service_body)
        self.assertIn("split-bill-events", span)
        self.assertIn("IN_APP", span)
        consumer = next((REPO_ROOT / "backend" / "notification-service" / "src" / "main").rglob("EventConsumer.java"))
        consumer_body = consumer.read_text(encoding="utf-8", errors="ignore")
        self.assertNotIn("deliberate no-op", consumer_body)
        self.assertIn('@Incoming("split-bill-events")', consumer_body)
        self.assertIn("recipientUserId", consumer_body)
        self.assertIn("split-bill-", consumer_body)

    def test_billing_detail_has_no_payment_notification_claim(self):
        # Billing publishes only subscription events via Outbox; there
        # is no payu.billing.payment-completed producer in billing.
        span = self._service_section("#### 6. billing-service", "#### 7.")
        self.assertNotIn("Kafka Events for payment notifications", span)
        self.assertIn("payu.billing.subscription-event.v1", span)
        main = REPO_ROOT / "backend" / "billing-service" / "src" / "main" / "java"
        hits = [str(p.relative_to(REPO_ROOT)) for p in main.rglob("*.java")
                if "payment-completed" in p.read_text(encoding="utf-8", errors="ignore")]
        self.assertEqual([], hits)
        adapter = next(main.rglob("SubscriptionEventAdapter.java"))
        self.assertIn("payu.billing.subscription-event.v1",
                      adapter.read_text(encoding="utf-8", errors="ignore"))

    def test_auth_detail_matches_code(self):
        # Login is OIDC authorization-code + PKCE (no password grant in
        # src/main); callback errors are 400/429/503 (+500 fallback) with
        # 401 only on /validate and 423 only in step-up verify; callback
        # rate limit is 30/min; the 5/15 lockout numbers are unconsumed
        # config (lockout lives in Keycloak bruteForceProtected).
        span = self._service_section("#### 2. auth-service", "#### 3.")
        self.assertNotIn("Password grant masih dipakai", span)
        self.assertNotIn("200 / 401 invalid / 423 locked", span)
        self.assertNotIn("Rate limiting 10/min per IP/account", span)
        self.assertNotIn("(5 attempts / 15 min)", span)
        self.assertIn("authorization-code + PKCE", span)
        self.assertIn("30/min", span)
        main = REPO_ROOT / "backend" / "auth-service" / "src" / "main"
        keycloak = next(main.rglob("KeycloakService.java")).read_text(encoding="utf-8", errors="ignore")
        self.assertIn('grant_type", "authorization_code"', keycloak)
        java_texts = [p.read_text(encoding="utf-8", errors="ignore") for p in main.rglob("*.java")]
        self.assertFalse(any('grant_type", "password"' in t for t in java_texts))
        self.assertFalse(any("maxLoginAttempts" in t or "lockout-duration" in t for t in java_texts))
        controller = next(main.rglob("AuthController.java")).read_text(encoding="utf-8", errors="ignore")
        self.assertIn("@RateLimit(requests = 30", controller)
        self.assertIn("Credentials never reach this service", controller)

    def test_account_detail_has_no_kyc_completed_event(self):
        # The account outbox publisher emits only user-created and
        # user-updated; there is no kyc-completed event in account-service.
        span = self._service_section("#### 1. account-service", "#### 2.")
        self.assertNotIn("kyc-completed", span)
        self.assertIn("(user-created, user-updated)", span)
        main = REPO_ROOT / "backend" / "account-service" / "src" / "main"
        adapter = next(main.rglob("KafkaUserEventPublisherAdapter.java")).read_text(encoding="utf-8", errors="ignore")
        self.assertIn("payu.account.user-created.v1", adapter)
        self.assertIn("payu.account.user-updated.v1", adapter)
        hits = [str(p.relative_to(REPO_ROOT)) for p in main.rglob("*.java")
                if "kyc-completed" in p.read_text(encoding="utf-8", errors="ignore").lower()]
        self.assertEqual([], hits)

    def test_fx_detail_lists_all_supported_currencies(self):
        span = self._service_section("#### 11. fx-service", "#### 12.")
        self.assertIn("JPY", span)
        self.assertIn("CNY", span)
        service = next((REPO_ROOT / "backend" / "fx-service" / "src" / "main").rglob("FxRateService.java"))
        body = service.read_text(encoding="utf-8", errors="ignore")
        for code in ("IDR", "USD", "EUR", "SGD", "JPY", "GBP", "AUD", "CNY"):
            self.assertIn(f'"{code}"', body)

    def test_notification_detail_lists_kyc_consumers(self):
        span = self._service_section("#### 7. notification-service", "#### 8.")
        self.assertIn("kyc-verified-events", span)
        self.assertIn("kyc-failed-events", span)
        consumer = next((REPO_ROOT / "backend" / "notification-service" / "src" / "main").rglob("EventConsumer.java"))
        body = consumer.read_text(encoding="utf-8", errors="ignore")
        for channel in ("wallet-events", "transaction-events", "payment-events",
                        "billing-payment-events", "split-bill-events",
                        "kyc-verified-events", "kyc-failed-events"):
            self.assertIn(f'@Incoming("{channel}")', body)

    def test_analytics_detail_lists_all_hypertables(self):
        span = self._service_section("#### 18. analytics-service", "### External")
        self.assertIn("fraud scores", span)
        database = (REPO_ROOT / "backend" / "analytics-service" / "src" / "app" / "database.py").read_text(encoding="utf-8", errors="ignore")
        for table in ("transaction_analytics", "wallet_balance_history",
                      "user_activity_analytics", "fraud_scores"):
            self.assertIn(f"create_hypertable('{table}'", database)

    def test_billing_detail_reflects_full_biller_enum(self):
        span = self._service_section("#### 6. billing-service", "#### 7.")
        self.assertIn("23 BillerType", span)
        enum_body = (REPO_ROOT / "backend" / "billing-service" / "src" / "main"
                     / "java" / "id" / "payu" / "billing" / "domain" / "model" / "BillerType.java").read_text(encoding="utf-8", errors="ignore")
        for value in ("PLN", "PDAM", "BPJS", "GOPAY", "INDOVISION", "FIFASTRA"):
            self.assertIn(value + "(", enum_body)

    def test_partner_overview_note_matches_snapbi_endpoints(self):
        # Overview note must name the implemented SNAP-BI surface (v1.0
        # transfer-va + legacy /v1/partner aliases), not an undefined
        # "Basic" tier that appears nowhere in partner-service source.
        text = SERVICES_MD.read_text(encoding="utf-8")
        row = next(l for l in text.splitlines() if "**partner-service**" in l)
        self.assertNotIn("SNAP BI Basic", row)
        self.assertIn("transfer-va", row)
        controller = next((REPO_ROOT / "backend" / "partner-service" / "src" / "main").rglob("SnapBiController.java"))
        body = controller.read_text(encoding="utf-8", errors="ignore")
        self.assertIn("/v1.0/transfer-va/payment", body)
        self.assertIn("/v1/partner/payments", body)
        main = REPO_ROOT / "backend" / "partner-service" / "src" / "main"
        hits = [str(p.relative_to(REPO_ROOT)) for p in main.rglob("*.java")
                if "Basic" in p.read_text(encoding="utf-8", errors="ignore")]
        self.assertEqual([], hits)

    def test_performance_row_matches_artifacts(self):
        # The matrix row must not deny the Gatling module that exists in
        # the tree (tests/performance/pom.xml + 5 concrete simulations +
        # BaseSimulation). Compilation evidence stays historical (L-800);
        # this static pin only guards the textual claim vs filesystem.
        text = SERVICES_MD.read_text(encoding="utf-8")
        row = next(l for l in text.splitlines() if "**Performance Testing**" in l)
        self.assertNotIn("Gatling belum ada", row)
        self.assertIn("Gatling", row)
        self.assertIn("profil beban produksi belum tervalidasi", row)
        perf = REPO_ROOT / "tests" / "performance"
        pom = (perf / "pom.xml").read_text(encoding="utf-8", errors="ignore")
        self.assertIn("gatling", pom.lower())
        scala_dir = perf / "src" / "test" / "scala"
        concrete = [p for p in scala_dir.rglob("*.scala")
                    if p.name != "BaseSimulation.scala"
                    and "extends Simulation" in p.read_text(encoding="utf-8", errors="ignore")]
        self.assertEqual(len(concrete), 5)
        self.assertTrue(any("BaseSimulation" in p.name for p in scala_dir.rglob("*.scala")))

    def test_todos_header_matches_deployed_state(self):
        # The TODOS header is a present-tense sync line: on the current
        # sandbox2214 cluster (live bootstrap 2026-12-26) has non-prod
        # bootstrapped; prod promotion stays gated. The previous sandbox147
        # snapshot stays as dated history outside the first 20 lines, and
        # PLAT-DRIFT-001 must carry errata.
        text = (REPO_ROOT / "docs" / "roadmap" / "TODOS.md").read_text(encoding="utf-8")
        header = "\n".join(text.splitlines()[:20])
        self.assertIn("Core Banking MVP", header)
        self.assertNotIn("payu-sit` + `payu-uat` live", header)
        self.assertNotIn("OCP 5.0.4", header)
        self.assertNotIn("4.22.25", header)
        self.assertNotIn("4.18.59", header)
        self.assertNotIn("sandbox147", header)
        self.assertIn("full prod Playwright 464/464 passed (21.3m)", header)
        self.assertIn("sandbox2214", header)
        self.assertIn("4.22.27", header)
        self.assertIn("node Ready", header)
        self.assertIn("bootstrapped non-prod", header)
        self.assertIn("`payu-dev` 32/32", header)
        self.assertIn("CNPG `payu-database` 3/3 healthy", header)
        self.assertIn("Service Mesh 3.4", header)
        self.assertIn("`payu` (prod) 30/30 Rollout Healthy", header)
        self.assertNotIn("belum di-bootstrap", header)
        self.assertNotIn("0 namespace `payu-*`", header)
        self.assertIn("| **Last Release** | `v1.18.163` (2026-12-17) |", header)
        self.assertNotIn("v1.18.150", header)
        self.assertIn("snapshot historis sandbox147", text.lower())
        active = text[text.index("## 🔴 Active Tickets"):]
        self.assertNotIn("- **[BLOCKED: ENV-BOOTSTRAP-001]**", active)
        self.assertIn("✅ **[CLOSED 2026-12-27 — lab waiver] DEPLOY-ENV-001**", active)
        plat_drift = next(l for l in text.splitlines() if l.startswith("| PLAT-DRIFT-001"))
        self.assertIn("Errata 2026-12-13", plat_drift)
        self.assertIn("Errata 2026-12-17", plat_drift)
        self.assertIn("Errata 2026-12-26", plat_drift)
        self.assertIn("upgrade selesai", plat_drift)
        self.assertIn("sandbox2214", plat_drift)
        # Premise guard: repo still defines all five env namespaces plus cicd
        # and pins the dev web-app image still referenced by history.
        ns = (REPO_ROOT / "infrastructure" / "foundation" / "namespaces"
              / "base" / "namespaces.yaml").read_text(encoding="utf-8")
        for name in ("payu-dev", "payu-sit", "payu-uat", "payu-preprod", "payu", "payu-cicd"):
            self.assertIn(f"name: {name}", ns, name)
        dev_overlay = (
            REPO_ROOT / "infrastructure" / "workloads" / "overlays" / "payu-dev" / "web-app" / "kustomization.yaml"
        ).read_text(encoding="utf-8")
        self.assertIn('newTag: "1.18.164"', dev_overlay)
        root_overlay = (
            REPO_ROOT / "infrastructure" / "workloads" / "overlays" / "payu-dev" / "kustomization.yaml"
        ).read_text(encoding="utf-8")
        self.assertIn('newTag: "1.18.164"', root_overlay)

    def test_ingress_and_env_snapshots_scoped_to_live_cluster(self):
        # Live sandbox147 has only IngressController default + router-default,
        # no shared-ingress/Route53 fajjjar routes; sit/uat/preprod/payu have
        # 0 deployments and no ArgoCD Applications. Dated errata must keep
        # historical snapshots from reading as current state.
        infra = (REPO_ROOT / "docs" / "operations" / "INFRASTRUCTURE_DEPLOYMENT.md").read_text(encoding="utf-8")
        ingress = infra[infra.index("### 8. Deploy Shared Ingress"):infra.index("Apply shared IngressController")]
        self.assertIn("Status live sandbox147 (2026-12-18)", ingress)
        self.assertIn("hanya IngressController `default`", ingress)
        self.assertIn("router-default-*", ingress)
        self.assertIn("BUKAN status live sandbox147", ingress)
        dev = (REPO_ROOT / "docs" / "operations" / "INFRASTRUCTURE_DEPLOYMENT_DEV.md").read_text(encoding="utf-8")
        self.assertIn("Errata 2026-12-18 (sandbox147)", dev)
        self.assertIn("tanpa `shared-ingress`/`shared-ingress-cert`", dev)
        for env in ("SIT", "UAT", "PREPROD", "PROD"):
            text = (REPO_ROOT / "docs" / "operations" / f"INFRASTRUCTURE_DEPLOYMENT_{env}.md").read_text(encoding="utf-8")
            start = text.index("## As-built 1.18.0")
            nxt = text.find("\n## ", start + 1)
            section = text[start:nxt if nxt != -1 else len(text)]
            self.assertIn("applications,applicationsets -n openshift-gitops", section, env)
            if env == "PROD":
                self.assertIn("Errata 2026-12-18 (sandbox147)", section, env)
                self.assertIn("0 deployment", section, env)
            else:
                self.assertIn("Status live sandbox147 (2026-12-18 bootstrap)", section, env)
                self.assertIn("33/33 deployment Ready", section, env)
                self.assertNotIn("0 deployment", section, env)
        compat = (REPO_ROOT / "docs" / "guides" / "LITMUS_CHAOS_OPENSHIFT_COMPATIBILITY.md").read_text(encoding="utf-8")
        self.assertIn("infrastructure/platform/security/litmus/scc.yaml", compat)
        self.assertNotIn("infrastructure/platform/chaos/litmus-scc.yaml", compat)

    def test_infrastructure_runbook_podman_command_services_exist(self):
        runbook = (REPO_ROOT / "docs" / "operations" / "INFRASTRUCTURE_DEPLOYMENT.md").read_text(encoding="utf-8")
        line = next(l for l in runbook.splitlines()
                    if "podman compose -f infrastructure/local/podman/podman-compose.yml up -d" in l)
        services = line.split("up -d", 1)[1].split()
        compose = (REPO_ROOT / "infrastructure" / "local" / "podman" / "podman-compose.yml").read_text(encoding="utf-8")
        self.assertGreaterEqual(len(services), 4)
        for service in services:
            self.assertRegex(compose, rf"(?m)^  {re.escape(service)}:$", service)
        self.assertNotIn("artemis", services)
        self.assertIn("payu-broker-hdls-svc", services)

    def test_infrastructure_runbook_control_matches_live_cluster(self):
        # Shared MOP Document Control is a present-tense sync line:
        # keep it on the live sandbox2214 state (OCP 4.22.27, 14 node
        # Ready, non-prod bootstrapped, 0 PayU ArgoCD apps, prod 0 workload).
        path = REPO_ROOT / "docs" / "operations" / "INFRASTRUCTURE_DEPLOYMENT.md"
        text = path.read_text(encoding="utf-8")
        control = text[:text.index("## Execution Rules")]
        rows = [l for l in control.splitlines() if l.startswith("| Current cluster (audit")]
        self.assertEqual(1, len(rows))
        row = rows[0]
        self.assertIn("OCP 4.22.27", row)
        self.assertNotIn("4.20.49", row)
        self.assertNotIn("4.22.25", row)
        self.assertNotIn("4.18.59", row)
        self.assertIn("sandbox2214", row)
        self.assertIn("node Ready", row)
        self.assertIn("bootstrapped non-prod", row)
        self.assertIn("`payu-dev` 32/32", row)
        self.assertIn("`payu-preprod` 35/35", row)
        self.assertIn("CNPG `payu-database` 3/3 healthy", row)
        self.assertIn("Service Mesh 3.4", row)
        self.assertIn("0 PayU ArgoCD Application/ApplicationSet", row)
        self.assertIn("3 CRD Litmus chaos", row)
        self.assertIn("0 chaos resources in prod", row)
        self.assertIn("`payu` (prod) 30/30 Rollout Healthy", row)
        self.assertNotIn("belum di-bootstrap", row)
        self.assertNotIn("0 namespace `payu-*`", row)
        self.assertIn("| Last verified date | 2026-12-27 |", control)
        historical = next(l for l in control.splitlines()
                          if l.startswith("| Last sandbox147 snapshot (historical)"))
        self.assertIn("OCP 4.22.25", historical)
        self.assertIn("32/32", historical)
        self.assertIn("464/464", historical)
        self.assertIn("33/33", historical)
        self.assertIn("Flyway account v117/wallet v125", historical)
        for svc, expected in (("account-service", 117), ("wallet-service", 125)):
            mig = REPO_ROOT / "backend" / svc / "src" / "main" / "resources" / "db" / "migration"
            self.assertTrue(mig.is_dir(), mig)
            nums = [int(m.group(1)) for p in mig.glob("V*.sql")
                    if (m := re.match(r"V(\d+)__", p.name))]
            self.assertEqual(expected, max(nums), svc)
        self.assertNotIn("host masih domain lama", text)
        self.assertIn("Status live sandbox147 (2026-12-18)", text)
        self.assertIn("mesh PayU belum diterapkan ke `payu-dev`", text)
        self.assertIn("Operator CSV caveat (audit 2026-12-18)", control)
        self.assertIn("cert-manager-operator.v1.20.1", control)
        self.assertIn("openshift-gitops-operator.v1.21.11", control)
        audit_start = text.index("### Fresh-cluster audit (sandbox2214, 2026-12-26)")
        audit = text[audit_start:text.index("## Execution Rules")]
        for token in (
            "apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com",
            "payu-cicd",
            "payu-dev",
            "payu-sit",
            "payu-uat",
            "payu-preprod",
            "payu",
            "NotFound",
            "ApplicationSet `bootstrap`",
            "0 CRD chaos",
            "sandbox147",
        ):
            self.assertIn(token, audit, token)

    def test_gitops_handoff_and_dev_expectation_match_live_cluster(self):
        text = (REPO_ROOT / "docs" / "operations" / "INFRASTRUCTURE_DEPLOYMENT.md").read_text(encoding="utf-8")
        section = text[text.index("### 11. GitOps Handoff"):text.index("## Post-Deployment", text.index("### 11. GitOps Handoff"))]
        self.assertIn("no ArgoCD Application or ApplicationSet objects", section)
        self.assertIn("`payu-dev` 32/32 deployment Ready", section)
        self.assertIn("`payu-sit`/`payu-uat`/`payu-preprod` 33/33 deployment Ready", section)
        self.assertIn("`payu` (prod) 30/30 Rollout Healthy", section)
        self.assertNotIn("live ApplicationSets generate", section)
        self.assertNotIn("UAT/preprod/prod remain release gates", section)
        dev = text[text.index("Expected result for current"):text.index("### 11. GitOps Handoff")]
        self.assertIn("32/32 deployments Ready", dev)
        self.assertIn("43/43 pods Running", dev)
        self.assertNotIn("33/33 deployments Ready", dev)
        self.assertNotIn("47/47 pods", dev)

    def test_dev_runbook_mesh_and_gitops_status_scoped(self):
        # DEV runbook must scope mesh/GitOps targets to live sandbox147:
        # no ArgoCD Application/ApplicationSet, no PeerAuthentication/
        # AuthorizationPolicy in payu-dev, 0 istio-proxy sidecars; the
        # "25 deployment meshed" claim is the base overlay annotation count.
        path = REPO_ROOT / "docs" / "operations" / "INFRASTRUCTURE_DEPLOYMENT_DEV.md"
        text = path.read_text(encoding="utf-8")
        self.assertIn("Status live sandbox147 (2026-12-18)", text)
        self.assertIn("oc get applications,applicationsets -n openshift-gitops", text)
        self.assertIn("oc get peerauthentication,authorizationpolicy -n payu-dev", text)
        self.assertIn("0 pod `payu-dev` memakai sidecar `istio-proxy`", text)
        self.assertIn("25 deployment meshed", text)
        self.assertIn("infrastructure/workloads/base", text)
        self.assertNotIn("host-nya masih domain lama", text)
        self.assertIn("api-dev.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com", text)
        self.assertNotIn("partner_dev_secret_2026", text)
        self.assertIn(
            'export PARTNER_DEV_PASSWORD="${PARTNER_DEV_PASSWORD:?set dari env/secret dev}"',
            text,
        )
        self.assertIn(
            '--from-literal=password="${PARTNER_DEV_PASSWORD:?set dari env/secret dev}"',
            text,
        )
        for token in (
            "payu-partner-user-credentials",
            "system-seed",
            "threescale-provider-account",
        ):
            self.assertIn(token, text)
        # Premise guard: the capabilities manifest still consumes the secret.
        capabilities = (
            REPO_ROOT / "infrastructure" / "platform" / "api-management"
            / "3scale" / "payu-capabilities.yaml"
        ).read_text(encoding="utf-8")
        self.assertIn("payu-partner-user-credentials", capabilities)
        injected = 0
        for k in (REPO_ROOT / "infrastructure" / "workloads" / "base").rglob("kustomization.yaml"):
            if 'sidecar.istio.io/inject: "true"' in k.read_text(encoding="utf-8", errors="ignore"):
                injected += 1
        self.assertEqual(injected, 25)

    def test_readiness_matrix_runtime_claims_scoped(self):
        # The matrix has present-tense live claims; a dated note must
        # scope them to historical sandbox404/code capability because
        # current sandbox147 is only partially bootstrapped (no PayU workloads).
        text = SERVICES_MD.read_text(encoding="utf-8")
        start = text.index("Platform Readiness Matrix")
        end = text.index("Services Requiring Immediate Test Coverage", start)
        section = text[start:end]
        self.assertIn("Catatan status runtime (2026-12-17)", section)
        self.assertIn("sandbox404", section)
        self.assertIn("kapabilitas kode", section)
        self.assertIn("sandbox147", section)
        self.assertIn("bootstrap parsial", section)
        self.assertIn("belum ada workload PayU", section)
        security = next(l for l in section.splitlines() if l.startswith("| **Security (Zero-Trust)**"))
        self.assertNotIn("mTLS STRICT dev/uat, PERMISSIVE sit", security)
        self.assertIn("target/code-ready", security)
        self.assertIn("sandbox147 belum mesh PayU", security)
        self.assertIn("0 sidecar PayU", security)
        self.assertIn("0 PeerAuthentication/AuthorizationPolicy", security)
        gateway = (REPO_ROOT / "docs" / "roadmap" / "GATEWAY_ARCH.md").read_text(encoding="utf-8")
        self.assertIn("## ⚠️ Live Drift vs Architecture Target (sandbox147, 2026-12-18)", gateway)

    def test_gateway_test_env_row_matches_test_sources(self):
        # Gateway tests mock HotRodCacheClient (unit) and use WireMock
        # downstream (integration); test profile disables OIDC/authz.
        span = self._testing_infra_span()
        rows = [l for l in span.splitlines() if l.startswith("| Gateway env config")]
        self.assertEqual(1, len(rows), "Gateway env config row missing or duplicated")
        row = rows[0]
        self.assertNotIn("Mock Redis/Keycloak", row)
        for token in ("HotRodCacheClient", "WireMock", "application-test.yaml", "OIDC", "authorization"):
            self.assertIn(token, row)
        test_root = REPO_ROOT / "backend" / "gateway-service" / "src" / "test"
        idem = next(test_root.rglob("IdempotencyFilterUnitTest.java")).read_text(encoding="utf-8", errors="ignore")
        self.assertIn("HotRodCacheClient", idem)
        integ = next(test_root.rglob("GatewayIntegrationTest.java")).read_text(encoding="utf-8", errors="ignore")
        self.assertIn("WireMockServer", integ)
        profile = (test_root / "resources" / "application-test.yaml").read_text(encoding="utf-8", errors="ignore")
        self.assertRegex(profile, r"oidc:[\s\S]{0,120}?enabled: false")
        self.assertRegex(profile, r"authorization:[\s\S]{0,120}?enabled: false")

    def test_wallet_detail_kafka_event_names_match_publisher(self):
        span = self._service_section("#### 3. wallet-service", "#### 4.")
        bullets = [l for l in span.splitlines() if l.startswith("- ✅ Kafka Events")]
        self.assertEqual(1, len(bullets))
        bullet = bullets[0]
        self.assertNotIn("wallet.created, balance.changed", bullet)
        pairs = [
            ("id.payu.wallet.created", "payu.wallet.created.v1"),
            ("id.payu.wallet.balance-changed", "payu.wallet.balance-changed.v1"),
            ("id.payu.wallet.balance-reserved", "payu.wallet.balance-reserved.v1"),
            ("id.payu.wallet.reservation-committed", "payu.wallet.reservation-committed.v1"),
            ("id.payu.wallet.reservation-released", "payu.wallet.reservation-released.v1"),
            ("id.payu.escrow.held", "payu.wallet.escrow-held.v1"),
            ("id.payu.escrow.released", "payu.wallet.escrow-released.v1"),
            ("id.payu.escrow.settled", "payu.wallet.escrow-settled.v1"),
            ("id.payu.escrow.refunded", "payu.wallet.escrow-refunded.v1"),
            ("id.payu.escrow.expired", "payu.wallet.escrow-expired.v1"),
        ]
        for ev, topic in pairs:
            self.assertIn(ev, bullet)
            self.assertIn(topic, bullet)
        pub = (REPO_ROOT / "backend" / "wallet-service" / "src" / "main" / "java"
               / "id" / "payu" / "wallet" / "adapter" / "messaging"
               / "WalletEventPublisherAdapter.java").read_text(encoding="utf-8", errors="ignore")
        for ev, topic in pairs:
            self.assertIn(f'.type("{ev}")', pub, ev)
            self.assertIn(f'"{topic}"', pub, topic)

    def test_transaction_detail_kafka_event_names_match_publisher(self):
        span = self._service_section("#### 4. transaction-service", "#### 5.")
        bullets = [l for l in span.splitlines() if "Kafka Events" in l]
        self.assertEqual(1, len(bullets))
        bullet = bullets[0]
        self.assertNotIn("transactions.initiated", bullet)
        for ev in ("initiated", "validated", "completed", "failed"):
            self.assertIn(f"id.payu.transaction.{ev}", bullet)
        pub = (REPO_ROOT / "backend" / "transaction-service" / "src" / "main" / "java"
               / "id" / "payu" / "transaction" / "adapter" / "messaging"
               / "TransactionEventPublisherAdapter.java").read_text(encoding="utf-8", errors="ignore")
        self.assertIn('TOPIC_TRANSACTION = "payu.transaction"', pub)
        for ev in ("initiated", "validated", "completed", "failed"):
            self.assertIn(f'.type("id.payu.transaction.{ev}")', pub)
            self.assertIn(f'TOPIC_TRANSACTION + ".{ev}.v1"', pub)

    def test_dispute_detail_refund_state_machine_matches_source(self):
        # SERVICES dispute detail must include the PENDING -> CANCELLED
        # transition from Refund.cancel() alongside the main lifecycle.
        span = self._service_section("#### 10. dispute-service", "#### 11.")
        bullets = [l for l in span.splitlines() if "Refund State Machine" in l]
        self.assertEqual(1, len(bullets))
        bullet = bullets[0]
        self.assertIn("PENDING -> PROCESSING -> COMPLETED/FAILED", bullet)
        self.assertIn("PENDING -> CANCELLED", bullet)
        model_dir = (REPO_ROOT / "backend" / "dispute-service" / "src" / "main"
                     / "java" / "id" / "payu" / "dispute" / "domain" / "model")
        status_src = (model_dir / "RefundStatus.java").read_text(encoding="utf-8", errors="ignore")
        body = status_src[status_src.index("{") + 1:status_src.index("}", status_src.index("{"))]
        body = re.sub(r"/\*.*?\*/", "", body, flags=re.S)
        body = re.sub(r"//.*", "", body)
        constants = set(re.findall(r"\b[A-Z][A-Z_]*\b", body))
        self.assertTrue(constants)
        self.assertEqual({"PENDING", "PROCESSING", "COMPLETED", "FAILED", "CANCELLED"}, constants)
        refund_src = (model_dir / "Refund.java").read_text(encoding="utf-8", errors="ignore")
        m = re.search(r"public void cancel\s*\([^)]*\)\s*\{", refund_src)
        self.assertIsNotNone(m)
        i = m.end()
        depth = 1
        while depth and i < len(refund_src):
            if refund_src[i] == "{":
                depth += 1
            elif refund_src[i] == "}":
                depth -= 1
            i += 1
        cancel_body = refund_src[m.end():i - 1]
        self.assertIn("status != RefundStatus.PENDING", cancel_body)
        self.assertIn("this.status = RefundStatus.CANCELLED;", cancel_body)

    def test_summary_matches_cluster_reality(self):
        # Summary is undated/current: it must reflect the bootstrapped
        # non-prod sandbox2214 state while keeping prod gated.
        text = SERVICES_MD.read_text(encoding="utf-8")
        self.assertIn("## Summary", text)
        header = "\n".join(text.splitlines()[:10])
        self.assertIn("sandbox2214", header)
        self.assertIn("bootstrapped non-prod", header)
        self.assertIn("node Ready", header)
        self.assertNotIn("belum di-bootstrap", header)
        summary = text[text.index("## Summary"):]
        self.assertNotIn("money-flow live di `payu-dev`", summary)
        self.assertNotIn("LIVE (sandbox)", summary)
        self.assertIn("sandbox2214", summary)
        self.assertIn("`payu-dev` 32/32", summary)
        self.assertIn("`payu-preprod` 35/35", summary)
        self.assertIn("CNPG 3/3 healthy", summary)
        self.assertIn("Service Mesh 3.4", summary)
        self.assertIn("`payu` (prod) 30/30 Rollout Healthy", summary)
        self.assertIn("sandbox404", summary)
        self.assertIn("sandbox147", summary)
        self.assertNotIn("E2E belum hijau", summary)
        self.assertNotIn("belum di-bootstrap", summary)
        self.assertIn("464/464", summary)


    def test_infrastructure_runbook_rules_match_live_gitops_hpa_chaos(self):
        # Live sandbox147 uses direct overlay bootstrap (no ArgoCD
        # Application/ApplicationSet objects), non-prod deletes app HPA/PDB
        # except preprod partner-service per PARTNER-PROD-007, and canonical
        # chaos gates target payu-sit/payu-preprod overlays. Rules 7/9/11 and
        # Change mode must not present target-only config as live.
        path = REPO_ROOT / "docs" / "operations" / "INFRASTRUCTURE_DEPLOYMENT.md"
        text = path.read_text(encoding="utf-8")
        control = text[:text.index("## Execution Rules")]
        change_mode = next(l for l in control.splitlines() if l.startswith("| Change mode |"))
        self.assertIn("Live sandbox2214 (2026-12-26/27) non-prod + prod bootstrapped", change_mode)
        self.assertIn("direct overlay apply", change_mode)
        self.assertIn("no ArgoCD Application/ApplicationSet objects", change_mode)
        self.assertIn("target mode", change_mode)
        self.assertNotIn("is unbootstrapped", change_mode)
        self.assertNotIn("| Change mode | GitOps ArgoCD ApplicationSets with automated sync", text)

        rules = text[text.index("## Execution Rules"):text.index("## Promotion Pipeline")]
        rule7 = next(l for l in rules.splitlines() if l.startswith("7. "))
        self.assertIn("target", rule7)
        self.assertIn("no Application/ApplicationSet objects", rule7)
        self.assertIn("live sandbox2214 (2026-12-26) non-prod is bootstrapped via direct overlay apply", rule7)
        self.assertNotIn("live sandbox2214 is unbootstrapped", rule7)
        self.assertIn("Production still requires its Argo sync window", rule7)
        self.assertNotIn("is enabled on the environment/platform/identity ApplicationSets", text)

        preprod_k = (REPO_ROOT / "infrastructure" / "workloads" / "overlays"
                     / "payu-preprod" / "kustomization.yaml").read_text(encoding="utf-8")
        self.assertIn("name: partner-service-hpa", preprod_k)
        self.assertIn("name: partner-service-pdb", preprod_k)
        self.assertIn("PARTNER-PROD-007", preprod_k)
        for rel in ("infrastructure/platform/chaos/overlays/payu-sit/kustomization.yaml",
                    "infrastructure/platform/chaos/overlays/payu-preprod/kustomization.yaml"):
            self.assertTrue((REPO_ROOT / rel).is_file(), rel)

        rule9 = next(l for l in rules.splitlines() if l.startswith("9. "))
        self.assertIn("infrastructure/platform/chaos/overlays/payu-sit", rule9)
        self.assertIn("payu-sit-chaos", rule9)
        self.assertIn("infrastructure/platform/chaos/overlays/payu-preprod", rule9)
        self.assertIn("kraken-run", rule9)
        self.assertIn("legacy/template", rule9)
        self.assertIn("Zero chaos in production", rule9)

        rule10 = next(l for l in rules.splitlines() if l.startswith("10. "))
        self.assertIn("gateway-sit.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com", rule10)
        self.assertIn("spec.port.targetPort", rule10)
        self.assertIn("Live sandbox2214 has SIT/UAT/preprod Routes", rule10)
        self.assertIn("gateway-sit.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com", rule10)
        self.assertNotIn("gateway-sit.apps.fajjjar.my.id", rule10)
        self.assertNotIn("gateway-sit.apps.fajjjar.my.id", rules)

        rule11 = next(l for l in rules.splitlines() if l.startswith("11. "))
        for env in ("payu-dev", "payu-sit", "payu-uat", "payu-preprod"):
            self.assertIn(env, rule11)
        self.assertIn("partner-service-hpa", rule11)
        self.assertIn("min 3 / max 10", rule11)
        self.assertIn("minAvailable: 2", rule11)
        self.assertIn("PARTNER-PROD-007", rule11)
        self.assertIn("oc get hpa,pdb", rule11)
        self.assertNotIn("11. HPA is production-only. The `payu-dev` overlay removes", text)


    def test_architecture_docs_scope_historical_mesh_claims(self):
        mesh = (REPO_ROOT / "infrastructure" / "platform" / "mesh" / "base" / "service-mesh.yaml").read_text(encoding="utf-8")
        self.assertIn("sailoperator.io", mesh)
        self.assertTrue((REPO_ROOT / "infrastructure" / "platform" / "mesh" / "overlays" / "payu-dev").is_dir())
        arch = (REPO_ROOT / "docs" / "architecture" / "ARCHITECTURE.md").read_text(encoding="utf-8")
        section = arch[arch.index("### 7.2 Istio Service Mesh"):arch.index("### 7.3", arch.index("### 7.2 Istio Service Mesh"))]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", section)
        self.assertIn("BUKAN status live sandbox147", section)
        self.assertIn("data-science-smcp", section)
        self.assertIn("0 pod `payu-*` memakai sidecar `istio-proxy`", section)
        self.assertNotIn("Service Mesh mTLS\", \"Istio (live payu-dev", arch)
        devsecops = (REPO_ROOT / "docs" / "architecture" / "DEVSECOPS_ARCHITECTURE.md").read_text(encoding="utf-8")
        mesh_sec = devsecops[
            devsecops.index("#### 4.5.2 Service Mesh & mTLS"):devsecops.index("#### 4.5.3 Secrets Management")
        ]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", mesh_sec)
        self.assertIn("BUKAN status live sandbox147", mesh_sec)
        self.assertIn("0", mesh_sec)
        self.assertIn("sidecar `istio-proxy`", mesh_sec)

    def test_architecture_docs_scope_historical_3scale_claims(self):
        arch = (REPO_ROOT / "docs" / "architecture" / "ARCHITECTURE.md").read_text(encoding="utf-8")
        start = arch.index("### 7.3 Red Hat 3scale API Management")
        end = arch.index("## 8. Infrastructure & DevOps", start)
        section = arch[start:end]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", section)
        self.assertIn("BUKAN status live sandbox147", section)
        self.assertIn("payu-api-management", section)
        self.assertIn("namespace `3scale` tidak ada", section)
        self.assertIn("DEPLOY-010", section)
        self.assertIn("Status historis/target", section)
        todos = (REPO_ROOT / "docs" / "roadmap" / "TODOS.md").read_text(encoding="utf-8")
        self.assertIn("DEPLOY-010", todos)
        manifest = REPO_ROOT / "infrastructure" / "platform" / "api-management" / "3scale" / "apimanager.yaml"
        self.assertTrue(manifest.is_file())
        self.assertIn("kind: APIManager", manifest.read_text(encoding="utf-8"))

    def test_infrastructure_runbook_kafka_source_matches_tree(self):
        path = REPO_ROOT / "docs" / "operations" / "INFRASTRUCTURE_DEPLOYMENT.md"
        text = path.read_text(encoding="utf-8")
        row = next(l for l in text.splitlines() if l.startswith("| Kafka |"))
        self.assertIn("`infrastructure/platform/messaging/base/kafka-amqstreams.yaml`", row)
        self.assertIn("`messaging/overlays/<env>`", row)
        self.assertNotIn("infrastructure/platform/data/base/kafka-amqstreams.yaml", text)
        self.assertTrue(
            (REPO_ROOT / "infrastructure" / "platform" / "messaging" / "base" / "kafka-amqstreams.yaml").is_file()
        )
        self.assertFalse(
            (REPO_ROOT / "infrastructure" / "platform" / "data" / "base" / "kafka-amqstreams.yaml").exists()
        )

    def test_service_mesh_runbook_live_status_matches_sandbox147(self):
        # Live sandbox147 runs SM2 CSV servicemeshoperator.v2.6.7 +
        # kiali-operator.v2.33.3 and has no PayU mesh applied; the
        # 2026-12-09 SM3/Sail live claims are historical snapshots.
        path = REPO_ROOT / "docs" / "operations" / "SERVICE_MESH_MTLS_RUNBOOK.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# Runbook"))
        top = text[:text.index("## 1.")]
        self.assertIn("Status live sandbox147 (2026-12-18)", top)
        self.assertIn("servicemeshoperator.v2.6.7", top)
        self.assertIn("kiali-operator.v2.33.3", top)
        self.assertIn("`istios.sailoperator.io`/`istiocnis.sailoperator.io` tidak ada", top)
        self.assertIn("`oc get peerauthentication,authorizationpolicy -n payu-dev` kosong", top)
        self.assertIn("0 pod `payu-dev` memakai sidecar `istio-proxy`", top)
        self.assertIn("data-science-smcp", top)
        self.assertIn("redhat-ods-applications-auth-provider", top)
        self.assertIn("PeerAuthentication/default", top)
        self.assertIn("snapshot historis", top)
        self.assertIn("BUKAN status live", top)
        self.assertIn("payu-dev.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com", top)
        self.assertIn("api-dev.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com", top)
        self.assertIn("Jangan deploy/restart mesh PayU sampai keputusan versi SM", top)
        self.assertNotIn("terverifikasi live 2026-12-09", text)
        for line in text.splitlines():
            if "TERAPPLIED" in line:
                self.assertTrue("historis" in line.lower(), line)
            if "OCP 5.0.4" in line:
                self.assertTrue("historis" in line.lower(), line)
        # Premise guard: repo manifests still target SM3/Sail, so the live
        # SM2 mismatch noted by the errata is real; 25 is the base overlay
        # annotation contract, not live sidecar count.
        subs = (REPO_ROOT / "infrastructure" / "foundation" / "cluster-operators"
                / "subscriptions.yaml").read_text(encoding="utf-8")
        self.assertIn("servicemeshoperator3", subs)
        mesh = (REPO_ROOT / "infrastructure" / "platform" / "mesh" / "base"
                / "service-mesh.yaml").read_text(encoding="utf-8")
        self.assertIn("sailoperator.io", mesh)
        injected = sum(
            1 for k in (REPO_ROOT / "infrastructure" / "workloads" / "base").rglob("kustomization.yaml")
            if 'sidecar.istio.io/inject: "true"' in k.read_text(encoding="utf-8", errors="ignore")
        )
        self.assertEqual(25, injected)


    def test_lokistack_doc_live_status_and_commands_match_repo(self):
        # Live sandbox2214 runs Logging 6.6.4 + Loki Operator 6.6.4 with
        # LokiStack Ready and audit logs forwarding; the doc must carry the
        # current dated live status block and accurate commands.
        path = REPO_ROOT / "docs" / "operations" / "LOKISTACK.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# LokiStack for Centralized Log Management"))
        top = text[:text.index("## Overview")]
        self.assertIn("Status live sandbox2214 (2026-12-26)", top)
        self.assertIn("LokiStack `loki`", top)
        self.assertIn("Ready", top)
        self.assertIn("payu-log-forwarder", top)
        self.assertIn("observability.openshift.io/v1", top)
        self.assertIn("infrastructure/platform/observability/logging/", top)
        self.assertIn("oc kustomize", top)
        self.assertNotIn("deploy_lokistack.sh", text)
        self.assertIn("oc apply -k infrastructure/platform/observability/logging", text)
        self.assertIn("oc delete -k infrastructure/platform/observability/logging", text)
        self.assertIn("oc get subscription,operatorgroup -n openshift-logging", text)
        # Premise guard: the 6.6 bundle exists and obsolete placeholders are gone.
        logging_dir = REPO_ROOT / "infrastructure" / "platform" / "observability" / "logging"
        kustomization = (logging_dir / "kustomization.yaml").read_text(encoding="utf-8")
        for name in ("logging-namespace.yaml", "logging-operator.yaml", "lokistack-obc.yaml",
                     "lokistack.yaml", "cluster-logging-rbac.yaml", "clusterlogforwarder.yaml"):
            self.assertIn(name, kustomization)
            self.assertTrue((logging_dir / name).is_file(), name)
        self.assertIn("name: openshift-logging", (logging_dir / "logging-namespace.yaml").read_text(encoding="utf-8"))
        op = (logging_dir / "logging-operator.yaml").read_text(encoding="utf-8")
        self.assertIn("kind: OperatorGroup", op)
        self.assertIn("kind: Subscription", op)
        self.assertIn("loki-operator", op)
        for obsolete in ("clusterlogging.yaml", "lokistack-storage-secret.yaml",
                         "lokistack-token-secret.yaml", "loki-rbac.yaml",
                         "loki-alert-rules.yaml", "loki-route.yaml"):
            self.assertFalse((logging_dir / obsolete).exists(), obsolete)
        self.assertFalse((REPO_ROOT / "scripts" / "deploy_lokistack.sh").exists())


    def test_disaster_recovery_doc_live_errata_matches_repo(self):
        # Historical sandbox147 ran CloudNativePG payu-database with barman
        # disabled; sandbox2214 now enables barman-cloud WAL archiving/PITR
        # with CCO credentials and per-env S3 prefixes. The legacy
        # scripts/dr-*.sh paths embedded in the historical v2.0 runbook do not
        # exist; the doc must scope those snippets and keep the dated update.
        path = REPO_ROOT / "docs" / "operations" / "DISASTER_RECOVERY.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# PayU Digital Banking Platform - Disaster Recovery Runbook"))
        top = text[:text.index("## Table of Contents")]
        self.assertIn("Status live sandbox147 (2026-12-18)", top)
        self.assertIn("historis", top)
        self.assertIn("CloudNativePG (CNPG)", top)
        self.assertIn("`cluster.postgresql.cnpg.io/payu-database`", top)
        self.assertIn("`barman-cloud.cloudnative-pg.io`", top)
        self.assertIn("`enabled: false`", top)
        self.assertIn("`payu-backup-s3`", top)
        self.assertIn("Status live sandbox2214 (2026-12-27)", top)
        self.assertIn("`enabled: true`", top)
        self.assertIn("payu-database-backups-869675794759-9l5kc", top)
        self.assertIn("payu-database-barman-daily", top)
        self.assertIn("payu-database-daily", top)
        self.assertIn("Namespace `payu-drill` tidak ada", top)
        self.assertIn("`scripts/dr-*.sh`", top)
        self.assertIn("tidak ada di repo", top)
        self.assertIn("historis/ilustratif", top)
        self.assertIn("`scripts/backup-dr/`", top)
        self.assertIn("Jangan jalankan restore destruktif pada cluster shared live", top)

        legacy_scripts = [
            "dr-postgres-primary-failure.sh",
            "dr-postgres-full-restore.sh",
            "dr-kafka-broker-failure.sh",
            "dr-kafka-topic-recovery.sh",
            "dr-vault-recovery.sh",
            "dr-vso-sync-recovery.sh",
            "dr-datagrid-recovery.sh",
            "dr-keycloak-recovery.sh",
            "dr-complete-platform-restore.sh",
            "dr-test-postgres-failover.sh",
            "dr-test-kafka-failover.sh",
            "dr-test-complete-restore.sh",
        ]
        for name in legacy_scripts:
            self.assertIn(name, top)
            self.assertFalse((REPO_ROOT / "scripts" / name).exists(), name)

        actual_scripts = [
            "backup_postgres.sh",
            "backup_restore_kafka.sh",
            "backup_restore_redis.sh",
            "dr-cnpg-failover-drill.sh",
            "dr-cnpg-pitr-restore.sh",
            "dr-test-kafka-failover.sh",
            "dr-test-postgres-failover.sh",
            "dr-verify-ledger-integrity.sh",
            "restore_postgres.sh",
            "run_backup.sh",
            "verify_backup_restore.sh",
        ]
        backup_dir = REPO_ROOT / "scripts" / "backup-dr"
        for name in actual_scripts:
            self.assertTrue((backup_dir / name).is_file(), name)
            self.assertIn(name, top)

        # Premise guard: base CNPG manifests carry payu-database with
        # barman-cloud enabled, per-env ObjectStore, scheduled backups and CCO
        # credentials, and the drill namespace manifest remains an unapplied
        # promotion artifact rather than a live namespace doc.
        cnpg = (REPO_ROOT / "infrastructure" / "platform" / "data" / "cnpg"
                / "cnpg-cluster.yaml").read_text(encoding="utf-8")
        self.assertIn("name: payu-database", cnpg)
        self.assertIn("name: barman-cloud.cloudnative-pg.io", cnpg)
        self.assertIn("enabled: true", cnpg)
        self.assertIn("barmanObjectName: payu-database-backup", cnpg)
        self.assertIn("payu-backup-s3", cnpg)
        for env in ("dev", "sit", "uat", "preprod", "prod"):
            self.assertTrue((REPO_ROOT / f"infrastructure/platform/data/overlays/{env}/objectstore.yaml").is_file(), env)
            self.assertTrue((REPO_ROOT / f"infrastructure/platform/data/overlays/{env}/scheduled-backup.yaml").is_file(), env)
        self.assertTrue((REPO_ROOT / "infrastructure/foundation/cluster-config/db-backup-credentials.yaml").is_file())
        drill = (REPO_ROOT / "infrastructure" / "platform" / "security" / "vault"
                 / "promotion" / "dr-drill.yaml").read_text(encoding="utf-8")
        self.assertIn("name: payu-drill", drill)


    def test_zero_downtime_doc_live_errata_matches_repo(self):
        # Live sandbox147 has rollouts.argoproj.io CRD but no Argo Rollouts
        # controller pods, and the historical v1.0 guide references 11
        # deployment scripts that do not exist in the repo. The doc must carry
        # a dated errata block scoping those commands as target-only.
        path = REPO_ROOT / "docs" / "operations" / "ZERO-DOWNTIME-DEPLOYMENT.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# PayU Digital Banking Platform - Zero-Downtime Deployment Guide"))
        top = text[:text.index("## Table of Contents")]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", top)
        self.assertIn("historis/target", top)
        self.assertIn("rollouts.argoproj.io", top)
        self.assertIn("controller Argo Rollouts tidak terpasang/berjalan", top)
        self.assertIn("target-only", top)
        self.assertIn("oc apply -k", top)
        self.assertIn("DEPLOY-ENV-001", top)
        self.assertIn("tidak ada di repo", top)
        self.assertIn("Jangan jalankan perintah script yang hilang", top)
        self.assertIn("Update live sandbox2214 (2026-12-27)", top)
        self.assertIn("RolloutManager", top)
        self.assertIn("payu-rollout-health", top)

        missing_scripts = [
            "scripts/deployment/canary-auto-rollback.sh",
            "scripts/deployment/emergency-rollback.sh",
            "scripts/deployment/monitor-canary.sh",
            "scripts/deployment/monitor-deployment.sh",
            "scripts/deployment/smoke-test.sh",
            "scripts/deployment/verify-db-compatibility.sh",
            "scripts/deployment/verify-db-migrations.sh",
            "scripts/migration-rollback.sh",
            "scripts/notify-deployment-status.sh",
            "scripts/run-contract-tests.sh",
            "scripts/verify-db-migrations.sh",
        ]
        for rel in missing_scripts:
            self.assertIn(rel, top)
            self.assertFalse((REPO_ROOT / rel).exists(), rel)

        actual_scripts = [
            "blue-green-deploy.sh",
            "canary-deploy.sh",
            "canary-promote.sh",
            "canary-rollback.sh",
            "test-zero-downtime.sh",
            "verify-deployment.sh",
        ]
        deployment_dir = REPO_ROOT / "scripts" / "deployment"
        for name in actual_scripts:
            self.assertTrue((deployment_dir / name).is_file(), name)
            self.assertIn(name, top)

        # Premise guard: the referenced blue-green overlay path is absent and
        # no kind: Rollout manifest is committed under infrastructure/.
        self.assertFalse((REPO_ROOT / "infrastructure" / "openshift" / "overlays"
                          / "blue-green" / "green").exists())
        manager = REPO_ROOT / "infrastructure/platform/cicd/argocd/bootstrap/rollout-manager.yaml"
        self.assertTrue(manager.is_file())
        self.assertIn("kind: RolloutManager", manager.read_text(encoding="utf-8"))
        patches = REPO_ROOT / "infrastructure/workloads/overlays/payu-prod/rollout-patches"
        self.assertEqual(31, len(list(patches.glob("*.yaml"))))


    def test_mop_3scale_doc_live_errata_matches_repo(self):
        # Live sandbox147 has no 3scale APIManager (only the operator
        # controller pod) and no 3scale namespace; APIManager stays gated
        # DEPLOY-010. The historical migration MOP must carry a dated errata
        # scoping its old 3scale namespace/domain commands and not masquerade
        # as live state.
        path = REPO_ROOT / "docs" / "operations" / "MOP_3SCALE.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# Method of Procedure (MOP) — Red Hat 3scale v2.15 Migration"))
        top = text[:text.index("## 🎯 Migration Strategy")]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", top)
        self.assertIn("historis/target", top)
        self.assertIn("bukan status live", top)
        self.assertIn("belum memiliki `APIManager`", top)
        self.assertIn("`oc get apimanager -n payu-api-management` → `No resources found`", top)
        self.assertIn("threescale-operator-controller-manager", top)
        self.assertIn("namespace `3scale` tidak ada", top)
        self.assertIn("`DEPLOY-010`", top)
        self.assertIn("domain historis/target", top)
        self.assertIn("`*.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com`", top)
        self.assertIn("Jangan jalankan", top)
        self.assertIn("infrastructure/platform/api-management/3scale/", top)
        self.assertIn("payu-api-management", top)
        # Body is preserved: old commands/hosts remain and are scoped by top.
        self.assertIn("-n 3scale", text)
        self.assertIn("apps.payu.ocp.fajjjar.my.id", text)
        # Premise guard: repo manifests target payu-api-management, while
        # no committed overlay targets the legacy 3scale namespace.
        three_scale = (REPO_ROOT / "infrastructure" / "platform" / "api-management" / "3scale")
        kustomization = (three_scale / "kustomization.yaml").read_text(encoding="utf-8")
        self.assertIn("apimanager.yaml", kustomization)
        apimanager = (three_scale / "apimanager.yaml").read_text(encoding="utf-8")
        self.assertIn("kind: APIManager", apimanager)
        self.assertIn("namespace: payu-api-management", apimanager)
        operator = (three_scale / "operator-install.yaml").read_text(encoding="utf-8")
        self.assertIn("name: payu-api-management", operator)
        for manifest in (REPO_ROOT / "infrastructure").rglob("*.yaml"):
            body = manifest.read_text(encoding="utf-8", errors="ignore")
            if "kind: APIManager" in body:
                self.assertNotIn("namespace: 3scale", body, str(manifest))


    def test_dev_seed_runbook_live_status_and_no_secret_literals(self):
        # Live sandbox147 serves Keycloak at sso-dev.apps.cluster-ztkm9... and
        # web-app at payu-dev.apps.cluster-ztkm9... with CNPG payu-database
        # pods Running; payu-drrpz/fajjjar/2026-10-20 claims are historical.
        path = REPO_ROOT / "docs" / "operations" / "runbooks" / "dev-seed.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# Dev Seed Runbook"))
        top = text[:text.index("---")]
        self.assertIn("Status live sandbox147 (2026-12-18)", top)
        self.assertIn("sso-dev.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com", top)
        self.assertIn("payu-dev.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com", top)
        self.assertIn("payu-database-1/2/3", top)
        self.assertIn("snapshot historis", top)
        self.assertIn("BUKAN status live sandbox147", top)
        self.assertNotIn("admin-password-2026!", text)
        self.assertNotIn("payu-backend-secret-dev-2026", text)
        self.assertNotIn("P@ssw0rd123", text)
        self.assertIn("<DEV_SEED_PASSWORD>", text)
        self.assertIn('password=${DEV_SEED_PASSWORD}', text)
        self.assertIn('export DEV_SEED_PASSWORD="${DEV_SEED_PASSWORD:?set dari env/secret dev}"', text)
        self.assertIn("<static-dev-secret-ditolak>", text)
        self.assertIn("payu-keycloak-admin", text)
        self.assertIn('export EXT_HOST="sso-dev.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com"', text)
        self.assertNotIn('export EXT_HOST="sso-dev.apps.payu.ocp.fajjjar.my.id"', text)
        self.assertNotIn("sso-dev.apps.payu.ocp.fajjjar.my.id/realms/payu", text)
        for token in ("V124__seed_dev_journey_wallets.sql",
                      "V113__seed_dev_journey_users.sql",
                      "backend/wallet-service/src/main/resources/db/migration/V124__seed_dev_journey_wallets.sql",
                      "backend/account-service/src/main/resources/db/migration/V113__seed_dev_journey_users.sql",
                      "keycloak-realm-import.yaml",
                      "keycloak-client-secret-sync",
                      "payu-database-1"):
            self.assertIn(token, text)
        # Premise guard: the admin secret source and seed migrations exist in
        # repo infra/source, so the runbook references remain actionable.
        admin_secrets = (
            REPO_ROOT / "infrastructure" / "platform" / "identity" / "keycloak"
            / "rhbk-secrets.yaml"
        ).read_text(encoding="utf-8")
        self.assertIn("name: payu-keycloak-admin", admin_secrets)
        self.assertNotIn(".../db/migration/V124", text)
        self.assertNotIn(".../db/migration/V113", text)
        self.assertTrue(
            (REPO_ROOT / "backend" / "wallet-service" / "src" / "main" / "resources"
             / "db" / "migration" / "V124__seed_dev_journey_wallets.sql").is_file()
        )
        self.assertTrue(
            (REPO_ROOT / "backend" / "account-service" / "src" / "main" / "resources"
             / "db" / "migration" / "V113__seed_dev_journey_users.sql").is_file()
        )


    def test_podman_migration_guide_paths_match_repo_and_live_scope(self):
        path = REPO_ROOT / "docs" / "operations" / "PODMAN_MIGRATION_GUIDE.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# PayU Docker to Podman Migration Guide"))
        top = text[:text.index("## Overview")]
        self.assertIn("Status live sandbox147 (2026-12-18)", top)
        self.assertIn("OpenShift sandbox147", top)
        self.assertIn("local development", top)
        self.assertIn("BUKAN target validasi deployment", top)
        self.assertIn("infrastructure/local/podman/podman-compose.yml", top)
        self.assertIn("scripts/podman/", top)
        self.assertIn("infrastructure/local/quadlet/", top)
        # Commands point at paths that exist in the repo.
        for rel in (
            "scripts/podman/podman-aliases.sh",
            "scripts/podman/build-service-podman.sh",
            "scripts/podman/build-all-podman.sh",
            "infrastructure/local/podman/podman-compose.yml",
        ):
            self.assertIn(rel, text)
            self.assertTrue((REPO_ROOT / rel).is_file(), rel)
        quadlets = list((REPO_ROOT / "infrastructure" / "local" / "quadlet").glob("*.container"))
        self.assertTrue(quadlets)
        self.assertIn("infrastructure/local/quadlet/*.container", text)
        # Old missing top-level paths must not appear as active commands.
        for stale in (
            "scripts/podman-aliases.sh",
            "scripts/build-service-podman.sh",
            "scripts/build-all-podman.sh",
            "infrastructure/quadlet/",
        ):
            self.assertNotIn(stale, text)


    def test_migration_design_doc_live_errata_matches_repo(self):
        # MIGRATION_DESIGN.md is a historical/target MOP for payu-onprem
        # (OCP 4.18.43) -> payu-prod (OCP 4.20.24, AWS EC2/KubeVirt/AWS MGN),
        # not live sandbox147 state. The doc must carry a dated errata
        # scoping it and forbidding destructive steps on the shared cluster.
        path = REPO_ROOT / "docs" / "operations" / "MIGRATION_DESIGN.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith(
            "# Method of Procedure (MOP) — PayU On-Premise to AWS Cloud Migration"))
        top = text[:text.index("---")]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", top)
        self.assertIn("historis/target", top)
        self.assertIn("bukan status live sandbox147", top)
        self.assertIn("OCP 4.22.25", top)
        self.assertIn("`payu-dev` 32/32", top)
        self.assertIn("`payu-sit`/`payu-uat`/`payu-preprod`", top)
        self.assertIn("33/33", top)
        self.assertIn("`DEPLOY-ENV-001`", top)
        self.assertIn("Target `payu-prod` cluster/AWS EC2/MGN belum terverifikasi", top)
        self.assertIn("tidak ada VM KubeVirt live di bootstrap sandbox147", top)
        self.assertIn("oc apply -k", top)
        self.assertIn("Jangan jalankan", top)
        self.assertIn("infrastructure/platform/migration/", top)
        self.assertIn("infrastructure/platform/vms/payu-onprem-sso-vm.yaml", top)
        # Body preserved: original on-prem -> AWS migration steps remain.
        self.assertIn("payu-onprem", text)
        self.assertIn("AWS MGN", text)
        self.assertIn("KubeVirt VM", text)
        # Premise guard: migration manifests are Velero backup/restore for
        # payu-onprem -> payu-prod and the KubeVirt VM manifest targets onprem;
        # no payu-prod environment overlay exists in the namespace overlays.
        backup = (REPO_ROOT / "infrastructure" / "platform" / "migration"
                  / "backup-onprem.yaml").read_text(encoding="utf-8")
        self.assertIn("kind: Backup", backup)
        self.assertIn("- payu-onprem", backup)
        restore = (REPO_ROOT / "infrastructure" / "platform" / "migration"
                   / "restore-prod.yaml").read_text(encoding="utf-8")
        self.assertIn("kind: Restore", restore)
        self.assertIn("payu-onprem: payu-prod", restore)
        vm = (REPO_ROOT / "infrastructure" / "platform" / "vms"
              / "payu-onprem-sso-vm.yaml").read_text(encoding="utf-8")
        self.assertIn("kind: VirtualMachine", vm)
        overlays = sorted(p.name for p in (
            REPO_ROOT / "infrastructure" / "foundation" / "namespaces"
            / "overlays").iterdir() if p.is_dir())
        self.assertEqual(overlays, ["shared"])


    def test_alert_runbooks_live_errata_matches_repo(self):
        # Four alert runbooks target payu prod (0 workloads live,
        # DEPLOY-ENV-001) with DeploymentConfig/dc/ and a Prometheus URL
        # absent live and in repo manifests. Dated errata scopes them and
        # the target body stays intact.
        bodies = {
            "error-budget.md": "## Immediate Actions",
            "high-error-rate.md": "### Step 1: Check Application Logs",
            "service-degradation.md": "### Step 1: Identify Bottlenecks",
            "slo-availability.md": "### Strategy 1: Scale Up Resources",
        }
        for name, body_marker in bodies.items():
            path = REPO_ROOT / "docs" / "operations" / "runbooks" / name
            text = path.read_text(encoding="utf-8")
            self.assertTrue(text.startswith("# Runbook:"), name)
            top = text[:text.index("## Alert Information")]
            self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", top, name)
            self.assertIn("payu-dev", top, name)
            self.assertIn("32/32", top, name)
            self.assertIn("payu-sit", top, name)
            self.assertIn("33/33", top, name)
            self.assertIn("DEPLOY-ENV-001", top, name)
            self.assertIn("prometheus-k8s", top, name)
            self.assertIn("openshift-monitoring", top, name)
            self.assertIn("DeploymentConfig", top, name)
            self.assertIn("apps/v1", top, name)
            self.assertIn("Jangan patch/scale", top, name)
            self.assertIn(body_marker, text, name)
        # Premise guard: repo manifests use apps/v1 Deployment, never
        # DeploymentConfig.
        infra = REPO_ROOT / "infrastructure"
        dc_manifest = [
            str(p.relative_to(REPO_ROOT)) for p in infra.rglob("*.yaml")
            if "kind: DeploymentConfig" in p.read_text(encoding="utf-8", errors="ignore")
        ]
        self.assertEqual([], dc_manifest)
        deployment = (infra / "workloads" / "base" / "account-service"
                      / "deployment.yaml").read_text(encoding="utf-8")
        self.assertIn("apiVersion: apps/v1", deployment)
        self.assertIn("kind: Deployment", deployment)


    def test_onboarding_guide_live_scope_paths_and_no_credential_literals(self):
        # ONBOARDING.md is local-development onboarding; live deployment is
        # OpenShift sandbox147. Script paths must exist and local default
        # credentials must not be hardcoded in docs.
        path = REPO_ROOT / "docs" / "guides" / "ONBOARDING.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# PayU Developer Onboarding Guide"))
        top = text[:text.index("---")]
        self.assertIn("Status live sandbox147 (2026-12-18)", top)
        self.assertIn("OpenShift sandbox147", top)
        self.assertIn("`payu-dev` 32/32", top)
        self.assertIn("`payu-sit`/`payu-uat`/`payu-preprod`", top)
        self.assertIn("33/33", top)
        self.assertIn("DEPLOY-ENV-001", top)
        self.assertIn(
            "payu-dev.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com", top)
        self.assertIn("local development", top)
        self.assertIn("BUKAN target validasi deployment", top)
        self.assertIn("scripts/setup/", top)
        for rel in (
            "scripts/setup/verify-env.sh",
            "scripts/setup/setup.sh",
            "scripts/setup/setup-dev.sh",
            "infrastructure/local/podman/podman-compose.yml",
        ):
            self.assertIn(rel, text)
            self.assertTrue((REPO_ROOT / rel).is_file(), rel)
        # Old missing top-level paths must not appear.
        for stale in (
            "./scripts/verify-env.sh",
            "./scripts/setup.sh",
            "./scripts/setup-dev.sh",
        ):
            self.assertNotIn(stale, text)
        # Literal local credential must not be documented.
        self.assertNotIn("P@ssw0rd123", text)
        self.assertIn("Kredensial lokal default ditampilkan oleh output script setup", text)
        self.assertIn("payu-keycloak-admin", text)
        # Body preserved: local onboarding still present.
        self.assertIn("http://localhost:3001", text)
        self.assertIn("frontend/web-app", text)


    def test_kubernetes_mcp_guide_live_errata_and_scripts_match_repo(self):
        # KUBERNETES_MCP_GUIDE.md is an optional operator setup procedure.
        # Live sandbox147 has no namespace mcp / mcp-viewer SA / CRB and no
        # mcp-viewer kubeconfig; the setup and cleanup scripts exist.
        path = REPO_ROOT / "docs" / "operations" / "KUBERNETES_MCP_GUIDE.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith(
            "# Kubernetes & OpenShift MCP Server Integration Guide"))
        top = text[:text.index("## Architecture Overview")]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", top)
        self.assertIn("opsional", top)
        self.assertIn("belum diterapkan", top)
        self.assertIn("oc get ns mcp", top)
        self.assertIn("NotFound", top)
        self.assertIn("~/.kube/mcp-viewer.kubeconfig", top)
        self.assertIn("jangan asumsikan MCP server sudah terkonfigurasi", top)
        for rel in (
            "scripts/setup-kubernetes-mcp.sh",
            "scripts/cleanup-kubernetes-mcp.sh",
        ):
            self.assertIn(rel, top)
            self.assertTrue((REPO_ROOT / rel).is_file(), rel)
        # Premise guard: scripts still manage the mcp namespace and
        # cluster-reader ClusterRole, matching the documented procedure.
        setup = (REPO_ROOT / "scripts" / "setup-kubernetes-mcp.sh").read_text(
            encoding="utf-8")
        self.assertIn('NAMESPACE="${1:-mcp}"', setup)
        self.assertIn("cluster-reader", setup)
        self.assertIn("mcp-viewer.kubeconfig", setup)
        cleanup = (REPO_ROOT / "scripts" / "cleanup-kubernetes-mcp.sh").read_text(
            encoding="utf-8")
        self.assertIn('NAMESPACE="${1:-mcp}"', cleanup)
        self.assertIn("cluster-reader", cleanup)
        self.assertIn("mcp-viewer.kubeconfig", cleanup)
        # Body preserved: setup and tooling configuration remain.
        self.assertIn("## 1. Quick Setup Script", text)
        self.assertIn("## 2. Configuration Across AI Assistive Tooling", text)
        self.assertIn("kubernetes-mcp-server@latest", text)
        self.assertIn("cluster-reader", text)


    def test_kafka_topic_standards_live_errata_and_rules_match_source(self):
        # KAFKA_TOPIC_STANDARDS.md described dot-separated event-type
        # segments but live sandbox147 has 118 KafkaTopic resources with
        # hyphenated names, and outbox-starter publishes CloudEvents JSON
        # via Jackson (no Avro/Schema Registry deployed). Dated errata
        # scopes the dotted examples and Section 3 as target guidance.
        path = REPO_ROOT / "docs" / "operations" / "KAFKA_TOPIC_STANDARDS.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith(
            "# Kafka Topic Naming Convention & Schema Registry Standards"))
        top = text[:text.index("## Table of Contents")]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", top)
        self.assertIn("118", top)
        self.assertIn("KafkaTopic", top)
        self.assertIn("hyphenated", top)
        self.assertIn("payu.wallet.balance-changed.v1", top)
        self.assertIn("payu.account.user-created.v1", top)
        self.assertIn("payu.wallet.balance-changed.v1.dlq", top)
        self.assertIn("historical/illustrative and not live topics", top)
        self.assertIn("CloudEvents JSON", top)
        self.assertIn("ObjectMapper", top)
        self.assertIn("no Confluent Schema Registry/Avro pods", top)
        self.assertIn("target guidance, not deployed live", top)
        # Section 1.1 rule now matches live hyphenated names.
        self.assertIn("lowercase, hyphen-separated action", text)
        self.assertNotIn("lowercase, dot-separated action", text)
        # Section 1.3 carries the illustrative/historical note.
        start13 = text.index("### 1.3 Topic Examples by Service")
        section13 = text[start13:text.index("#### ", start13)]
        self.assertIn("illustrative/historical examples, not live inventory", section13)
        self.assertIn("hyphenated event-type segments", section13)
        # No-phantom topic guard from loop 198 stays absent.
        self.assertNotIn("portfolio.rebalanced", text)
        # Source premise: adapters emit hyphenated topics, not dotted ones.
        wallet = (REPO_ROOT / "backend" / "wallet-service" / "src" / "main"
                  / "java" / "id" / "payu" / "wallet" / "adapter" / "messaging"
                  / "WalletEventPublisherAdapter.java").read_text(
                      encoding="utf-8", errors="ignore")
        self.assertIn('"payu.wallet.balance-changed.v1"', wallet)
        self.assertNotIn("payu.wallet.balance.changed.v1", wallet)
        account = (REPO_ROOT / "backend" / "account-service" / "src" / "main"
                   / "java" / "id" / "payu" / "account" / "adapter" / "messaging"
                   / "KafkaUserEventPublisherAdapter.java").read_text(
                       encoding="utf-8", errors="ignore")
        self.assertIn('"payu.account.user-created.v1"', account)
        self.assertNotIn("payu.account.created.v1", account)
        outbox = (REPO_ROOT / "backend" / "shared" / "outbox-starter" / "src"
                  / "main" / "java" / "id" / "payu" / "outbox" / "publisher"
                  / "OutboxPublisher.java").read_text(
                      encoding="utf-8", errors="ignore")
        self.assertIn("CloudEventEnvelope", outbox)
        self.assertIn("OUTBOX_MAPPER.writeValueAsString(envelope)", outbox)
        self.assertIn("ObjectMapper", outbox)
        notif = (REPO_ROOT / "backend" / "notification-service" / "src" / "main"
                 / "resources" / "application.yml").read_text(
                     encoding="utf-8", errors="ignore")
        self.assertIn("dead-letter-queue.topic: payu.wallet.balance-changed.v1.dlq", notif)


    def test_vault_guide_live_errata_and_paths_match_repo(self):
        # VAULT.md describes local dev Vault/Podman plus live sandbox2214
        # Vault HA/DR/VSO state. Actual local init script and platform
        # Vault/ESO manifests must be referenced.
        path = REPO_ROOT / "docs" / "guides" / "VAULT.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# Vault Integration Guide"))
        top = text[:text.index("## Overview")]
        self.assertIn("Status live sandbox2214 (2026-12-26)", top)
        self.assertIn("local development only", top)
        self.assertIn("3-node Raft live", top)
        self.assertIn("awskms", top)
        self.assertIn("VaultConnection", top)
        self.assertIn("redhat-registry-pull", top)
        self.assertIn("DR restore drill PASS", top)
        self.assertIn("infrastructure/platform/security/vault/promotion/", top)
        for rel in (
            "infrastructure/local/podman/config/init-vault.sh",
            "infrastructure/platform/security/vault/",
            "infrastructure/local/podman/podman-compose.yml",
        ):
            self.assertIn(rel, text)
        self.assertTrue((REPO_ROOT / "infrastructure" / "local" / "podman"
                         / "config" / "init-vault.sh").is_file())
        vault_dir = REPO_ROOT / "infrastructure" / "platform" / "security" / "vault"
        self.assertTrue(vault_dir.is_dir())
        for name in (
            "kustomization.yaml",
            "vault.yaml",
            "vault-externalsecrets.yaml",
            "external-secrets-subscription.yaml",
        ):
            self.assertTrue((vault_dir / name).is_file(), name)
        # Old missing paths must not appear or exist.
        for stale in (
            "infrastructure/containers/init-vault.sh",
            "infrastructure/openshift/",
        ):
            self.assertNotIn(stale, text)
        self.assertFalse(
            (REPO_ROOT / "infrastructure" / "containers" / "init-vault.sh").exists())
        self.assertFalse((REPO_ROOT / "infrastructure" / "openshift").exists())
        # Premise guard: ESO subscription and Vault manifests anchor the docs.
        sub = (vault_dir / "external-secrets-subscription.yaml").read_text(
            encoding="utf-8")
        self.assertIn("name: external-secrets-operator", sub)
        kust = (vault_dir / "kustomization.yaml").read_text(encoding="utf-8")
        self.assertIn("vault.yaml", kust)
        self.assertIn("vault-externalsecrets.yaml", kust)
        # Body preserved: local Podman Vault instructions remain.
        self.assertIn("podman compose -f infrastructure/local/podman/podman-compose.yml --profile secrets up -d vault", text)
        self.assertIn("http://localhost:8200/ui", text)
        self.assertIn("secret/account-service/db", text)
        self.assertIn("Spring Cloud Vault", text)


    def test_troubleshooting_guide_live_errata_and_setup_path_match_repo(self):
        # TROUBLESHOOTING.md mixes local Podman troubleshooting with
        # OpenShift; live sandbox147 is OpenShift OCP 4.22.25. The setup
        # script lives at scripts/setup/setup.sh, not ./setup.sh or
        # ./scripts/setup.sh.
        path = REPO_ROOT / "docs" / "TROUBLESHOOTING.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# PayU Troubleshooting Guide"))
        top = text[:text.index("---")]
        self.assertIn("Status live sandbox147 (2026-12-18)", top)
        self.assertIn("OpenShift sandbox147", top)
        self.assertIn("4.22.25", top)
        self.assertIn("`payu-dev` 32/32", top)
        self.assertIn("`payu-sit`/`payu-uat`/`payu-preprod`", top)
        self.assertIn("33/33", top)
        self.assertIn("DEPLOY-ENV-001", top)
        self.assertIn("local development", top)
        self.assertIn("scripts/setup/setup.sh", top)
        for rel in (
            "scripts/setup/setup.sh",
            "infrastructure/local/podman/podman-compose.yml",
        ):
            self.assertIn(rel, text)
            self.assertTrue((REPO_ROOT / rel).is_file(), rel)
        # Old missing setup paths must not appear or exist.
        for stale in ("./setup.sh", "./scripts/setup.sh"):
            self.assertNotIn(stale, text)
        self.assertFalse((REPO_ROOT / "setup.sh").exists())
        self.assertFalse((REPO_ROOT / "scripts" / "setup.sh").exists())
        # Premise guard: script is the setup entrypoint and compose exists.
        setup = (REPO_ROOT / "scripts" / "setup" / "setup.sh").read_text(
            encoding="utf-8")
        self.assertIn("PayU Development Environment Setup Script", setup)
        self.assertIn("set -e", setup)
        # Body preserved: local Podman and OpenShift sections remain.
        self.assertIn("## 9. Quick Reference Commands", text)
        self.assertIn(
            "podman compose -f infrastructure/local/podman/podman-compose.yml --profile apps up -d",
            text)
        self.assertIn("## 6. OpenShift-Specific Issues", text)
        self.assertIn("oc get pods -n payu-dev", text)


    def test_tokobapak_snapbi_guide_live_errata_and_no_secret_literals(self):
        # The SNAP-BI guide's 2026-08-30 verification, local podman setup,
        # and localhost:8080 examples are local/historical context; live
        # sandbox147 serves partner-service in payu-dev. The dev seed client
        # secret must not be a literal in the guide.
        path = REPO_ROOT / "docs" / "guides" / "TOKOBAPAK_SNAPBI.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# TokoBapak SNAP-BI Integration Guide"))
        top = text[:text.index("## 1.")]
        self.assertIn("Status live sandbox147 (2026-12-18)", top)
        self.assertIn("OpenShift sandbox147", top)
        self.assertIn("4.22.25", top)
        self.assertIn("`payu-dev` 32/32", top)
        self.assertIn("`payu-sit`/`payu-uat`/`payu-preprod`", top)
        self.assertIn("33/33", top)
        self.assertIn("DEPLOY-ENV-001", top)
        self.assertIn("local development", top)
        self.assertIn("2026-08-30", top)
        self.assertIn("localhost", top)
        self.assertIn("partner-service", top)
        self.assertIn("172.30.91.253", top)
        self.assertIn("Running (1/1)", top)
        # Literal dev seed secret removed; placeholder and env reference kept.
        self.assertNotIn("tokobapak-mvp-dev-secret-32chars-long!", text)
        self.assertIn("<tokobapak-dev-seed-secret>", text)
        self.assertIn("$CLIENT_SECRET", text)
        # Signature algorithm, migration refs, and body preserved.
        for token in ("HmacSHA512", "V23__seed_tokobapak_partner.sql",
                      "V122__seed_tokobapak_wallets.sql",
                      "ACC_TOKOBAPAK_ESCROW", "## 2. SNAP-BI Signature",
                      "## 8. Reconciliation",
                      "Tidak ada perubahan kode aplikasi"):
            self.assertIn(token, text)
        # Premise guard: seed migrations exist and still hold the fixtures
        # referenced by the guide.
        partner_mig = (
            REPO_ROOT / "backend" / "partner-service" / "src" / "main"
            / "resources" / "db" / "migration"
            / "V23__seed_tokobapak_partner.sql"
        )
        wallet_mig = (
            REPO_ROOT / "backend" / "wallet-service" / "src" / "main"
            / "resources" / "db" / "migration"
            / "V122__seed_tokobapak_wallets.sql"
        )
        self.assertTrue(partner_mig.is_file())
        self.assertTrue(wallet_mig.is_file())
        self.assertIn("tokobapak-mvp",
                      partner_mig.read_text(encoding="utf-8"))
        self.assertIn("ACC_TOKOBAPAK_ESCROW",
                      wallet_mig.read_text(encoding="utf-8"))
        # Premise guard: partner-service base manifests declare the live
        # Deployment and ClusterIP Service referenced by the errata.
        base = (REPO_ROOT / "infrastructure" / "workloads" / "base"
                / "partner-service")
        deployment = (base / "deployment.yaml").read_text(encoding="utf-8")
        service = (base / "service.yaml").read_text(encoding="utf-8")
        self.assertIn("kind: Deployment", deployment)
        self.assertIn("name: partner-service", deployment)
        self.assertIn("kind: Service", service)
        self.assertIn("name: partner-service", service)
        self.assertIn("ClusterIP", service)


    def test_security_runbook_live_errata_and_no_phantom_script(self):
        # SECURITY_RUNBOOK.md references scripts/auto-contain.sh (not in
        # repo) and old fajjjar.my.id contact placeholders. Add dated
        # sandbox147 scope, mark destructive/auto-containment snippets
        # illustrative, and use generic contact placeholders.
        path = REPO_ROOT / "docs" / "security" / "SECURITY_RUNBOOK.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith(
            "# Security Runbook - Incident Response for PayU Platform"))
        top = text[:text.index("---")]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", top)
        self.assertIn("OCP 4.22.25", top)
        self.assertIn("`payu-dev` 32/32", top)
        self.assertIn("`payu-sit`/`payu-uat`/`payu-preprod`", top)
        self.assertIn("33/33", top)
        self.assertIn("DEPLOY-ENV-001", top)
        self.assertIn("external-secrets", top)
        self.assertIn("3 pod Running", top)
        self.assertIn("vault-secrets-operator", top)
        self.assertIn("APIManager", top)
        self.assertIn("Incident Commander", top)
        self.assertIn("tidak ada di repo", top)
        # Auto-containment snippet is explicitly illustrative, not shipped.
        self.assertIn("Ilustratif, tidak di-ship", text)
        self.assertNotIn("# scripts/auto-contain.sh\n", text)
        self.assertFalse((REPO_ROOT / "scripts" / "auto-contain.sh").exists())
        # Old-domain placeholder emails were removed.
        self.assertNotIn("fajjjar.my.id", text)
        self.assertIn("[CONTACT TBD]", text)
        # Body preserved: scenarios and original procedures remain.
        for token in (
            "## Immediate Response Procedures",
            "## Specific Incident Scenarios",
            "## Post-Incident Procedures",
            "## Security Monitoring Setup",
            "### Scenario 1: Data Breach",
            "### Scenario 4: Circuit Breaker Failures",
            "## Contact Information",
        ):
            self.assertIn(token, text)
        # Premise guard: ESO subscription/config manifests exist in repo.
        vault_dir = (REPO_ROOT / "infrastructure" / "platform" / "security"
                     / "vault")
        sub = (vault_dir / "external-secrets-subscription.yaml").read_text(
            encoding="utf-8")
        self.assertIn("name: external-secrets-operator", sub)
        cfg = (REPO_ROOT / "infrastructure" / "foundation" / "cluster-operators"
               / "external-secrets-config.yaml").read_text(encoding="utf-8")
        self.assertIn("kind: ExternalSecretsConfig", cfg)

    def test_database_cache_optimization_guide_live_errata_matches_repo(self):
        # Guide predates the Infinispan Hot Rod primary + Caffeine fallback
        # and still calls the distributed tier "Redis". Add dated live errata
        # recording payu-dev topology, source implementation, and local-only
        # JDBC snippets; preserve the historical body.
        path = REPO_ROOT / "docs" / "guides" / "DATABASE_CACHE_OPTIMIZATION.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith(
            "# Database and Caching Optimization Guide"))
        top = text[:text.index("## Overview")]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", top)
        self.assertIn("OCP 4.22.25", top)
        self.assertIn("`payu-dev` 32/32", top)
        self.assertIn("`payu-sit`/`payu-uat`/`payu-preprod`", top)
        self.assertIn("33/33", top)
        self.assertIn("DEPLOY-ENV-001", top)
        self.assertIn("payu-cache", top)
        self.assertIn("quay.io/infinispan/server:16.2.1", top)
        self.assertIn("Hot Rod", top)
        self.assertIn("payu-cache-resp", top)
        self.assertIn("redis:7.4-alpine", top)
        self.assertIn("RESP", top)
        self.assertIn("11222", top)
        self.assertIn("HotRodDistributedCacheServiceImpl", top)
        self.assertIn("CacheAutoConfiguration", top)
        self.assertIn("LocalCacheService", top)
        self.assertIn("Caffeine", top)
        self.assertIn("legacy", top)
        self.assertIn("local development", top)
        self.assertIn("`payu-database`", top)
        # Body preserved: all original sections, metrics, and examples remain.
        for token in (
            "## Cache Starter Enhancements",
            "## Database Optimization",
            "## Caching Strategy",
            "## Health Check Improvements",
            "## Service Configuration",
            "## Materialized Views",
            "## Query Optimization",
            "## Monitoring and Metrics",
            "## Troubleshooting",
            "cache.local.hits",
            "cache.distributed.hits",
            "localhost:5432",
            "Redis Caching Best Practices",
        ):
            self.assertIn(token, text)
        # Premise guard: source still implements primary Hot Rod distributed
        # cache with Caffeine local fallback wired by CacheAutoConfiguration.
        cache_src = (REPO_ROOT / "backend" / "shared" / "cache-starter"
                     / "src" / "main" / "java" / "id" / "payu" / "cache")
        hotrod_impl = (cache_src / "service"
                       / "HotRodDistributedCacheServiceImpl.java").read_text(
            encoding="utf-8")
        self.assertIn("extends DistributedCacheService", hotrod_impl)
        self.assertIn("RemoteCacheManager", hotrod_impl)
        autoconfig = (cache_src / "config"
                      / "CacheAutoConfiguration.java").read_text(
            encoding="utf-8")
        self.assertIn("new HotRodDistributedCacheServiceImpl", autoconfig)
        self.assertIn("new LocalCacheService", autoconfig)
        hotrod_config = (cache_src / "config"
                         / "HotRodCacheConfig.java").read_text(
            encoding="utf-8")
        self.assertIn('havingValue = "hotrod"', hotrod_config)
        local = (cache_src / "service" / "LocalCacheService.java").read_text(
            encoding="utf-8")
        self.assertIn("import com.github.benmanes.caffeine.cache.Caffeine",
                      local)
        self.assertIn("Caffeine.<String, Object>newBuilder()", local)
        primary = (cache_src / "service" / "CacheService.java").read_text(
            encoding="utf-8")
        self.assertIn("private final DistributedCacheService distributedCache",
                      primary)
        self.assertIn("private final LocalCacheService localCache", primary)
        # Premise guard: repo manifests carry the live cache topology and the
        # dev-cache component selects the Hot Rod provider.
        data_dev = (REPO_ROOT / "infrastructure" / "platform" / "data"
                    / "overlays" / "dev")
        infinispan = (data_dev / "infinispan-standalone.yaml").read_text(
            encoding="utf-8")
        self.assertIn("kind: StatefulSet", infinispan)
        self.assertIn("name: payu-cache", infinispan)
        self.assertIn("image: quay.io/infinispan/server:16.2.1", infinispan)
        self.assertIn("port: 11222", infinispan)
        redis = (data_dev / "redis-standalone.yaml").read_text(
            encoding="utf-8")
        self.assertIn("kind: Deployment", redis)
        self.assertIn("name: payu-cache-resp", redis)
        self.assertIn("image: docker.io/library/redis:7.4-alpine", redis)
        self.assertIn("port: 11222", redis)
        dev_cache = (REPO_ROOT / "infrastructure" / "workloads" / "overlays"
                     / "payu-dev" / "components" / "dev-cache"
                     / "kustomization.yaml").read_text(encoding="utf-8")
        self.assertIn("kind: Component", dev_cache)
        self.assertIn("PAYU_CACHE_PROVIDER", dev_cache)
        self.assertIn("PAYU_CACHE_HOTROD_SERVER_LIST", dev_cache)
        self.assertIn("value: hotrod", dev_cache)
        # Service Configuration paths must match actual resource files:
        # wallet uses application.yml (no application.yaml); account and
        # transaction locations resolve as documented.
        self.assertIn(
            "`backend/wallet-service/src/main/resources/application.yml`",
            text)
        self.assertNotIn(
            "`backend/wallet-service/src/main/resources/application.yaml`",
            text)
        self.assertIn(
            "`backend/account-service/src/main/resources/application.yaml`",
            text)
        for rel in (
            "backend/wallet-service/src/main/resources/application.yml",
            "backend/account-service/src/main/resources/application.yaml",
            "backend/transaction-service/src/main/resources/application.yml",
        ):
            self.assertTrue((REPO_ROOT / rel).is_file(), f"missing {rel}")
        self.assertFalse(
            (REPO_ROOT / "backend" / "wallet-service" / "src" / "main"
             / "resources" / "application.yaml").is_file(),
            "wallet premise changed: application.yaml now exists")

    def test_webhook_handling_guide_live_errata_matches_repo(self):
        # Guide calls webhook idempotency "Redis-based" and points at generic
        # framework classes; add dated live errata scoping Redis to legacy/RESP
        # naming, recording the actual api-commons package and cache topology,
        # and preserve the historical body/examples.
        path = REPO_ROOT / "docs" / "guides" / "WEBHOOK_HANDLING.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# Webhook Handling Framework"))
        top = text[:text.index("## Overview")]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", top)
        self.assertIn("OCP 4.22.25", top)
        self.assertIn("`payu-dev` 32/32", top)
        self.assertIn("`payu-sit`/`payu-uat`/`payu-preprod`", top)
        self.assertIn("33/33", top)
        self.assertIn("DEPLOY-ENV-001", top)
        self.assertIn("legacy", top)
        self.assertIn("RESP", top)
        self.assertIn("local development", top)
        self.assertIn("backend/shared/api-commons/src/main/java/id/payu/api/common/webhook/", top)
        self.assertIn("id.payu.api.common.webhook", top)
        for name in ("WebhookHandler", "WebhookVerifier", "WebhookProcessor",
                     "WebhookConfig", "WebhookProcessingException",
                     "WebhookValidationException"):
            self.assertIn(name, top)
        self.assertIn("DistributedAtomicCache", top)
        self.assertIn("OutboxService", top)
        self.assertIn("HotRodDistributedCacheServiceImpl", top)
        self.assertIn("DistributedCacheIdempotencyRepository", top)
        self.assertIn("IdempotencyAutoConfiguration", top)
        self.assertIn("payu-cache", top)
        self.assertIn("payu-cache-resp", top)
        self.assertIn("quay.io/infinispan/server:16.2.1", top)
        self.assertIn("redis:7.4-alpine", top)
        self.assertIn("11222", top)
        # Body preserved: original sections, security model, and examples remain.
        for token in (
            "## Architecture",
            "## Security Features",
            "## Quick Start",
            "## Core Components",
            "## Best Practices",
            "## Troubleshooting",
            "## API Reference",
            "Redis-based idempotency keys",
            'HMAC-SHA256(timestamp + "." + payload)',
            "MessageDigest.isEqual()",
            "webhook-events",
            "### 4. Create REST Endpoint",
        ):
            self.assertIn(token, text)
        # Premise guard: webhook framework classes live in api-commons and
        # carry the behavior the errata names.
        webhook_src = (REPO_ROOT / "backend" / "shared" / "api-commons"
                       / "src" / "main" / "java" / "id" / "payu" / "api"
                       / "common" / "webhook")
        for name in ("WebhookHandler.java", "WebhookVerifier.java",
                     "WebhookProcessor.java", "WebhookConfig.java",
                     "WebhookProcessingException.java",
                     "WebhookValidationException.java"):
            self.assertTrue((webhook_src / name).is_file(), name)
        handler = (webhook_src / "WebhookHandler.java").read_text(
            encoding="utf-8")
        self.assertIn("public interface WebhookHandler", handler)
        verifier = (webhook_src / "WebhookVerifier.java").read_text(
            encoding="utf-8")
        self.assertIn('HMAC_ALGORITHM = "HmacSHA256"', verifier)
        self.assertIn('timestamp + "." + payload', verifier)
        self.assertIn("MessageDigest.isEqual", verifier)
        processor = (webhook_src / "WebhookProcessor.java").read_text(
            encoding="utf-8")
        self.assertIn("private final DistributedAtomicCache distributedCache",
                      processor)
        self.assertIn('KEY_PREFIX = "webhook:"', processor)
        self.assertIn("outboxService.createEvent", processor)
        # Premise guard: shared HTTP idempotency uses the distributed-cache
        # repository (also wired over the same distributed cache).
        idem_src = (REPO_ROOT / "backend" / "shared" / "api-commons"
                    / "src" / "main" / "java" / "id" / "payu" / "commons"
                    / "idempotency")
        repo_path = idem_src / "DistributedCacheIdempotencyRepository.java"
        self.assertTrue(repo_path.is_file())
        repo_text = repo_path.read_text(encoding="utf-8")
        self.assertIn("implements IdempotencyRepository", repo_text)
        self.assertIn("distributedCache.putString", repo_text)
        autoconfig = (idem_src / "IdempotencyAutoConfiguration.java").read_text(
            encoding="utf-8")
        self.assertIn("new DistributedCacheIdempotencyRepository", autoconfig)
        # Premise guard: cache-starter primary implementation is Hot Rod, the
        # dev-cache component selects it, and repo manifests carry the live
        # payu-dev cache topology.
        hotrod = (REPO_ROOT / "backend" / "shared" / "cache-starter"
                  / "src" / "main" / "java" / "id" / "payu" / "cache"
                  / "service" / "HotRodDistributedCacheServiceImpl.java").read_text(
            encoding="utf-8")
        self.assertIn("extends DistributedCacheService", hotrod)
        self.assertIn("RemoteCacheManager", hotrod)
        dev_cache = (REPO_ROOT / "infrastructure" / "workloads" / "overlays"
                     / "payu-dev" / "components" / "dev-cache"
                     / "kustomization.yaml").read_text(encoding="utf-8")
        self.assertIn("PAYU_CACHE_HOTROD", dev_cache)
        self.assertIn("PAYU_CACHE_HOTROD_SERVER_LIST", dev_cache)
        self.assertIn("value: hotrod", dev_cache)
        data_dev = (REPO_ROOT / "infrastructure" / "platform" / "data"
                    / "overlays" / "dev")
        infinispan = (data_dev / "infinispan-standalone.yaml").read_text(
            encoding="utf-8")
        self.assertIn("name: payu-cache", infinispan)
        self.assertIn("quay.io/infinispan/server:16.2.1", infinispan)
        self.assertIn("port: 11222", infinispan)
        redis = (data_dev / "redis-standalone.yaml").read_text(
            encoding="utf-8")
        self.assertIn("name: payu-cache-resp", redis)
        self.assertIn("redis:7.4-alpine", redis)
        self.assertIn("port: 11222", redis)

    def test_active_guides_have_no_stale_fajjjar_domain(self):
        # Active guides (LESSONS.md is historical) must not carry the old
        # shared fajjjar.my.id domain in runnable examples.
        guides = REPO_ROOT / "docs" / "guides"
        active = sorted(
            g for g in guides.glob("*.md") if g.name != "LESSONS.md"
        )
        self.assertTrue(active, "no active guide files found")
        for path in active:
            text = path.read_text(encoding="utf-8")
            self.assertNotIn(
                "fajjjar.my.id", text, f"{path.name}: stale fajjjar.my.id"
            )
        onboarding = (guides / "ONBOARDING.md").read_text(encoding="utf-8")
        self.assertIn(
            'git config --global user.email "email.kamu@example.com"',
            onboarding,
        )
        tdd = (guides / "TDD_QUICK_REFERENCE.md").read_text(encoding="utf-8")
        self.assertIn(
            '.isEqualTo("test@example.com")', tdd
        )

    def test_partner_onboarding_runbook_live_errata_matches_repo(self):
        # Runbook describes target production dual-control onboarding; add dated
        # live scope noting prod payu is blocked while nonprod partner-service is
        # live, and pin the source/migration premise it names.
        path = REPO_ROOT / "docs" / "operations" / "PARTNER_ONBOARDING_RUNBOOK.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# Partner Onboarding Runbook"))
        top = text[:text.index("## 1. Overview")]
        self.assertIn("Status live sandbox147 (2026-12-18)", top)
        self.assertIn("OCP 4.22.25", top)
        self.assertIn("`payu-dev` 32/32", top)
        self.assertIn("`payu-sit`/`payu-uat`/`payu-preprod` 33/33", top)
        self.assertIn("`payu` (prod) 0/0", top)
        self.assertIn("DEPLOY-ENV-001", top)
        self.assertIn("target/ilustratif", top)
        for name in ("PartnerService", "PartnerController", "PartnerSlaScheduler",
                     "PartnerOnboardingMetrics", "PartnerStatus",
                     "V21__dual_control_maker_checker.sql"):
            self.assertIn(name, top)
        # Body preserved: original sections and examples remain.
        for token in (
            "## 1. Overview",
            "## 2. SLO / SLA & SLI",
            "## 3. State Machine",
            "## 4. API & RBAC (Keycloak)",
            "## 5. Audit & Events",
            "## 6. Scheduler",
            "## 7. Runbook Playbook",
            "## 8. On-Call",
            "## 9. Verification",
            "## 10. Rollback / Migration",
            "http://partner-service/v1/partners",
            "chk_maker_checker",
        ):
            self.assertIn(token, text)
        # Premise guard: classes and migration named in errata exist and carry
        # the dual-control behavior the runbook claims.
        src = (REPO_ROOT / "backend" / "partner-service" / "src" / "main"
               / "java" / "id" / "payu" / "partner")
        for rel in ("application/service/PartnerService.java",
                    "adapter/web/PartnerController.java",
                    "application/scheduler/PartnerSlaScheduler.java",
                    "application/metrics/PartnerOnboardingMetrics.java",
                    "domain/PartnerStatus.java"):
            self.assertTrue((src / rel).is_file(), rel)
        migration = (REPO_ROOT / "backend" / "partner-service" / "src" / "main"
                     / "resources" / "db" / "migration"
                     / "V21__dual_control_maker_checker.sql").read_text(
            encoding="utf-8")
        self.assertIn("chk_maker_checker", migration)
        self.assertIn("maker_id <> checker_id", migration)
        controller = (src / "adapter/web/PartnerController.java").read_text(
            encoding="utf-8")
        self.assertIn('/v1/partners', controller)
        scheduler = (src / "application/scheduler/PartnerSlaScheduler.java").read_text(
            encoding="utf-8")
        self.assertIn('@Scheduled(fixedDelay = 900000)', scheduler)
        self.assertIn('@SchedulerLock(name = "PartnerSlaScheduler_checkSla"', scheduler)
        self.assertIn("payu.partner.sla-page.v1", scheduler)
        self.assertIn("payu.partner.sla-telegram.v1", scheduler)
        metrics = (src / "application/metrics/PartnerOnboardingMetrics.java").read_text(
            encoding="utf-8")
        self.assertIn("partner_onboarding_age_hours", metrics)
        status = (src / "domain/PartnerStatus.java").read_text(encoding="utf-8")
        self.assertIn("PENDING_APPROVAL", status)
        self.assertIn("REJECTED", status)

    def test_incident_response_live_errata_matches_repo(self):
        # Incident response doc claimed alerting "OCP destroyed"; live sandbox147
        # is OCP 4.22.25 with built-in Alertmanager Ready but no PagerDuty/Slack
        # integration configured. Pin the dated errata and the manifest premise.
        path = REPO_ROOT / "docs" / "operations" / "INCIDENT_RESPONSE.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# Incident Severity & Escalation Framework"))
        top = text[:text.index("## Severity Levels")]
        self.assertIn("Status live sandbox147 (2026-12-18)", top)
        self.assertIn("OCP 4.22.25", top)
        self.assertIn("openshift-monitoring/main", top)
        self.assertIn("2/2 Ready", top)
        self.assertIn("No PagerDuty/Opsgenie/Slack/status-page integration is configured", top)
        self.assertIn("`payu-dev` 32/32", top)
        self.assertIn("`payu-sit`/`payu-uat`/`payu-preprod` 33/33", top)
        self.assertIn("`payu` 0/0", top)
        self.assertIn("DEPLOY-ENV-001", top)
        self.assertIn("target-only until configured", top)
        self.assertNotIn("OCP destroyed", text)
        self.assertNotIn("no alerting integration active", text)
        # Body preserved.
        for token in (
            "## Severity Levels",
            "## Escalation Path",
            "## P1 Triggers (Auto-Escalate)",
            "## P2 Triggers (Escalate to Service Owner)",
            "## Communication Channels",
            "## Postmortem Template",
            "## On-Call Rotation",
            "Configure PagerDuty/Opsgenie service + rotation schedule",
        ):
            self.assertIn(token, text)
        # Premise guard: repo PagerDuty manifest exists and is placeholder-only.
        manifest = (REPO_ROOT / "infrastructure" / "platform" / "observability"
                    / "monitoring" / "alerts"
                    / "pagerduty-integration.yaml").read_text(encoding="utf-8")
        self.assertIn("kind: ConfigMap", manifest)
        self.assertIn("YOUR_PAGERDUTY_SERVICE_KEY", manifest)

    def test_litmus_compat_guide_live_errata_and_premises_match_repo(self):
        # Compatibility report is dated historical evidence (2026-05-02,
        # OCP 4.22.6/CRI-O 1.33.10). Live sandbox147 OCP 4.22.25 has no
        # Litmus CRDs/namespace/pods; pin the errata, preserved body, and
        # repo manifest premises.
        path = REPO_ROOT / "docs" / "guides" / "LITMUS_CHAOS_OPENSHIFT_COMPATIBILITY.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# LitmusChaos OpenShift 4.22 + CRI-O Compatibility Report"))
        top = text[:text.index("## Executive Summary")]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", top)
        self.assertIn("OpenShift 4.22.25", top)
        self.assertIn("chaosengines.litmuschaos.io", top)
        self.assertIn("NotFound", top)
        self.assertIn("tanpa namespace/pod `litmus`", top)
        self.assertIn("tanpa eksekusi Litmus/Krkn live", top)
        self.assertIn("bukti historis", top)
        self.assertIn("OCP 4.22.6", top)
        self.assertIn("CRI-O 1.33.10", top)
        self.assertIn("jangan jalankan helper experiment di shared cluster", top)
        for token in (
            "## Executive Summary",
            "## Compatibility Matrix",
            "## Root Cause Analysis",
            "## Required RBAC / SCC Setup (Applied)",
            "## Recommended Workarounds",
            "## Files",
            "## References",
            "pod-delete",
            "futex_wait",
        ):
            self.assertIn(token, text)
        scc = REPO_ROOT / "infrastructure" / "platform" / "security" / "litmus" / "scc.yaml"
        self.assertTrue(scc.is_file())
        scc_text = scc.read_text(encoding="utf-8")
        self.assertIn("name: litmus-chaos", scc_text)
        self.assertIn("allowHostPID: true", scc_text)
        self.assertIn("infrastructure/platform/security/litmus/scc.yaml", text)
        self.assertFalse((REPO_ROOT / "infrastructure" / "platform" / "chaos" / "litmus-scc.yaml").exists())
        chaos = REPO_ROOT / "infrastructure" / "platform" / "chaos" / "overlays"
        for env in ("payu-sit", "payu-uat", "payu-preprod"):
            self.assertTrue((chaos / env / "kustomization.yaml").is_file(), env)
            self.assertTrue((chaos / env / "litmus-agent.yaml").is_file(), env)

    def test_agent_skills_guide_live_errata_matches_repo(self):
        # AGENT_SKILLS_GUIDE.md is a January 2026 v3.0.0/17-skill snapshot,
        # but .agents/ moved to registry 3.3.0 with 53 skill directories,
        # no commands/settings.json, and one .claude -> .agents symlink.
        path = REPO_ROOT / "docs" / "guides" / "AGENT_SKILLS_GUIDE.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith(
            "# PayU Agent Skills Guide: Multi-Engineer AI Ecosystem"))
        top = text[:text.index("## 🏛️ Arsitektur AI Ecosystem")]
        self.assertIn("Status repo/live sandbox147 (2026-12-18) — ERRATA", top)
        self.assertIn("`.agents/skills/REGISTRY.yaml` version `3.3.0`", top)
        self.assertIn("last_updated `2026-08-21`", top)
        self.assertIn("53 direktori skill", top)
        self.assertIn("tidak ada `.agents/commands/`, `.agents/settings.json`, `.agents/package.json`", top)
        self.assertIn("`.claude` adalah satu symlink ke `.agents`", top)
        self.assertIn("historis v3.0.0", top)
        # Premise guard: actual repo state matches the errata.
        agents = REPO_ROOT / ".agents"
        registry = (agents / "skills" / "REGISTRY.yaml").read_text(encoding="utf-8")
        self.assertIn("version: 3.3.0", registry)
        self.assertIn("last_updated: 2026-08-21", registry)
        skill_dirs = [d for d in (agents / "skills").iterdir() if d.is_dir()]
        self.assertEqual(len(skill_dirs), 53)
        for name in ("agents", "skills", "workflows", "resources", "rules"):
            self.assertTrue((agents / name).is_dir(), name)
        for name in ("package.json", "package-lock.json", "node_modules"):
            self.assertFalse((agents / name).exists(), name)
        self.assertFalse((agents / "commands").exists())
        self.assertFalse((agents / "settings.json").exists())
        claude = REPO_ROOT / ".claude"
        self.assertTrue(claude.is_symlink())
        self.assertEqual(claude.readlink(), Path(".agents"))
        self.assertEqual(claude.resolve(), agents.resolve())
        # Historical body preserved.
        for token in (
            "**Version**: 3.0.0 (January 2026)",
            "## 🧩 Peta Komponen (Source of Truth)",
            "## 🧩 Ecosystem Mapping (17 Skills)",
            "## 🤖 Specialized AI Agents (The Workers)",
            "## 📊 Enterprise Readiness",
            "_Last Updated: January 2026 (v3.0.0)_",
        ):
            self.assertIn(token, text)

    def test_api_standards_live_errata_matches_repo(self):
        # API_STANDARDS.md base URL table carries the historical/target
        # fajjjar.my.id domains; add dated live sandbox147 scope and pin the
        # validate-api.sh premise plus preserved body.
        path = REPO_ROOT / "docs" / "api" / "API_STANDARDS.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# API Standards & Guidelines"))
        top = text[:text.index("## 📋 Overview")]
        self.assertIn("Status live sandbox147 (2026-12-18)", top)
        self.assertIn("historis/target", top)
        self.assertIn("payu.fajjjar.my.id", top)
        self.assertIn(
            "payu-dev.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com", top)
        self.assertIn("analytics-ws", top)
        self.assertIn("broker", top)
        self.assertIn(
            "gateway-<env>.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com", top)
        self.assertIn("dev gateway tidak di-route publik", top)
        self.assertIn("localhost:8080/api/v1", top)
        self.assertIn("local development", top)
        self.assertIn("scripts/validation/validate-api.sh", top)
        # Body preserved.
        for token in (
            "### Environment-Based URLs",
            "https://api.dev.payu.fajjjar.my.id/api/v1",
            "https://api.sit.payu.fajjjar.my.id/api/v1",
            "https://api.uat.payu.fajjjar.my.id/api/v1",
            "https://api.payu.fajjjar.my.id/api/v1",
            "https://{environment}.payu.fajjjar.my.id/api/v{version}/{service}/{resource}[/{id}][/{sub-resource}]",
            "## 📐 URL Naming Conventions",
            "## 🎭 Idempotency",
            "## ✅ API Validation (Spectral)",
            "./scripts/validation/validate-api.sh",
            "API Design Checklist",
        ):
            self.assertIn(token, text)
        # Premise guard: validation script exists and pins Spectral CLI.
        script = REPO_ROOT / "scripts" / "validation" / "validate-api.sh"
        self.assertTrue(script.is_file(), "validate-api.sh missing")
        self.assertIn('SPECTRAL_VERSION="6.14.2"', script.read_text(encoding="utf-8"))

    def test_security_docs_have_no_stale_fajjjar_domain(self):
        # Pen test attack example carried the old shared domain placeholder.
        docs = sorted((REPO_ROOT / "docs" / "security").rglob("*.md"))
        self.assertTrue(docs, "no security docs found")
        for path in docs:
            text = path.read_text(encoding="utf-8")
            self.assertNotIn(
                "fajjjar.my.id", text, f"{path.name}: stale fajjjar.my.id"
            )
        pentest = (REPO_ROOT / "docs" / "security" / "PENTEST_REPORT.md").read_text(
            encoding="utf-8"
        )
        self.assertIn('"email":"victim@example.com"', pentest)

    def test_chatops_spec_only_errata_matches_repo(self):
        # CHATOPS.md is a DEVSECOPS-013 specification only; live sandbox147 has
        # no chatops workload, no payu.audit.bot.command topic, and no Vault.
        path = REPO_ROOT / "docs" / "operations" / "CHATOPS.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# ChatOps Slack Bot Commands"))
        top = text[:text.index("## Overview")]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", top)
        self.assertIn("spesifikasi/target-only", top)
        self.assertIn("belum diimplementasikan dan belum dideploy", top)
        self.assertIn("`oc get deploy,pods -A | grep chatops` kosong", top)
        self.assertIn("`payu.audit.bot.command`", top)
        self.assertIn("118 `KafkaTopic`", top)
        self.assertIn("repo tidak memiliki manifest deployment", top)
        self.assertIn("`oc get ns vault` → NotFound", top)
        self.assertIn("ESO di namespace `external-secrets`", top)
        self.assertIn("`payu-dev` 32/32 Ready", top)
        self.assertIn("`payu-sit`/`payu-uat`/`payu-preprod` 33/33 Ready", top)
        self.assertIn("`payu` (prod) 0/0 terblokir `DEPLOY-ENV-001`", top)
        self.assertIn("target-only", top)
        # Body and final spec-only status preserved.
        for token in (
            "### `/payu-hotfix`",
            "### `/payu-rollback`",
            "### `/payu-status`",
            "### `/payu-incident`",
            "### `/payu-rollout`",
            "Slack → Slack Events API → bot-service (Quarkus/FastAPI) → ArgoCD API / Tekton Triggers / kubectl",
            "`payu-cicd` namespace",
            "Vault `secret/payu/chatops`",
            "`payu.audit.bot.command`",
            "Specification only — bot service not yet implemented",
            "Depends on Slack App provisioning + Vault secret setup",
        ):
            self.assertIn(token, text)
        # Premise guard: no chatops deployment manifest or bot script in repo.
        for base in ("infrastructure", "scripts"):
            hits = [
                str(p.relative_to(REPO_ROOT))
                for p in (REPO_ROOT / base).rglob("*")
                if p.is_file() and "chatops" in p.name.lower()
            ]
            self.assertEqual(hits, [], base)
        for base in ("infrastructure", "scripts"):
            for p in (REPO_ROOT / base).rglob("*"):
                if p.is_file():
                    self.assertNotIn(
                        "chatops",
                        p.read_text(encoding="utf-8", errors="ignore").lower(),
                        str(p.relative_to(REPO_ROOT)),
                    )



    def test_security_policy_live_errata_matches_repo(self):
        # SECURITY.md top table presented Feb-2026 audit scores/statuses as
        # live compliance; scope them as historical audit snapshot and record
        # live sandbox147 gaps (Vault/VSO, logging/Loki, 3scale APIManager,
        # PayU mesh sidecars, chaos) plus prod gate DEPLOY-ENV-001.
        path = REPO_ROOT / "docs" / "security" / "SECURITY.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# PayU Digital Banking Platform - Security Policy"))
        top = text[:text.index("## Security Compliance Status")]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", top)
        self.assertIn("OCP 4.22.25", top)
        self.assertIn("`payu-dev` 32/32", top)
        self.assertIn("`payu-sit`/`payu-uat`/`payu-preprod` 33/33", top)
        self.assertIn("`payu` (prod) 0/0", top)
        self.assertIn("DEPLOY-ENV-001", top)
        self.assertIn("snapshot audit historis", top)
        self.assertIn("bukan sertifikasi produksi live", top)
        self.assertIn("Vault/VSO", top)
        self.assertIn("ESO di `external-secrets`", top)
        self.assertIn("logging/Loki", top)
        self.assertIn("APIManager", top)
        self.assertIn("DEPLOY-010", top)
        self.assertIn("0 sidecar PayU", top)
        self.assertIn("chaos", top)
        # Body preserved: compliance score table and report references stay.
        for token in (
            "| **PCI-DSS v4.0** | 94/100 | Compliant |",
            "| **UU PDP No. 27/2022** | 96/100 | Compliant |",
            "| **OJK Regulations** | 95/100 | Compliant |",
            "| **Overall** | **95/100** | **Compliant** |",
            "## Compliance Reports",
            "| Penetration Testing | Jan 2025 | Passed |",
            "## Security Best Practices",
            "**Document Owner**: Chief Information Security Officer",
        ):
            self.assertIn(token, text)
        # Premise guard: referenced audit report files exist and gates are real.
        for rel in (
            "docs/security/PCI-DSS-UU-PDP-AUDIT-REPORT.md",
            "docs/security/PENTEST_REPORT.md",
            "docs/security/audits/DATA_PROTECTION_AUDIT_2025-01-30.md",
            "docs/compliance/OJK_BI_REGULATORY_AUDIT.md",
        ):
            self.assertTrue((REPO_ROOT / rel).is_file(), f"audit report missing: {rel}")
        todos = (REPO_ROOT / "docs" / "roadmap" / "TODOS.md").read_text(encoding="utf-8")
        self.assertIn("DEPLOY-ENV-001", todos)
        self.assertIn("DEPLOY-010", todos)
        self.assertTrue((REPO_ROOT / "infrastructure" / "platform" / "mesh").is_dir())


    def test_pci_dss_uu_pdp_audit_report_live_errata_matches_repo(self):
        # PCI-DSS-UU-PDP-AUDIT-REPORT.md (Feb 2026) states scores
        # 94/96/95/95 Compliant and Compliant control statuses (Vault,
        # cert-manager, Trivy/Clair, Snyk) as live compliance; scope them as
        # historical audit snapshot and record live sandbox147 gaps.
        path = REPO_ROOT / "docs" / "security" / "PCI-DSS-UU-PDP-AUDIT-REPORT.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# PayU Digital Banking Platform\n# PCI-DSS v4.0 & UU PDP Compliance Audit Report"))
        top = text[:text.index("## Executive Summary")]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", top)
        self.assertIn("Audit Date**: February 20, 2026", top)
        self.assertIn("snapshot audit historis", top)
        self.assertIn("bukan sertifikasi produksi live", top)
        self.assertIn("OCP 4.22.25", top)
        self.assertIn("`payu-dev` 32/32", top)
        self.assertIn("`payu-sit`/`payu-uat`/`payu-preprod` 33/33", top)
        self.assertIn("`payu` (prod) 0/0", top)
        self.assertIn("DEPLOY-ENV-001", top)
        self.assertIn("Vault/VSO", top)
        self.assertIn("ESO di `external-secrets`", top)
        self.assertIn("logging/Loki", top)
        self.assertIn("APIManager", top)
        self.assertIn("DEPLOY-010", top)
        self.assertIn("0 sidecar PayU", top)
        self.assertIn("chaos", top)
        # Body preserved: score premise, evidence claims, sign-off remain.
        for token in (
            "| **PCI-DSS v4.0** | 94/100 | Compliant |",
            "| **UU PDP** | 96/100 | Compliant |",
            "| **OJK Regulations** | 95/100 | Compliant |",
            "| **Overall** | **95/100** | **Compliant** |",
            "Key externalization via Vault",
            "cert-manager + Let's Encrypt",
            "Trivy, Clair integration",
            "Snyk monitoring",
            "## 7. Sign-off",
            "*End of Report*",
        ):
            self.assertIn(token, text)
        # Premise guard: prod gates are real roadmap entries.
        todos = (REPO_ROOT / "docs" / "roadmap" / "TODOS.md").read_text(encoding="utf-8")
        self.assertIn("DEPLOY-ENV-001", todos)
        self.assertIn("DEPLOY-010", todos)


    def test_pentest_report_live_errata_matches_repo(self):
        # PENTEST_REPORT.md (PENTEST-2025-001, Jan 2025, 8 services) marks
        # itself SIGNED OFF, Overall compliant and production-deployment
        # authorized with no live scope; add dated sandbox147 errata scoping
        # those claims as a historical audit snapshot and pin live gaps.
        path = REPO_ROOT / "docs" / "security" / "PENTEST_REPORT.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# PayU Digital Banking Platform\n# Final Penetration Testing Report"))
        top = text[:text.index("## Executive Summary")]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", top)
        self.assertIn("PENTEST-2025-001", top)
        self.assertIn("22 Januari 2025", top)
        self.assertIn("8 layanan", top)
        self.assertIn("snapshot audit historis", top)
        self.assertIn("bukan sertifikasi produksi live", top)
        self.assertIn("SIGNED OFF", top)
        self.assertIn("Overall compliant", top)
        self.assertIn("APPROVED FOR PRODUCTION DEPLOYMENT", top)
        self.assertIn("OCP 4.22.25", top)
        self.assertIn("`payu-dev` 32/32", top)
        self.assertIn("`payu-sit`/`payu-uat`/`payu-preprod` 33/33", top)
        self.assertIn("`payu` (prod) 0/0", top)
        self.assertIn("DEPLOY-ENV-001", top)
        self.assertIn("Vault/VSO", top)
        self.assertIn("ESO di `external-secrets`", top)
        self.assertIn("logging/Loki", top)
        self.assertIn("APIManager", top)
        self.assertIn("DEPLOY-010", top)
        self.assertIn("0 sidecar PayU", top)
        self.assertIn("chaos", top)
        # Premise guarded by the report's own historical scope/date markers.
        self.assertIn("> **Report ID**: PENTEST-2025-001", text)
        self.assertIn("> **Report Date**: 2025-01-22", text)
        self.assertIn("8 microservices (account, transaction, wallet, auth, KYC, billing, notification, analytics, gateway)", text)
        # Body preserved: key findings, sign-off and sections remain.
        for token in (
            "> **Report Status**: ✅ **SIGNED OFF**",
            "0 Critical vulnerabilities",
            "**APPROVED FOR PRODUCTION DEPLOYMENT**",
            "## 7. Sign-off",
            "### 7.4 Production Deployment Authorization",
            "**Status**: ✅ **AUTHORIZED FOR PRODUCTION DEPLOYMENT**",
            "## 8. Appendices",
            "**Last Updated**: 2025-01-22",
        ):
            self.assertIn(token, text)
        # Premise guard: prod gates are real roadmap entries.
        todos = (REPO_ROOT / "docs" / "roadmap" / "TODOS.md").read_text(encoding="utf-8")
        self.assertIn("DEPLOY-ENV-001", todos)
        self.assertIn("DEPLOY-010", todos)


    def test_pentest_schedule_live_errata_matches_repo(self):
        # PENTEST_SCHEDULE.md carried "Depends on OpenShift cluster restoration"
        # though live sandbox147 is OCP 4.22.25 with payu-preprod live; scope
        # the schedule template as target-only, provider pending, prod gated.
        path = REPO_ROOT / "docs" / "security" / "PENTEST_SCHEDULE.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# Penetration Testing Schedule"))
        top = text[:text.index("## Quarterly Pen Test Cadence")]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", top)
        self.assertIn("OCP 4.22.25", top)
        self.assertIn("`payu-dev` 32/32", top)
        self.assertIn("`payu-sit`/`payu-uat`/`payu-preprod` 33/33", top)
        self.assertIn("`payu` (prod) 0/0", top)
        self.assertIn("DEPLOY-ENV-001", top)
        self.assertIn("target live", top)
        self.assertIn("schedule template", top)
        self.assertIn("no tests executed", top)
        self.assertIn("provider", top)
        self.assertIn("pending", top)
        # Scope docs are target-only links absent from repo; errata notes it
        # and both bullets carry the target marker.
        self.assertIn("PENTEST_SCOPE_PREPROD.md` dan `docs/security/PENTEST_SCOPE_PROD.md` tidak ada di repo", top)
        self.assertEqual(text.count("[target; belum ada di repo]"), 2)
        for scope_name in ("PENTEST_SCOPE_PREPROD.md", "PENTEST_SCOPE_PROD.md"):
            self.assertFalse(
                (REPO_ROOT / "docs" / "security" / scope_name).exists(),
                f"{scope_name}: scope doc now exists; update schedule errata",
            )
        self.assertNotIn("cluster restoration", text)
        # Body preserved: schedule, scope, CAB, SLA, checklist remain.
        for token in (
            "## Quarterly Pen Test Cadence",
            "**Q3 2026** (Jul-Sep)",
            "## Scope Per Environment",
            "## CAB Approval Workflow",
            "## Remediation SLA",
            "## Pre-Test Checklist",
            "docs/security/PENTEST_SCOPE_PREPROD.md",
            "docs/security/PENTEST_SCOPE_PROD.md",
            "Track as DEVSECOPS-009",
        ):
            self.assertIn(token, text)
        # Premise guard: roadmap links the schedule and prod gate is real.
        todos = (REPO_ROOT / "docs" / "roadmap" / "TODOS.md").read_text(
            encoding="utf-8")
        self.assertIn("../security/PENTEST_SCHEDULE.md", todos)
        self.assertIn("DEPLOY-ENV-001", todos)


    def test_slsa_level3_roadmap_live_errata_matches_repo(self):
        # SLSA-Level-3-Roadmap.md claims provenance attestation is already
        # enabled via Tekton Chains and marks Gap Analysis rows ✅. It must
        # carry a dated errata scoping those checkmarks as target/partial,
        # not live SLSA L3; 2026-12-26 update records sandbox2214 TAS/Rekor +
        # transparency enabled (CICD-CHAIN-TLOG-001 closed).
        path = REPO_ROOT / "docs" / "security" / "SLSA-Level-3-Roadmap.md"
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# SLSA Level 3 — Hermetic Builds & Build Isolation"))
        top = text[:text.index("SLSA Level 3 requires:")]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", top)
        self.assertIn("target/partial", top)
        self.assertIn("bukan sertifikasi SLSA Level 3 live", top)
        self.assertIn("already enabled via Tekton Chains", top)
        for row in ("Reproducible builds", "Provenance attestation", "Build isolation"):
            self.assertIn(row, top)
        self.assertIn('transparency.enabled: "true"', top)
        self.assertIn("rekor-server.trusted-artifact-signer.svc", top)
        self.assertIn("CICD-CHAIN-TLOG-001", top)
        self.assertIn("OCP 4.22.25", top)
        self.assertIn("`payu-dev` 32/32", top)
        self.assertIn("`payu-sit`/`payu-uat`/`payu-preprod` 33/33", top)
        self.assertIn("`payu` (prod) 0/0", top)
        self.assertIn("DEPLOY-ENV-001", top)
        self.assertIn("Vault/VSO", top)
        self.assertIn("ESO di `external-secrets`", top)
        self.assertIn("logging/Loki", top)
        self.assertIn("APIManager", top)
        self.assertIn("DEPLOY-010", top)
        self.assertIn("0 sidecar PayU", top)
        self.assertIn("chaos", top)
        # Premise guard: source pins transparency ON with TAS/Rekor URL,
        # and the roadmap ticket exists.
        pipelines = (REPO_ROOT / "infrastructure" / "platform" / "cicd"
                     / "tekton" / "pipelines.yaml").read_text(encoding="utf-8")
        self.assertIn('transparency.enabled: "true"', pipelines)
        self.assertIn("http://rekor-server.trusted-artifact-signer.svc", pipelines)
        todos = (REPO_ROOT / "docs" / "roadmap" / "TODOS.md").read_text(encoding="utf-8")
        self.assertIn("CICD-CHAIN-TLOG-001", todos)
        self.assertIn("DEPLOY-ENV-001", todos)
        # Body preserved: requirements, reproduction snippets, gap table,
        # next steps remain as target plan.
        for token in (
            "## PayU Tekton Pipeline Enhancement",
            "SLSA Level 3 requires:",
            "### 1. Hermetic Build NetworkPolicy",
            "### 2. Maven Settings for Internal Proxy",
            "### 3. Reproducible Build Labels",
            "### 4. Tekton Chains Provenance (Already Enabled)",
            "### 5. Build Isolation via Affinity Assistants",
            "## Gap Analysis",
            "## Next Steps",
            "SOURCE_DATE_EPOCH",
            "5. Document reproducible build verification procedure",
        ):
            self.assertIn(token, text)

    def test_data_protection_audit_live_errata_matches_repo(self):
        # DATA_PROTECTION_AUDIT_2025-01-30.md (SEC-AUDIT-2025-001, 30 Jan
        # 2025) carries OPEN/Non-Compliant findings and a Feb 2026 note
        # saying many were addressed, with no live scope; scope them as a
        # historical audit snapshot and pin live sandbox147 gaps.
        path = (REPO_ROOT / "docs" / "security" / "audits"
                / "DATA_PROTECTION_AUDIT_2025-01-30.md")
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith(
            "# PayU Digital Banking Platform\n"
            "# Data Protection & PII Handling Security Audit"))
        top = text[:text.index("## Executive Summary")]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", top)
        self.assertIn("SEC-AUDIT-2025-001", top)
        self.assertIn("Audit Date**: 2025-01-30", top)
        self.assertIn("OPEN", top)
        self.assertIn("Non-Compliant", top)
        self.assertIn("Feb 2026", top)
        self.assertIn("snapshot audit historis", top)
        self.assertIn("bukan sertifikasi produksi live", top)
        self.assertIn("re-audit", top)
        self.assertIn("belum diketahui", top)
        self.assertIn("OCP 4.22.25", top)
        self.assertIn("`payu-dev` 32/32", top)
        self.assertIn("`payu-sit`/`payu-uat`/`payu-preprod` 33/33", top)
        self.assertIn("`payu` (prod) 0/0", top)
        self.assertIn("DEPLOY-ENV-001", top)
        self.assertIn("Vault/VSO", top)
        self.assertIn("ESO di `external-secrets`", top)
        self.assertIn("logging/Loki", top)
        self.assertIn("APIManager", top)
        self.assertIn("DEPLOY-010", top)
        self.assertIn("0 sidecar PayU", top)
        self.assertIn("chaos", top)
        # Body preserved: finding statuses, verdicts and sign-off remain.
        for token in (
            "**⚠️ Note (Feb 2026)**",
            "### 1.1 Field-Level Encryption Issues (HIGH Severity)",
            "**Status**: ⚠️ **OPEN**",
            "**Status**: ✅ **SECURE**",
            "**Overall PCI-DSS Status**: ❌ **NON-COMPLIANT**",
            "0 Critical, 34 High/Medium",
            "### 4.3 Compliance Status",
            "| PCI-DSS v4.0 | ❌ Non-Compliant | Card data not properly protected |",
            "## 5. Sign-off",
            "**Date**: 2025-01-30",
            "**Next Review**: Within 30 days or after remediation",
        ):
            self.assertIn(token, text)
        # Premise guard: prod gates are real roadmap entries.
        todos = (REPO_ROOT / "docs" / "roadmap" / "TODOS.md").read_text(
            encoding="utf-8")
        self.assertIn("DEPLOY-ENV-001", todos)
        self.assertIn("DEPLOY-010", todos)


    def test_operations_runbooks_have_dated_live_scope_or_errata(self):
        # Active operations docs and runbooks must each carry a dated live
        # scope or errata block; an unscoped doc silently passes off stale
        # cluster claims as live sandbox147 status.
        ops = REPO_ROOT / "docs" / "operations"
        files = sorted(ops.glob("*.md")) + sorted((ops / "runbooks").glob("*.md"))
        self.assertGreater(len(files), 0, "operations docs glob returned empty")
        top_level = sorted(p.name for p in ops.glob("*.md"))
        runbooks = sorted(p.name for p in (ops / "runbooks").glob("*.md"))
        self.assertTrue(top_level, "no top-level operations docs found")
        self.assertTrue(runbooks, "no operations runbooks found")
        self.assertEqual(
            len(files), len(top_level) + len(runbooks),
            "operations doc glob set changed unexpectedly",
        )
        markers = (
            "Status live sandbox147",
            "Status live sandbox2214",
            "ERRATA",
            "Errata 2026-12-18",
            "BUKAN status live",
        )
        for path in files:
            text = path.read_text(encoding="utf-8")
            self.assertTrue(text.strip(), f"{path.name}: empty operations doc")
            self.assertTrue(
                any(marker in text for marker in markers),
                f"{path.name}: missing dated live-scope/errata marker",
            )


    def test_blockers_sprint_plan_live_errata_matches_repo(self):
        # 2026-07-01-blockers-sprint-plan.md treats the OCP cluster as
        # destroyed and has no live scope; scope it as a historical
        # implementation plan and correct the stale claim against live
        # sandbox147 (OCP 4.22.25, non-prod live, prod gated).
        path = (REPO_ROOT / "docs" / "security"
                / "2026-07-01-blockers-sprint-plan.md")
        text = path.read_text(encoding="utf-8")
        self.assertTrue(text.startswith(
            "# PayU Security BLOCKERs Sprint — Implementation Plan"))
        top = text[:text.index("## File Structure (changes)")]
        self.assertIn("Status live sandbox147 (2026-12-18) — ERRATA", top)
        self.assertIn("rencana implementasi historis", top)
        self.assertIn("bukan status live", top)
        self.assertIn("OCP 4.22.25", top)
        self.assertIn("`payu-dev` 32/32", top)
        self.assertIn("`payu-sit`/`payu-uat`/`payu-preprod` 33/33", top)
        self.assertIn("`payu` (prod) 0/0", top)
        self.assertIn("DEPLOY-ENV-001", top)
        self.assertIn("Vault/VSO", top)
        self.assertIn("ESO di `external-secrets`", top)
        self.assertIn("logging/Loki", top)
        self.assertIn("APIManager", top)
        self.assertIn("DEPLOY-010", top)
        self.assertIn("0 sidecar PayU", top)
        self.assertIn("chaos", top)
        # Stale claim absent from active text and errata; GAP-8 bullet
        # notes the historical claim is superseded.
        self.assertNotIn("OCP cluster destroyed May 2", text)
        scope_line = next(
            line for line in text.splitlines()
            if "GAP-8 mTLS strict enforcement" in line
        )
        self.assertIn("klaim historis", scope_line)
        self.assertIn("sudah usang", scope_line)
        self.assertIn("superseded", scope_line)
        self.assertIn("Tracked OCP-007 (deferred)", scope_line)
        # Body preserved: goal, scope, phases and checklist remain.
        for token in (
            "## File Structure (changes)",
            "## Phase 1 — GAP-34: Unsafe Class Deserialization RCE",
            "## Phase 2 — GAP-21: Activate `LogbackMaskingFilter`",
            "## Phase 3 — GAP-23: Insecure OIDC TLS Verification",
            "## Phase 4 — GAP-30 + GAP-28: Fail-Fast on Missing Encryption Password",
            "## Phase 5 — GAP-19: Broken Multitenancy",
            "## Phase 6 — GAP-1: PII Column-Level Encryption (pgcrypto)",
            "## Verification Checklist (before claiming complete)",
            "## Deferred (out-of-scope, documented)",
            "GAP-7 SIEM (INFRA-011)",
        ):
            self.assertIn(token, text)
        # Premise guard: prod gates are real roadmap entries.
        todos = (REPO_ROOT / "docs" / "roadmap" / "TODOS.md").read_text(
            encoding="utf-8")
        self.assertIn("DEPLOY-ENV-001", todos)
        self.assertIn("DEPLOY-010", todos)


    def test_gateway_arch_live_drift_section_matches_repo(self):
        # GATEWAY_ARCH.md is the architecture gap doc; its target/pillar
        # sections stay normative while live sandbox147 gaps are recorded in
        # one dated section (verified read-only oc, 2026-12-18).
        path = REPO_ROOT / "docs" / "roadmap" / "GATEWAY_ARCH.md"
        text = path.read_text(encoding="utf-8")
        heading = "## ⚠️ Live Drift vs Architecture Target (sandbox147, 2026-12-18)"
        self.assertIn(heading, text)
        start = text.index(heading)
        section = text[start:text.index("## 🚀 3scale API Management", start)]
        for token in (
            "OCP 4.22.25",
            "`payu-dev` 32/32",
            "`payu-sit`/`payu-uat`/`payu-preprod` 33/33",
            "`payu` (prod) 0/0",
            "DEPLOY-ENV-001",
            "Applications/ApplicationSets kosong",
            "Vault/VSO",
            "ESO",
            "3 pod",
            "external-secrets",
            "servicemeshoperator.v2.6.7",
            "kiali-operator.v2.33.3",
            "data-science-smcp",
            "redhat-ods-applications-auth-provider",
            "PeerAuthentication default",
            "Sail",
            "IstioCNI",
            "0 sidecar PayU",
            "APIManager",
            "DEPLOY-010",
            "openshift-logging",
            "rollouts.argoproj.io",
            "kind: Rollout",
            "Update live sandbox2214 (2026-12-27)",
            "RolloutManager",
            "payu-rollout-health",
            "allow-rollout-analysis-ingress",
            "Litmus/Krkn",
            "target normatif",
            "TODOS.md",
        ):
            self.assertIn(token, section, token)
        # Pillars/body preserved: the drift note must not weaken or delete
        # the normative architecture sections.
        for token in (
            "## 🎯 Visi: PayU sebagai Payment Gateway",
            "## 🔑 Gap Kritis yang HARUS Diisi untuk Gateway Role",
            "## 🟢 Arsitektur yang Sudah Tepat",
            "## 🏗️ Target Integration Architecture",
            "## 📋 Roadmap Integrasi",
            "## ⚠️ Deferred Chaos Gaps — Single Shared Cluster (2026-12-18)",
            "## 🚀 3scale API Management — Deployment Workflow",
        ):
            self.assertIn(token, text, token)
        # Premise guards: roadmap gates and manifests named by the section
        # exist, and the "no Rollout manifests" claim still holds statically.
        todos = (REPO_ROOT / "docs" / "roadmap" / "TODOS.md").read_text(encoding="utf-8")
        self.assertIn("DEPLOY-ENV-001", todos)
        self.assertIn("DEPLOY-010", todos)
        three_scale = (REPO_ROOT / "infrastructure" / "platform" / "api-management"
                       / "3scale")
        self.assertTrue((three_scale / "apimanager.yaml").is_file(),
                        "3scale APIManager manifest missing")
        self.assertIn("kind: APIManager",
                      (three_scale / "apimanager.yaml").read_text(encoding="utf-8"))
        self.assertTrue((REPO_ROOT / "infrastructure" / "platform" / "mesh").is_dir())
        self.assertTrue((REPO_ROOT / "infrastructure" / "platform" / "chaos"
                         / "litmus-chaos-engines.yaml").is_file())
        manager = REPO_ROOT / "infrastructure/platform/cicd/argocd/bootstrap/rollout-manager.yaml"
        self.assertTrue(manager.is_file())
        self.assertIn("kind: RolloutManager", manager.read_text(encoding="utf-8"))
        patches = REPO_ROOT / "infrastructure/workloads/overlays/payu-prod/rollout-patches"
        self.assertEqual(31, len(list(patches.glob("*.yaml"))))
        self.assertIn(
            "payu-rollout-health",
            (REPO_ROOT / "infrastructure/workloads/overlays/payu-prod/rollout-analysis-template.yaml").read_text(
                encoding="utf-8"
            ),
        )


if __name__ == "__main__":
    unittest.main()
