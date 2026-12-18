"""Static contract for script entrypoints after the scripts/<group>/ refactor."""

import json
import re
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

    def test_backend_readmes_do_not_mark_live_services_planned(self):
        for name in ("backoffice-service", "investment-service", "partner-service"):
            base = REPO_ROOT / "backend" / name
            self.assertTrue((base / "pom.xml").is_file(), name)
            self.assertTrue((base / "Containerfile").is_file(), name)
            self.assertTrue(any((base / "src" / "main").rglob("*.java")), name)
            readme = (base / "README.md").read_text(encoding="utf-8")
            self.assertNotIn("Planned", readme, name)
            self.assertIn("Implemented", readme, name)

    def test_backend_markdown_docs_do_not_reference_missing_mvnw(self):
        self.assertFalse(list((REPO_ROOT / "backend").rglob("mvnw")))
        markdowns = [p for p in (REPO_ROOT / "backend").rglob("*.md") if "target" not in p.parts]
        self.assertGreaterEqual(len(markdowns), 20)
        for path in markdowns:
            text = path.read_text(encoding="utf-8")
            self.assertNotIn("./mvnw", text, str(path.relative_to(REPO_ROOT)))

    def test_backend_sources_and_configs_do_not_reference_missing_mvnw(self):
        self.assertFalse(list((REPO_ROOT / "backend").rglob("mvnw")))
        checked = 0
        for path in (REPO_ROOT / "backend").rglob("*"):
            if not path.is_file() or "target" in path.parts or path.suffix not in (".java", ".properties", ".yml", ".yaml"):
                continue
            checked += 1
            text = path.read_text(encoding="utf-8", errors="ignore")
            self.assertNotIn("./mvnw", text, str(path.relative_to(REPO_ROOT)))
        self.assertGreater(checked, 50)

    def test_root_readme_backstage_and_catalog_comment_match_boot41(self):
        readme = (REPO_ROOT / "README.md").read_text(encoding="utf-8")
        self.assertNotIn("Spring Boot 3.4", readme)
        self.assertIn("Spring Boot 4.1", readme)
        self.assertIn("Quarkus 3.33", readme)
        backstage = (REPO_ROOT / "infrastructure" / "platform" / "devportal" / "backstage" / "app-config.yaml").read_text(encoding="utf-8")
        self.assertNotIn("Spring Boot 3.4", backstage)
        self.assertIn("Spring Boot 4.1", backstage)
        controller = (REPO_ROOT / "backend" / "product-catalog-service" / "src" / "main" / "java" / "id" / "payu" / "productcatalog" / "adapter" / "web" / "publics" / "PublicProductController.java").read_text(encoding="utf-8")
        self.assertNotIn("Spring Boot 3.4", controller)
        self.assertIn("Spring Boot 4.1", controller)

    def test_product_doc_and_templates_use_java25(self):
        product = (REPO_ROOT / "PRODUCT.md").read_text(encoding="utf-8")
        self.assertNotIn("Java 21", product)
        self.assertIn("Java 25", product)
        self.assertIn("Spring Boot 4.1", product)
        self.assertIn("Quarkus 3.33", product)
        for rel in (
            ".agents/resources/templates/payu-microservice-template/skeleton/Containerfile",
            ".agents/resources/templates/payu-service-template/Containerfile.runtime",
        ):
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertIn("openjdk-25", text, rel)
            self.assertNotIn("openjdk-21", text, rel)

    def test_tekton_maven_tasks_default_to_java25(self):
        for rel in (
            "infrastructure/platform/cicd/tekton/tasks/maven-task.yaml",
            "infrastructure/platform/cicd/tekton/catalog/maven-task.yaml",
            "infrastructure/platform/cicd/tekton/tasks/maven-java21-task.yaml",
            "infrastructure/platform/cicd/tekton/catalog/maven-java21-task.yaml",
        ):
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertIn("openjdk-25", text, rel)
            self.assertNotIn("openjdk-21", text, rel)

    def test_disaster_recovery_service_inventory_matches_catalog(self):
        catalog = (REPO_ROOT / "docs" / "architecture" / "SERVICE_CATALOG.md").read_text(encoding="utf-8")
        sections = re.findall(r"^### ([a-z0-9-]+)$", catalog, re.M)
        services = [s for s in sections if s.endswith("-service") or s == "loan-origination-process"]
        simulators = [s for s in sections if s.endswith("-simulator")]
        self.assertEqual(len(services), 24)
        self.assertEqual(len(simulators), 5)
        dr = (REPO_ROOT / "docs" / "operations" / "DISASTER_RECOVERY.md").read_text(encoding="utf-8")
        self.assertIn("24 microservices + 5 simulators", dr)
        self.assertNotIn("22 microservices", dr)

    def test_active_guides_and_prd_match_java25_boot4_and_mvn(self):
        self.assertIn("<java.version>25</java.version>", (REPO_ROOT / "backend" / "pom.xml").read_text(encoding="utf-8"))
        self.assertIn("<version>4.1.0</version>", (REPO_ROOT / "backend" / "pom.xml").read_text(encoding="utf-8"))
        self.assertIn("<version>3.33.3</version>", (REPO_ROOT / "backend" / "gateway-service" / "pom.xml").read_text(encoding="utf-8"))
        container = (REPO_ROOT / "backend" / "account-service" / "Containerfile").read_text(encoding="utf-8")
        self.assertIn("ubi9/openjdk-25-runtime:1.24-3", container)
        tdd = (REPO_ROOT / "docs" / "guides" / "TDD_QUICK_REFERENCE.md").read_text(encoding="utf-8")
        self.assertNotIn("./mvnw", tdd)
        self.assertIn("mvn test", tdd)
        dr = (REPO_ROOT / "docs" / "operations" / "DISASTER_RECOVERY.md").read_text(encoding="utf-8")
        self.assertNotIn("Spring Boot 3.4", dr)
        self.assertNotIn("Quarkus 3.x", dr)
        self.assertIn("Spring Boot 4.1", dr)
        self.assertIn("Quarkus 3.33", dr)
        prd = (REPO_ROOT / "docs" / "product" / "PRD.md").read_text(encoding="utf-8")
        self.assertNotIn("Spring Boot 3.4", prd)
        self.assertNotIn("Java Quarkus 3.x", prd)
        self.assertIn("Java Spring Boot 4.1", prd)
        self.assertIn("Java Quarkus 3.33", prd)
        strategy = (REPO_ROOT / "docs" / "guides" / "JAVA_CONTAINER_STRATEGY.md").read_text(encoding="utf-8")
        for stale in ("openjdk-21", "eclipse-temurin-21", "java-version: '21'", "GitHub Actions", "GitLab CI", "tekton.dev/v1beta1"):
            self.assertNotIn(stale, strategy)
        self.assertIn("ubi9/openjdk-25-runtime:1.24-3", strategy)
        self.assertIn("tekton.dev/v1", strategy)
        self.assertIn("maven-java25", strategy)
        sprint = (REPO_ROOT / "docs" / "security" / "2026-07-01-blockers-sprint-plan.md").read_text(encoding="utf-8")
        self.assertNotIn("Java 21", sprint)
        self.assertIn("Java 25", sprint)

    def test_setup_scripts_and_web_readme_match_java25_node24(self):
        self.assertIn("<java.version>25</java.version>", (REPO_ROOT / "backend" / "pom.xml").read_text(encoding="utf-8"))
        self.assertIn(">=24.0.0", (REPO_ROOT / "frontend" / "web-app" / "package.json").read_text(encoding="utf-8"))
        setup = (REPO_ROOT / "scripts" / "setup" / "setup.sh").read_text(encoding="utf-8")
        self.assertIn('JAVA_VERSION="25"', setup)
        self.assertIn('NODE_VERSION="24"', setup)
        self.assertNotIn("Node.js 20+", setup)
        for stale in ("Java 21", "temurin-21", "java-21", "temurin@21"):
            self.assertNotIn(stale, setup)
        verify = (REPO_ROOT / "scripts" / "setup" / "verify-env.sh").read_text(encoding="utf-8")
        self.assertIn('"java:25:Java 25"', verify)
        self.assertIn('"node:24:Node.js 24+"', verify)
        readme = (REPO_ROOT / "frontend" / "web-app" / "README.md").read_text(encoding="utf-8")
        self.assertIn("**Node.js** 24+", readme)
        self.assertNotIn("**Node.js** 22+", readme)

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

    def test_scripts_have_no_workstation_paths_and_zap_requires_env(self):
        for path in (REPO_ROOT / "scripts").rglob("*"):
            if not path.is_file() or path.suffix.lower() not in {".sh", ".py", ".md"}:
                continue
            text = path.read_text(encoding="utf-8", errors="ignore")
            self.assertNotIn("/home/ubuntu", text, str(path.relative_to(REPO_ROOT)))

        rooted = (
            "scripts/podman/build-push-podman.sh",
            "scripts/security/audit-logger-verification.sh",
            "scripts/security/check-encryption-config.sh",
            "scripts/security/verify-pii-masking.sh",
            "scripts/testing/qa-test-runner.sh",
            "scripts/setup/verify_migrations.sh",
        )
        for rel in rooted:
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertIn('SCRIPT_DIR/../.." && pwd', text, rel)
            self.assertIn("REPO_ROOT", text, rel)
            self.assertTrue((REPO_ROOT / rel).is_file())

        build_push = (REPO_ROOT / "scripts/podman/build-push-podman.sh").read_text(encoding="utf-8")
        self.assertIn('BACKEND="$REPO_ROOT/backend"', build_push)
        self.assertIn('REGISTRY="${1:-localhost}"', build_push)
        self.assertNotIn("fajjjar", build_push)

        for rel in (
            "scripts/security/audit-logger-verification.sh",
            "scripts/security/check-encryption-config.sh",
            "scripts/security/verify-pii-masking.sh",
        ):
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertIn('BACKEND_DIR="$REPO_ROOT/backend"', text, rel)
        enc = (REPO_ROOT / "scripts/security/check-encryption-config.sh").read_text(encoding="utf-8")
        self.assertIn('INFRA_DIR="$REPO_ROOT/infrastructure"', enc)

        migrations = (REPO_ROOT / "scripts/setup/verify_migrations.sh").read_text(encoding="utf-8")
        self.assertIn('SERVICES_ROOT="$REPO_ROOT/backend"', migrations)
        self.assertIn('ls "$SERVICES_ROOT"', migrations)

        zap = (REPO_ROOT / "scripts/security/zap-scan-script.sh").read_text(encoding="utf-8")
        self.assertIn('TARGET_URL="${1:?', zap)
        self.assertIn("ZAP_API_KEY:?", zap)
        self.assertNotIn("fajjjar", zap)
        self.assertNotIn("payu-zap-dev-" + "key-change-in-prod", zap)

        for name in ("backend", "backend/shared", "infrastructure"):
            self.assertTrue((REPO_ROOT / name).is_dir(), name)

    def test_simulator_pact_scripts_portable_and_biller_docs_exist(self):
        for path in sorted((REPO_ROOT / "backend" / "simulators").glob("*/verify-pacts.sh")):
            text = path.read_text(encoding="utf-8")
            self.assertNotIn("/home/ubuntu", text, str(path.relative_to(REPO_ROOT)))
            self.assertIn('QRIS_PACT_DIR="$SCRIPT_DIR/../qris-simulator/src/test/resources/pacts"', text)
            self.assertIn('os.path.join(os.environ["QRIS_PACT_DIR"], "*.json")', text)
            self.assertNotIn("<<PY", text)  # quoted heredoc stays quoted
        readme = REPO_ROOT / "backend" / "simulators" / "biller-simulator" / "README.md"
        self.assertTrue(readme.is_file())
        readme_text = readme.read_text(encoding="utf-8")
        for token in ("/api/v1/biller/inquiry", "/api/v1/biller/pay", "/api/v1/biller/status/{referenceNumber}",
                      "/api/v1/biller/health", "X-Simulate", "X-Idempotency-Key", "mvn test"):
            self.assertIn(token, readme_text)
        self.assertNotIn("./mvnw", readme_text)
        catalog = (REPO_ROOT / "docs" / "architecture" / "SERVICE_CATALOG.md").read_text(encoding="utf-8")
        self.assertIn("[README.md](../../backend/simulators/biller-simulator/README.md)", catalog)
        linked = (REPO_ROOT / "docs" / "architecture" / "../../backend/simulators/biller-simulator/README.md").resolve()
        self.assertTrue(linked.is_file())

    def test_auth_service_readme_matches_pom_and_oidc_flow(self):
        base = REPO_ROOT / "backend" / "auth-service"
        readme = (base / "README.md").read_text(encoding="utf-8")
        pom = (base / "pom.xml").read_text(encoding="utf-8")
        parent = (REPO_ROOT / "backend" / "pom.xml").read_text(encoding="utf-8")
        dev = (base / "src" / "main" / "resources" / "application-dev.yml").read_text(encoding="utf-8")
        self.assertIn("<java.version>25</java.version>", pom)
        self.assertIn("<version>4.1.0</version>", parent)
        self.assertIn("server-url: ${KEYCLOAK_SERVER_URL:http://localhost:8099}", dev)
        self.assertIn("client-id: ${KEYCLOAK_CLIENT_ID:payu-backend}", dev)
        self.assertIn("Java 25", readme)
        self.assertIn("Spring Boot 4.1", readme)
        self.assertIn("Keycloak 26", readme)
        self.assertNotIn("Java 21", readme)
        self.assertNotIn("Password Credentials", readme)
        self.assertNotIn("./mvnw", readme)
        self.assertNotIn("localhost:8180", readme)
        self.assertIn("KEYCLOAK_SERVER_URL", readme)
        self.assertIn("/api/v1/auth/callback", readme)
        self.assertIn("mvn spring-boot:run", readme)

    def test_backend_readmes_match_java25_framework_and_existing_mvn(self):
        root = REPO_ROOT / "backend"
        self.assertFalse(list(root.rglob("mvnw")))
        self.assertIn("<version>4.1.0</version>", (root / "pom.xml").read_text(encoding="utf-8"))
        for name in ("billing-service", "partner-service", "promotion-service"):
            pom = (root / name / "pom.xml").read_text(encoding="utf-8")
            self.assertIn("spring-boot-starter-web", pom, name)
            self.assertNotIn("quarkus", pom.lower(), name)
        for name in ("gateway-service", "notification-service"):
            self.assertIn("<version>3.33.3</version>", (root / name / "pom.xml").read_text(encoding="utf-8"), name)
        for readme in sorted(root.glob("*/README.md")):
            text = readme.read_text(encoding="utf-8")
            for stale in ("Java 21", "./mvnw", "Spring Boot 3.4", "Quarkus 3.17"):
                self.assertNotIn(stale, text, f"{readme.relative_to(REPO_ROOT)}: {stale}")
        for name in ("billing-service", "partner-service", "promotion-service"):
            text = (root / name / "README.md").read_text(encoding="utf-8")
            self.assertIn("Spring Boot", text, name)
            self.assertNotIn("Quarkus", text, name)
        for name in ("gateway-service", "notification-service"):
            text = (root / name / "README.md").read_text(encoding="utf-8")
            self.assertIn("Quarkus", text, name)
            self.assertIn("3.33.x", text, name)
        archunit = (root / "shared" / "archunit-starter" / "README.md").read_text(encoding="utf-8")
        self.assertIn("Spring Boot 4.1+", archunit)

    def test_simulator_readmes_match_pom_ports_and_build_files(self):
        for name in ("bi-fast-simulator", "dukcapil-simulator", "qris-simulator", "va-simulator"):
            base = REPO_ROOT / "backend" / "simulators" / name
            readme = (base / "README.md").read_text(encoding="utf-8")
            pom = (base / "pom.xml").read_text(encoding="utf-8")
            app_path = base / "src" / "main" / "resources" / (
                "application.yaml" if (base / "src" / "main" / "resources" / "application.yaml").is_file()
                else "application.yml"
            )
            app = app_path.read_text(encoding="utf-8")
            self.assertIn("<release>25</release>", pom, name)
            self.assertIn("port: 8080", app, name)
            self.assertTrue((base / "Containerfile").is_file(), name)
            self.assertIn("Java 25+", readme, name)
            self.assertNotIn("Java 21+", readme, name)
            self.assertNotIn("./mvnw", readme, name)
            self.assertIn("mvn quarkus:dev", readme, name)
            self.assertIn("mvn test", readme, name)
            self.assertNotIn("localhost:809", readme, name)
            self.assertNotIn("-p 809", readme, name)
            self.assertIn("localhost:8080", readme, name)
            self.assertIn("-p 8080:8080", readme, name)
            self.assertIn("docker build -f Containerfile -t", readme, name)
            if name in ("dukcapil-simulator", "qris-simulator"):
                self.assertNotIn("/q/openapi", readme, name)
                self.assertIn("http://localhost:8080/openapi", readme, name)
            if name == "bi-fast-simulator":
                for token in ("/api/v1/status/{referenceNumber}",
                              "/api/v1/pacs002/{referenceNumber}"):
                    self.assertIn(token, readme)
                resource = list(base.rglob("BiFastResource.java"))[0].read_text(encoding="utf-8")
                self.assertIn('@Path("/status/{referenceNumber}")', resource)
                self.assertIn('@Path("/pacs002/{referenceNumber}")', resource)
                self.assertIn("/api/v1/status/{referenceNumber}", resource)
                self.assertIn("http://localhost:8003/api/v1/transactions/interbank/callback", readme)
                self.assertNotIn("/webhook/bifast", readme)
            if name == "qris-simulator":
                self.assertIn("https://merchant.example.com/webhooks/qris", readme)
                self.assertNotIn("/webhook/qris", readme)
            if name == "va-simulator":
                for token in ("/api/v1/va/inquiry", "/api/v1/va/pay", "/api/v1/va/register",
                              "/api/v1/va/{vaNumber}", "/api/v1/health",
                              "PAYU_CALLBACK_SIGNATURE_SECRET"):
                    self.assertIn(token, readme)
                self.assertIn("mvn test", readme)

    def test_simulator_port_docs_match_runtime_8080(self):
        stale = ("8090", "8091", "8092", "8093", "8085")
        index = (REPO_ROOT / "docs" / "INDEX.md").read_text(encoding="utf-8")
        sim_table = index[index.index("### External Service Simulators"):index.index("## Infrastructure")]
        self.assertEqual(5, sim_table.count("| 8080"))
        for port in stale:
            self.assertNotIn(port, sim_table)
        self.assertNotIn("not yet mapped in default compose", index)

        arch = (REPO_ROOT / "docs" / "architecture" / "ARCHITECTURE.md").read_text(encoding="utf-8")
        start = arch.index("## 13. External Service Simulators")
        end = arch.index("\n## ", start + 1)
        sim_arch = arch[start:end]
        self.assertEqual(5, sim_arch.count("(8080)"))
        for port in stale:
            self.assertNotIn(f"({port})", sim_arch)

        catalog = (REPO_ROOT / "docs" / "architecture" / "SERVICE_CATALOG.md").read_text(encoding="utf-8")
        self.assertIn("| **Port** | 8080 (container) |", catalog[catalog.index("### va-simulator"):])
        self.assertIn("[README.md](../../backend/simulators/va-simulator/README.md)", catalog)
        self.assertTrue((REPO_ROOT / "backend" / "simulators" / "va-simulator" / "README.md").is_file())

    def test_simulator_cluster_urls_and_runtime_containerfiles_use_8080(self):
        base_kyc = (REPO_ROOT / "infrastructure" / "workloads" / "base" / "kyc-service" / "deployment.yaml").read_text(encoding="utf-8")
        self.assertIn('value: "http://dukcapil-simulator:8080/api/v1"', base_kyc)
        self.assertNotIn("dukcapil-simulator:8091", base_kyc)

        kyc_readme = (REPO_ROOT / "backend" / "kyc-service" / "README.md").read_text(encoding="utf-8")
        self.assertIn("-e DUKCAPIL_URL=http://dukcapil-simulator:8080/api/v1", kyc_readme)
        self.assertNotIn("dukcapil-simulator:8091", kyc_readme)
        # Host-run kyc reaches compose host mapping 8091:8080 via localhost.
        self.assertIn("DUKCAPIL_URL=http://localhost:8091/api/v1", kyc_readme)

        sit_env = (REPO_ROOT / ".env.sit.example").read_text(encoding="utf-8")
        for service in ("bi-fast-simulator", "dukcapil-simulator", "qris-simulator"):
            self.assertIn(f"http://{service}.payu-sit.svc:8080", sit_env)
            self.assertNotIn(f"http://payu-{service}.payu-sit.svc", sit_env)

        tx_sit = (REPO_ROOT / "backend" / "transaction-service" / "src" / "main" / "resources" / "application-sit.yml").read_text(encoding="utf-8")
        for service in ("bi-fast-simulator", "qris-simulator"):
            self.assertIn(f"http://{service}.payu-sit.svc:8080", tx_sit)
            self.assertNotIn(f"http://payu-{service}.payu-sit.svc", tx_sit)

        for name in ("bi-fast-simulator", "qris-simulator"):
            runtime = (REPO_ROOT / "backend" / "simulators" / name / "Containerfile.runtime").read_text(encoding="utf-8")
            self.assertIn("ubi9/openjdk-25-runtime:1.24-3", runtime, name)
            self.assertIn("EXPOSE 8080", runtime, name)
            self.assertNotIn("openjdk-21-runtime", runtime, name)
            self.assertNotRegex(runtime, r"EXPOSE 809[0-9]", name)

    def test_runtime_containerfiles_use_java25_and_match_main_expose(self):
        pom = (REPO_ROOT / "backend" / "pom.xml").read_text(encoding="utf-8")
        self.assertIn("<java.version>25</java.version>", pom)
        self.assertIn("<release>25</release>", pom)
        def expose_lines(text):
            return [line.strip() for line in text.splitlines() if line.startswith("EXPOSE ")]
        runtimes = sorted(
            list((REPO_ROOT / "backend").rglob("Containerfile.runtime"))
            + list((REPO_ROOT / "backend").rglob("Dockerfile.runtime"))
        )
        self.assertGreaterEqual(len(runtimes), 9)
        for runtime_path in runtimes:
            rel = runtime_path.relative_to(REPO_ROOT)
            runtime = runtime_path.read_text(encoding="utf-8")
            self.assertIn("ubi9/openjdk-25-runtime:1.24-3", runtime, str(rel))
            self.assertNotIn("openjdk-21-runtime", runtime, str(rel))
            main = runtime_path.with_name("Containerfile")
            self.assertTrue(main.is_file(), str(rel))
            main_text = main.read_text(encoding="utf-8")
            self.assertTrue(expose_lines(runtime), str(rel))
            self.assertEqual(expose_lines(main_text), expose_lines(runtime), str(rel))

    def test_active_code_has_no_hardcoded_host_workspace_paths(self):
        files = []
        for suffix in ("*.py", "*.java"):
            files.extend((REPO_ROOT / "backend").rglob(suffix))
        active = [p for p in files if "/tests/" in p.as_posix() or "/src/test/" in p.as_posix()]
        active += [
            REPO_ROOT / "frontend" / "web-app" / "e2e" / "run-tests.sh",
            REPO_ROOT / "frontend" / "web-app" / "e2e" / "fix-all-tests.sh",
            REPO_ROOT / ".agents" / "skills" / "web-artifacts-builder" / "scripts" / "init-artifact.sh",
        ]
        self.assertGreater(len(active), 20)
        for path in active:
            self.assertTrue(path.is_file(), str(path))
            self.assertNotIn("/home/ubuntu/", path.read_text(encoding="utf-8"), str(path))
        for service in ("kyc-service", "analytics-service"):
            pyproject = (REPO_ROOT / "backend" / service / "pyproject.toml").read_text(encoding="utf-8")
            self.assertIn('pythonpath = ["src"]', pyproject, service)

    def test_architecture_simulator_endpoints_match_resources(self):
        arch = (REPO_ROOT / "docs" / "architecture" / "ARCHITECTURE.md").read_text(encoding="utf-8")
        start = arch.index("## 13. External Service Simulators")
        section = arch[start:arch.index("\n## 14.", start)]
        subsections = {}
        for idx, name in enumerate(("1 BI-FAST", "2 Dukcapil", "3 QRIS", "4 Biller", "5 VA")):
            marker = f"### 13.{name}"
            begin = section.index(marker)
            end = section.find("### 13.", begin + 1)
            subsections[name] = section[begin:end if end != -1 else len(section)]

        expected = {
            "1 BI-FAST": ("/api/v1/inquiry", "/api/v1/transfer", "/api/v1/status/{referenceNumber}",
                          "/api/v1/pacs002/{referenceNumber}", "/api/v1/health"),
            "2 Dukcapil": ("/api/v1/verify", "/api/v1/match-photo", "/api/v1/nik/{nik}", "/api/v1/health"),
            "3 QRIS": ("/api/v1/generate", "/api/v1/pay", "/api/v1/status/{qrId}", "/api/v1/health"),
            "4 Biller": ("/api/v1/biller/inquiry", "/api/v1/biller/pay",
                         "/api/v1/biller/status/{referenceNumber}", "/api/v1/biller/health"),
            "5 VA": ("/api/v1/va/register", "/api/v1/va/inquiry", "/api/v1/va/pay",
                     "/api/v1/va/{vaNumber}", "/api/v1/health"),
        }
        for key, paths in expected.items():
            for path in paths:
                self.assertIn(path, subsections[key], key)
        for forbidden in ("/webhook/callback",):
            self.assertNotIn(forbidden, subsections["1 BI-FAST"])
            self.assertNotIn(forbidden, subsections["3 QRIS"])
        self.assertNotIn("/api/v1/billers/", subsections["4 Biller"])
        for forbidden in ("/api/v1/generate", "/api/v1/payment", "/api/v1/status/"):
            self.assertNotIn(forbidden, subsections["5 VA"])

        sources = {
            "bi-fast-simulator": "BiFastResource.java",
            "dukcapil-simulator": "DukcapilResource.java",
            "qris-simulator": "QrisResource.java",
            "biller-simulator": "BillerResource.java",
            "va-simulator": "VaSimulatorResource.java",
        }
        health_paths = {
            "bi-fast-simulator": "/api/v1/health",
            "dukcapil-simulator": "/api/v1/health",
            "qris-simulator": "/api/v1/health",
            "biller-simulator": "/api/v1/biller/health",
            "va-simulator": "/api/v1/health",
        }
        for service, filename in sources.items():
            src = list((REPO_ROOT / "backend" / "simulators" / service).rglob(filename))
            self.assertEqual(1, len(src), service)
            text = src[0].read_text(encoding="utf-8")
            self.assertIn('@Path("/health")', text, service)
            self.assertIn(health_paths[service], text[:text.index("@Path(")], service)

    def test_features_simulator_endpoints_match_resources(self):
        features = (REPO_ROOT / "docs" / "product" / "FEATURES.md").read_text(encoding="utf-8")
        section = features[features.index("## External Service Simulators"):features.index("*Last updated:")]
        for path in ("/sandbox/inquiry", "/sandbox/transfer", "/sandbox/scenarios", "/sandbox/test-accounts"):
            self.assertIn(path, section)
        for path in ("POST /api/v1/generate", "POST /api/v1/pay",
                     "POST /sandbox/generate", "POST /sandbox/pay",
                     "/sandbox/scenarios", "/sandbox/test-merchants"):
            self.assertIn(path, section)
        for stale in ("/api/v1/qris/", "/api/v1/sandbox"):
            self.assertNotIn(stale, section)

        biofast = list((REPO_ROOT / "backend" / "simulators" / "bi-fast-simulator").rglob("SandboxController.java"))
        qris = list((REPO_ROOT / "backend" / "simulators" / "qris-simulator").rglob("QrisResource.java"))
        qris_sandbox = list((REPO_ROOT / "backend" / "simulators" / "qris-simulator").rglob("SandboxController.java"))
        self.assertEqual(1, len(biofast))
        self.assertEqual(1, len(qris))
        self.assertEqual(1, len(qris_sandbox))
        self.assertIn('@Path("/sandbox")', biofast[0].read_text(encoding="utf-8"))
        qris_text = qris[0].read_text(encoding="utf-8")
        self.assertIn('@Path("/api/v1")', qris_text)
        self.assertIn('@Path("/generate")', qris_text)
        self.assertIn('@Path("/pay")', qris_text)
        self.assertIn('@Path("/sandbox")', qris_sandbox[0].read_text(encoding="utf-8"))

    def test_features_api_portal_sandbox_endpoints_match_resource(self):
        features = (REPO_ROOT / "docs" / "product" / "FEATURES.md").read_text(encoding="utf-8")
        row = next(line for line in features.splitlines() if line.startswith("| AP3 |"))
        for token in ("/api/v1/sandbox", "/payments", "/payments/{paymentReferenceNo}",
                      "/payments/{paymentReferenceNo}/refund", "/data",
                      "/mock-data/examples", "/stats"):
            self.assertIn(token, row)
        self.assertNotIn("{ref}", row)
        resource = (REPO_ROOT / "backend" / "api-portal-service" / "src" / "main" / "java"
                    / "id" / "payu" / "portal" / "adapter" / "web" / "SandboxResource.java").read_text(encoding="utf-8")
        for path in ('@Path("/api/v1/sandbox")', '@Path("/payments/{paymentReferenceNo}")',
                     '@Path("/payments/{paymentReferenceNo}/refund")', '@Path("/data")'):
            self.assertIn(path, resource)

    def test_zap_automation_uses_keycloak_oauth2_not_removed_login(self):
        import yaml
        auth_controller = (REPO_ROOT / "backend" / "auth-service" / "src" / "main" / "java" / "id" / "payu" / "auth" / "adapter" / "web" / "AuthController.java").read_text(encoding="utf-8")
        self.assertNotIn('@PostMapping("/login")', auth_controller)
        self.assertIn('@PostMapping("/callback")', auth_controller)
        config_path = REPO_ROOT / "tests" / "security" / "zap-automation.yaml"
        config = yaml.safe_load(config_path.read_text(encoding="utf-8"))
        context = config["env"]["contexts"][0]
        authentication = context["authentication"]
        self.assertEqual(authentication["method"], "oauth2")
        params = authentication["parameters"]
        self.assertEqual(params["grantType"], "password")
        self.assertIn("/realms/payu/protocol/openid-connect/token", params["tokenEndpoint"])
        self.assertNotIn("loginRequestUrl", params)
        self.assertNotIn("loginRequestBody", params)
        session = context["sessionManagement"]
        self.assertEqual(session["method"], "headers")
        self.assertIn("Authorization", session["parameters"])
        raw = config_path.read_text(encoding="utf-8")
        self.assertNotIn("/api/v1/auth/login", raw)

    def test_pci_audit_has_current_service_inventory_errata(self):
        catalog = (REPO_ROOT / "docs" / "architecture" / "SERVICE_CATALOG.md").read_text(encoding="utf-8")
        stacks = {}
        for match in re.finditer(r"^### ([a-z0-9-]+)\n(.*?)(?=^### |\Z)", catalog, re.M | re.S):
            name, body = match.group(1), match.group(2)
            if name.endswith(("-service", "loan-origination-process")):
                tech = re.search(r"Technology\*\* \| ([^|]+)", body)
                stacks[name] = tech.group(1).strip() if tech else ""
        spring = sum("Spring Boot" in v for v in stacks.values())
        quarkus = sum("Quarkus" in v for v in stacks.values())
        python = sum("Python" in v for v in stacks.values())
        self.assertEqual((spring, quarkus, python), (19, 3, 2))
        valid_simulators = [
            n for n in re.findall(r"^### ([a-z0-9-]+)$", catalog, re.M) if n.endswith("-simulator")
        ]
        self.assertEqual(len(valid_simulators), 5)
        pci = (REPO_ROOT / "docs" / "security" / "PCI-DSS-UU-PDP-AUDIT-REPORT.md").read_text(encoding="utf-8")
        marker = "## Errata 2026-12-18"
        self.assertIn(marker, pci)
        body, errata = pci.split(marker, 1)
        self.assertIn("22 microservices", body)
        self.assertIn("16 Spring Boot, 3 Quarkus, 2 Python, 1 Next.js frontend", body)
        self.assertIn("24 microservices + 5 simulators", errata)
        self.assertIn("19 Spring Boot", errata)
        self.assertIn("3 Quarkus", errata)
        self.assertIn("2 Python", errata)

    def test_ojk_audit_has_dated_stack_errata(self):
        self.assertIn("<java.version>25</java.version>", (REPO_ROOT / "backend" / "pom.xml").read_text(encoding="utf-8"))
        self.assertIn("<version>4.1.0</version>", (REPO_ROOT / "backend" / "pom.xml").read_text(encoding="utf-8"))
        self.assertIn("<version>3.33.3</version>", (REPO_ROOT / "backend" / "gateway-service" / "pom.xml").read_text(encoding="utf-8"))
        self.assertIn("<keycloak.version>26.0.12</keycloak.version>", (REPO_ROOT / "backend" / "auth-service" / "pom.xml").read_text(encoding="utf-8"))
        text = (REPO_ROOT / "docs" / "compliance" / "OJK_BI_REGULATORY_AUDIT.md").read_text(encoding="utf-8")
        self.assertIn("Java 21, Spring Boot 3.4.x", text)
        marker = "## Errata 2026-12-18"
        self.assertIn(marker, text)
        errata = text.split(marker, 1)[1]
        self.assertIn("Java 25", errata)
        self.assertIn("Spring Boot 4.1.0", errata)
        self.assertIn("Quarkus 3.33.x", errata)
        self.assertIn("Keycloak 26", errata)

    def test_billing_service_docs_match_spring_boot_pom(self):
        pom = (REPO_ROOT / "backend" / "billing-service" / "pom.xml").read_text(encoding="utf-8")
        self.assertIn("spring-boot-starter-web", pom)
        self.assertNotIn("quarkus", pom.lower())
        catalog = (REPO_ROOT / "docs" / "architecture" / "SERVICE_CATALOG.md").read_text(encoding="utf-8")
        section = catalog.split("### billing-service", 1)[1].split("### notification-service", 1)[0]
        self.assertIn("Spring Boot 4.1", section)
        self.assertNotIn("Quarkus", section)
        status = (REPO_ROOT / "backend" / "billing-service" / "TEST_STATUS.md").read_text(encoding="utf-8")
        self.assertIn("Spring Boot 4.1.0", status)
        self.assertNotIn("Quarkus", status)

    def test_service_catalog_key_apis_match_controllers(self):
        catalog = (REPO_ROOT / "docs" / "architecture" / "SERVICE_CATALOG.md").read_text(encoding="utf-8")
        required = {
            "account-service": ("POST /api/v1/accounts/register", "GET /api/v1/accounts/lookup",
                                "POST /api/v1/accounts/verify-nik"),
            "auth-service": ("POST /api/v1/auth/callback", "POST /api/v1/auth/logout",
                             "POST /api/v1/auth/refresh"),
            "transaction-service": ("POST /api/v1/transactions/transfer",
                                    "GET /api/v1/transactions/{transactionId}",
                                    "POST /api/v1/transactions/qris/pay"),
            "wallet-service": ("GET /api/v1/wallets/{accountId}/balance",
                               "POST /api/v1/wallets/{accountId}/reserve",
                               "POST /api/v1/wallets/reservations/{reservationId}/commit"),
        }
        for service, paths in required.items():
            section = catalog[catalog.index(f"### {service}"):]
            section = section[:section.find("\n---")]
            for path in paths:
                self.assertIn(path, section, service)
        for stale in ("POST /api/v1/auth/login", "POST /api/v1/transfers",
                      "POST /api/v1/payments/qris", "/api/v1/wallet/balance",
                      "/api/v1/accounts/{id}/pockets"):
            self.assertNotIn(stale, catalog)

        annotations = {
            "account-service": ("OnboardingController.java", '@PostMapping("/register")'),
            "auth-service": ("AuthController.java", '@PostMapping("/callback")'),
            "transaction-service": ("TransactionController.java", '@PostMapping("/qris/pay")'),
            "wallet-service": ("WalletController.java", '@PostMapping("/{accountId}/reserve")'),
        }
        for service, (filename, annotation) in annotations.items():
            files = list((REPO_ROOT / "backend" / service / "src" / "main").rglob(filename))
            self.assertEqual(1, len(files), service)
            self.assertIn(annotation, files[0].read_text(encoding="utf-8"), service)

    def test_service_catalog_ports_match_containerfile_expose(self):
        catalog = (REPO_ROOT / "docs" / "architecture" / "SERVICE_CATALOG.md").read_text(encoding="utf-8")
        checked = 0
        for match in re.finditer(r"^### ([^\n]+)\n(.*?)(?=^### |\Z)", catalog, re.M | re.S):
            name, body = match.group(1).strip(), match.group(2)
            port_match = re.search(r"^\| \*\*Port\*\* \| ([0-9]+) \(container\) \|", body, re.M)
            if not port_match:
                continue
            candidates = [REPO_ROOT / "backend" / name / "Containerfile",
                          REPO_ROOT / "backend" / "simulators" / name / "Containerfile"]
            containerfile = next((p for p in candidates if p.is_file()), None)
            if containerfile is None:
                continue
            expose = re.search(r"^EXPOSE\s+(\d+)", containerfile.read_text(encoding="utf-8"), re.M)
            self.assertIsNotNone(expose, name)
            self.assertEqual(expose.group(1), port_match.group(1), name)
            checked += 1
        self.assertGreaterEqual(checked, 20)

    def test_simulator_seed_docs_match_initializers(self):
        checks = {
            "bi-fast-simulator": ("TEST BLOCKED", "TEST TIMEOUT"),
            "dukcapil-simulator": ("INVALID NIK TEST", "3201234567890007", "DECEASED PERSON"),
            "qris-simulator": ("MCH998", "Test Suspended Merchant"),
            "biller-simulator": ("TELKOMSEL PREPAID", "XL PREPAID", "INDOSAT PREPAID",
                                  "GOPAY USER", "OVO USER", "DANA USER", "LINKAJA USER"),
        }
        for service, tokens in checks.items():
            readme = (REPO_ROOT / "backend" / "simulators" / service / "README.md").read_text(encoding="utf-8")
            source = next((REPO_ROOT / "backend" / "simulators" / service).rglob("DataInitializer.java")).read_text(encoding="utf-8")
            for token in tokens:
                self.assertIn(token, readme, f"{service}: README missing {token}")
                if token not in ("3201234567890007", "MCH998"):
                    self.assertIn(token, source, f"{service}: initializer missing {token}")
        arch = (REPO_ROOT / "docs" / "architecture" / "ARCHITECTURE.md").read_text(encoding="utf-8")
        for token in ("TEST BLOCKED", "TEST TIMEOUT", "INVALID NIK TEST", "DECEASED PERSON"):
            self.assertIn(token, arch)

    def test_blackbox_tests_use_keycloak_token_helper_not_removed_login(self):
        folder = REPO_ROOT / "tests" / "e2e_blackbox"
        for path in sorted(folder.glob("*.py")):
            for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
                if line.lstrip().startswith("#"):
                    continue
                self.assertNotIn("/api/v1/auth/login", line,
                                 f"{path.relative_to(REPO_ROOT)}:{number}")
        client = (folder / "client.py").read_text(encoding="utf-8")
        self.assertIn("def login_keycloak", client)
        self.assertIn("protocol/openid-connect/token", client)
        self.assertIn("id_token", client)
        self.assertIn('os.getenv("E2E_KEYCLOAK_CLIENT_ID", "admin-cli")', client)
        self.assertNotIn('os.getenv("KEYCLOAK_CLIENT_ID"', client)
        self.assertIn('"openid profile email"', client)
        conftest = (folder / "conftest.py").read_text(encoding="utf-8")
        self.assertIn("api.login_keycloak(", conftest)
        for name in ("test_lending_flow.py", "test_partner_flow.py"):
            self.assertIn("api.login_keycloak(", (folder / name).read_text(encoding="utf-8"))

    def test_k6_baseline_uses_keycloak_protocol_endpoint(self):
        folder = REPO_ROOT / "tests" / "performance" / "k6-baseline"
        for path in sorted(folder.rglob("*.js")):
            for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
                stripped = line.strip()
                if stripped.startswith("//") or stripped.startswith("*"):
                    continue
                self.assertNotIn("/api/v1/auth/login", line,
                                 f"{path.relative_to(REPO_ROOT)}:{number}")
        helper = (folder / "lib" / "auth-helper.js").read_text(encoding="utf-8")
        self.assertIn("protocol/openid-connect/token", helper)
        self.assertIn("id_token", helper)
        self.assertNotIn("/api/v1/auth/verify-mfa", helper)
        local = (folder / "local-crud-e2e.js").read_text(encoding="utf-8")
        self.assertIn("protocol/openid-connect/token", local)
        self.assertIn("id_token", local)
        runner = (folder / "unified-baseline-runner.js").read_text(encoding="utf-8")
        self.assertNotIn("require(", runner)
        self.assertIn("import { BASELINE_THRESHOLDS, BASELINE_STAGES } from './config/baseline-config.js';", runner)
        runbook = (REPO_ROOT / "tests" / "performance" / "k6" / "RUNBOOK.md").read_text(encoding="utf-8")
        self.assertNotIn("authenticate through the gateway (`/api/v1/auth/login`)", runbook)
        self.assertIn("protocol/openid-connect/token", runbook)
        short_script = (REPO_ROOT / "tests" / "performance" / "k6" / "crud-load-test-short.js").read_text(encoding="utf-8")
        self.assertNotIn("Session validation via /api/v1/auth/login", short_script)
        self.assertIn("Session validation via Keycloak OIDC token", short_script)

    def test_k6_baseline_spring_services_health_uses_public_health(self):
        scripts = {
            "billing-service": "financial-services/billing-service-crud.js",
            "fx-service": "financial-services/fx-service-crud.js",
            "investment-service": "financial-services/investment-service-crud.js",
            "lending-service": "financial-services/lending-service-crud.js",
            "statement-service": "financial-services/statement-service-crud.js",
            "backoffice-service": "supporting-services/backoffice-service-crud.js",
            "cms-service": "supporting-services/cms-service-crud.js",
            "compliance-service": "supporting-services/compliance-service-crud.js",
            "partner-service": "supporting-services/partner-service-crud.js",
            "promotion-service": "supporting-services/promotion-service-crud.js",
            "support-service": "supporting-services/support-service-crud.js",
        }
        for service, rel in scripts.items():
            controller = next((REPO_ROOT / "backend" / service).rglob("HealthController.java")).read_text(encoding="utf-8")
            self.assertIn('@GetMapping("/public/health")', controller, service)
            script = (REPO_ROOT / "tests" / "performance" / "k6-baseline" / rel).read_text(encoding="utf-8")
            self.assertIn("}/public/health", script, rel)
            self.assertNotIn("}/health", script, rel)

    def test_k6_baseline_account_crud_uses_live_endpoints(self):
        onboarding = (REPO_ROOT / "backend" / "account-service" / "src" / "main" / "java" / "id" / "payu" / "account" / "adapter" / "web" / "OnboardingController.java").read_text(encoding="utf-8")
        health = (REPO_ROOT / "backend" / "account-service" / "src" / "main" / "java" / "id" / "payu" / "account" / "adapter" / "web" / "HealthController.java").read_text(encoding="utf-8")
        self.assertIn('@PostMapping("/register")', onboarding)
        self.assertIn('@GetMapping("/public/health")', health)
        script = (REPO_ROOT / "tests" / "performance" / "k6-baseline" / "core-services" / "account-service-crud.js").read_text(encoding="utf-8")
        self.assertIn("${SERVICE_ENDPOINTS.account}/register", script)
        self.assertIn("${SERVICE_ENDPOINTS.account}/public/health", script)
        for stale in ("account}/profile", "account}/kyc", "account}/health", "generateKycData", "generateUpdateData"):
            self.assertNotIn(stale, script)

    def test_k6_baseline_wallet_crud_uses_live_endpoints(self):
        pocket = (REPO_ROOT / "backend" / "wallet-service" / "src" / "main" / "java" / "id" / "payu" / "wallet" / "adapter" / "web" / "PocketController.java").read_text(encoding="utf-8")
        health = (REPO_ROOT / "backend" / "wallet-service" / "src" / "main" / "java" / "id" / "payu" / "wallet" / "adapter" / "web" / "HealthController.java").read_text(encoding="utf-8")
        self.assertIn('@PostMapping("/{pocketId}/close")', pocket)
        self.assertIn('@GetMapping("/public/health")', health)
        self.assertNotIn("@PutMapping", pocket)
        script = (REPO_ROOT / "tests" / "performance" / "k6-baseline" / "core-services" / "wallet-service-crud.js").read_text(encoding="utf-8")
        self.assertIn("${SERVICE_ENDPOINTS.wallet}/pockets/${pocketId}/close", script)
        self.assertIn("${SERVICE_ENDPOINTS.wallet}/public/health", script)
        for stale in ("wallet}/balance", "updatePocketDuration", "generateUpdatePocketData", "wallet}/health"):
            self.assertNotIn(stale, script)

    def test_k6_baseline_transaction_crud_uses_live_endpoints(self):
        controller = (REPO_ROOT / "backend" / "transaction-service" / "src" / "main" / "java" / "id" / "payu" / "transaction" / "adapter" / "web" / "TransactionController.java").read_text(encoding="utf-8")
        health = (REPO_ROOT / "backend" / "transaction-service" / "src" / "main" / "java" / "id" / "payu" / "transaction" / "adapter" / "web" / "HealthController.java").read_text(encoding="utf-8")
        self.assertIn('@PostMapping("/transfer")', controller)
        self.assertIn('@GetMapping("/public/health")', health)
        script = (REPO_ROOT / "tests" / "performance" / "k6-baseline" / "core-services" / "transaction-service-crud.js").read_text(encoding="utf-8")
        self.assertIn("${SERVICE_ENDPOINTS.transaction}/transfer", script)
        self.assertIn("${SERVICE_ENDPOINTS.transaction}/public/health", script)
        for stale in ("auth}/verify", "/transfers", "/history", "/status", "/cancel"):
            self.assertNotIn(stale, script)

    def test_k6_baseline_auth_crud_uses_live_auth_endpoints(self):
        controller = (REPO_ROOT / "backend" / "auth-service" / "src" / "main" / "java" / "id" / "payu" / "auth" / "adapter" / "web" / "AuthController.java").read_text(encoding="utf-8")
        health = (REPO_ROOT / "backend" / "auth-service" / "src" / "main" / "java" / "id" / "payu" / "auth" / "adapter" / "web" / "HealthController.java").read_text(encoding="utf-8")
        self.assertIn('@GetMapping("/validate")', controller)
        self.assertIn('@GetMapping("/public/health")', health)
        self.assertNotIn('@GetMapping("/verify")', controller)
        self.assertNotIn('@GetMapping("/me")', controller)
        self.assertNotIn('@PostMapping("/password-reset")', controller)
        script = (REPO_ROOT / "tests" / "performance" / "k6-baseline" / "core-services" / "auth-service-crud.js").read_text(encoding="utf-8")
        self.assertIn("${SERVICE_ENDPOINTS.auth}/validate", script)
        self.assertIn("${SERVICE_ENDPOINTS.auth}/public/health", script)
        for stale in ("auth}/verify", "auth}/me", "auth}/password-reset", "auth}/health"):
            self.assertNotIn(stale, script)

    def test_k6_docs_reference_existing_runner_and_tekton_task(self):
        task_path = REPO_ROOT / "infrastructure" / "platform" / "cicd" / "tekton" / "tasks" / "k6-task.yaml"
        task = task_path.read_text(encoding="utf-8")
        self.assertIn("name: k6-load-test", task)
        for rel, expected_path in (
            ("tests/performance/k6-baseline/README.md", "tests/performance/k6-baseline/unified-baseline-runner.js"),
            ("tests/performance/k6/README.md", "tests/performance/k6/smoke-test.js"),
        ):
            readme = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertNotIn(".github/workflows", readme, rel)
            self.assertNotIn("run-all-baseline-tests.sh", readme, rel)
            self.assertIn("k6-load-test", readme, rel)
            self.assertIn("infrastructure/platform/cicd/tekton/tasks/k6-task.yaml", readme, rel)
            self.assertTrue((REPO_ROOT / expected_path).is_file(), expected_path)

    def test_active_scripts_do_not_call_removed_auth_login_endpoint(self):
        offenders = []
        for path in sorted((REPO_ROOT / "scripts").rglob("*.sh")):
            for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
                if line.lstrip().startswith("#"):
                    continue
                if "/api/v1/auth/login" in line:
                    offenders.append(f"{path.relative_to(REPO_ROOT)}:{number}")
        self.assertEqual([], offenders)
        for rel in ("scripts/crud-test.sh", "scripts/crud-full-test.sh"):
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertIn("/api/v1/auth/validate", text, rel)
        seed = (REPO_ROOT / "scripts" / "setup" / "seed-data.sh").read_text(encoding="utf-8")
        self.assertIn("realms/payu/protocol/openid-connect/token", seed)
        self.assertIn("clients?clientId=payu-backend", seed)

    def test_contract_reference_copies_match_backend_sources(self):
        backend_root = REPO_ROOT / "backend"
        backend_files = {}
        for path in sorted(backend_root.glob("*/src/test/resources/contracts/*.groovy")):
            service = path.relative_to(backend_root).parts[0]
            backend_files[(service, path.name)] = path
        mirror_root = REPO_ROOT / "tests" / "contract"
        mirror_files = {}
        for path in sorted(mirror_root.glob("*/*.groovy")):
            mirror_files[(path.parent.name, path.name)] = path
        self.assertGreaterEqual(len(backend_files), 10)
        self.assertEqual(sorted(mirror_files), sorted(backend_files))
        for key, backend_path in backend_files.items():
            self.assertEqual(
                mirror_files[key].read_text(encoding="utf-8"),
                backend_path.read_text(encoding="utf-8"),
                f"tests/contract mirror drifted from {backend_path.relative_to(REPO_ROOT)}",
            )
        auth_contract = mirror_files[("auth-service", "loginUser.groovy")].read_text(encoding="utf-8")
        self.assertIn('url "/api/v1/auth/callback"', auth_contract)
        self.assertNotIn("/api/v1/auth/login", auth_contract)
        readme = (mirror_root / "README.md").read_text(encoding="utf-8")
        self.assertIn("-Pcontract-test", readme)
        for (_, filename) in backend_files:
            self.assertIn(filename.removesuffix(".groovy"), readme)
        for ref in re.findall(r"\.github/workflows/[\w./-]+", readme):
            self.assertTrue((REPO_ROOT / ref).is_file(), f"tests/contract/README.md references missing {ref}")

    def test_web_app_readme_documents_oidc_code_flow(self):
        readme = (REPO_ROOT / "frontend" / "web-app" / "README.md").read_text(encoding="utf-8")
        self.assertNotIn("/api/v1/auth/login", readme)
        self.assertNotIn("mfa_token", readme)
        for route in ("authorize", "callback", "refresh", "logout"):
            self.assertIn(f"/api/auth/{route}", readme)
            self.assertTrue((REPO_ROOT / "frontend" / "web-app" / "src" / "app" / "api" / "auth" / route / "route.ts").is_file())

    def test_prd_launch_criteria_has_ci_errata_for_removed_workflows(self):
        self.assertFalse((REPO_ROOT / ".github" / "workflows").exists())
        self.assertTrue((REPO_ROOT / "infrastructure" / "platform" / "cicd" / "tekton" / "tasks" / "k6-task.yaml").is_file())
        text = (REPO_ROOT / "docs" / "roadmap" / "PRD_LAUNCH_CRITERIA.md").read_text(encoding="utf-8")
        marker = "## Errata 2026-12-18"
        self.assertIn(marker, text)
        errata = text.split(marker, 1)[1]
        self.assertIn("Tekton", errata)
        self.assertIn("single CI source", errata)
        self.assertIn("k6-load-test", errata)

    def test_performance_docs_match_module_layout_and_tekton_ci(self):
        root = REPO_ROOT / "tests" / "performance"
        self.assertTrue((root / "Containerfile").is_file())
        self.assertTrue((root / "run-performance-tests.sh").is_file())
        container = (root / "Containerfile").read_text(encoding="utf-8")
        self.assertIn("maven:3.9-eclipse-temurin-25", container)
        self.assertIn("eclipse-temurin:25-jre-alpine", container)
        self.assertNotIn("temurin:21", container)
        self.assertFalse((root / "build.gradle").exists())
        self.assertFalse((root / "docker-compose.yml").exists())
        task = (REPO_ROOT / "infrastructure" / "platform" / "cicd" / "tekton" / "tasks" / "maven-java21-task.yaml").read_text(encoding="utf-8")
        self.assertIn("name: maven-java25", task)
        for name in ("README.md", "QUICK_START.md", "IMPLEMENTATION_SUMMARY.md"):
            text = (root / name).read_text(encoding="utf-8")
            for stale in (
                "build.gradle", "./gradlew", "docker-compose", "Dockerfile",
                ".github/workflows", "GitLab CI", "GitHub Actions", "Java 21",
            ):
                self.assertNotIn(stale, text, f"{name}: {stale}")
            self.assertIn("Tekton", text, name)
        readme = (root / "README.md").read_text(encoding="utf-8")
        self.assertIn("Containerfile", readme)

    def test_web_app_readme_and_agent_skills_guide_current_versions(self):
        package = json.loads((REPO_ROOT / "frontend" / "web-app" / "package.json").read_text(encoding="utf-8"))
        next_version = package["dependencies"]["next"]
        react_version = package["dependencies"]["react"]
        readme = (REPO_ROOT / "frontend" / "web-app" / "README.md").read_text(encoding="utf-8")
        self.assertIn(f"Next.js {next_version}", readme)
        self.assertIn(f"React {react_version}", readme)
        self.assertNotIn("Next.js 15", readme)
        self.assertNotIn("Next.js 16.2.12", readme)
        guide = (REPO_ROOT / "docs" / "guides" / "AGENT_SKILLS_GUIDE.md").read_text(encoding="utf-8")
        self.assertNotIn("Spring Boot 3.4", guide)
        self.assertNotIn("Next.js 15", guide)
        self.assertIn("Spring Boot 4.1", guide)
        self.assertIn("Next.js 16+", guide)

    def test_web_app_readme_npm_scripts_exist(self):
        package = json.loads((REPO_ROOT / "frontend" / "web-app" / "package.json").read_text(encoding="utf-8"))
        scripts = set(package["scripts"])
        self.assertIn("dev", scripts)
        readme = (REPO_ROOT / "frontend" / "web-app" / "README.md").read_text(encoding="utf-8")
        referenced = set(re.findall(r"npm run ([a-zA-Z0-9:_-]+)", readme))
        self.assertTrue(referenced)
        self.assertEqual(sorted(referenced - scripts), [])
        self.assertNotIn("Jest", readme)
        self.assertIn("Vitest", readme)

    def test_service_catalog_readme_links_resolve_to_files(self):
        catalog = REPO_ROOT / "docs" / "architecture" / "SERVICE_CATALOG.md"
        text = catalog.read_text(encoding="utf-8")
        links = re.findall(r"\[README\.md\]\(([^)]+)\)", text)
        self.assertGreaterEqual(len(links), 20)
        for rel in links:
            target = (catalog.parent / rel).resolve()
            self.assertTrue(target.is_file(), f"SERVICE_CATALOG README.md link does not resolve to file: {rel}")

    def test_active_qa_and_archunit_docs_use_tekton_not_github_workflows(self):
        maven_task = REPO_ROOT / "infrastructure" / "platform" / "cicd" / "tekton" / "tasks" / "maven-java21-task.yaml"
        quality_gate = REPO_ROOT / "infrastructure" / "platform" / "cicd" / "tekton" / "quality-gates" / "quality-gate-pipeline.yaml"
        self.assertIn("name: maven-java25", maven_task.read_text(encoding="utf-8"))
        self.assertIn("jacoco:check", quality_gate.read_text(encoding="utf-8"))
        for rel in (
            "docs/qa/JACOCO_SETUP.md",
            "docs/qa/QA_STRATEGY.md",
            "backend/shared/archunit-starter/EXAMPLE_USAGE.md",
        ):
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertNotIn(".github/workflows", text, rel)
            self.assertIn("Tekton", text, rel)
            self.assertIn("infrastructure/platform/cicd/tekton/", text, rel)

    def test_validate_api_examples_point_at_existing_gateway_spec(self):
        script = (REPO_ROOT / "scripts" / "validation" / "validate-api.sh").read_text(encoding="utf-8")
        self.assertNotIn("account-api.yaml", script)
        self.assertIn("docs/openapi/gateway.json", script)
        self.assertIn("docs/openapi/*.json", script)
        self.assertIn('"gateway*.json"', script)
        self.assertTrue((REPO_ROOT / "docs" / "openapi" / "gateway.json").is_file())
        api_standards = (REPO_ROOT / "docs" / "api" / "API_STANDARDS.md").read_text(encoding="utf-8")
        self.assertNotIn("docs/openapi/account-api.yaml", api_standards)
        self.assertIn("docs/openapi/gateway.json", api_standards)

    def test_apply_cluster_infra_paths_exist(self):
        path = REPO_ROOT / "scripts" / "apply-cluster-infra.sh"
        self.assertTrue(path.is_file())
        text = path.read_text(encoding="utf-8")
        lines = [l.strip() for l in text.splitlines() if l.strip().startswith("oc apply")]
        self.assertGreaterEqual(len(lines), 14)
        for line in lines:
            match = re.search(r'oc apply -(f|k) "?([^"\s]+)"?', line)
            self.assertIsNotNone(match, line)
            kind, raw = match.group(1), match.group(2)
            target = raw.replace("$BASE_DIR", "infrastructure/platform")
            path_obj = REPO_ROOT / target
            if kind == "f":
                self.assertTrue(path_obj.is_file(), f"missing file: {target}")
            else:
                self.assertTrue((path_obj / "kustomization.yaml").is_file(), f"missing overlay: {target}")
        for rel in (
            "infrastructure/foundation/namespaces/overlays/shared",
            "infrastructure/workloads/overlays/payu-dev",
        ):
            self.assertIn(rel, text)
            self.assertTrue((REPO_ROOT / rel).exists(), rel)
        self.assertIn('$BASE_DIR/security/vault/vault-init-job.yaml', text)
        self.assertTrue((REPO_ROOT / "infrastructure/platform/security/vault/vault-init-job.yaml").is_file())
        self.assertNotIn("$BASE_DIR/security/vault-init-job.yaml", text)
        for stale in (
            "observability/loki.yaml",
            "observability/cluster-logging.yaml",
            "observability/cluster-observability.yaml",
            "$BASE_DIR/observability/netobserv-loki.yaml",
            "$BASE_DIR/observability/netobserv.yaml",
            "security/rhacs.yaml",
            "security/vault-init-job.yaml",
            "cicd/argocd/gitops.yaml",
            "devportal/rhdh.yaml",
            "overlays/dev",
        ):
            self.assertNotIn(stale, text)


if __name__ == "__main__":
    unittest.main()
