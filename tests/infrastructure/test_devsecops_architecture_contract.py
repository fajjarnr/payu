"""Executable contracts for the production DevSecOps architecture."""

from __future__ import annotations

import re
import subprocess
import unittest
from pathlib import Path

import yaml


REPO_ROOT = Path(__file__).resolve().parents[2]


def load_documents(path: Path) -> list[dict]:
    with path.open(encoding="utf-8") as stream:
        return load_documents_from_text(stream.read())


def load_documents_from_text(content: str) -> list[dict]:
    return [doc for doc in yaml.safe_load_all(content) if isinstance(doc, dict)]


class DevSecOpsArchitectureContractTest(unittest.TestCase):
    def render(self, relative_path: str) -> subprocess.CompletedProcess[str]:
        return subprocess.run(
            ["oc", "kustomize", relative_path],
            cwd=REPO_ROOT,
            capture_output=True,
            text=True,
            timeout=120,
            check=False,
        )

    def test_payu_dev_overlay_renders(self) -> None:
        result = self.render("infrastructure/workloads/overlays/payu-dev")
        self.assertEqual(0, result.returncode, result.stderr)

    def test_observability_root_renders(self) -> None:
        result = self.render("infrastructure/platform/observability")
        self.assertEqual(0, result.returncode, result.stderr)

    def test_payu_dev_overlay_renders_no_pod_disruption_budgets(self) -> None:
        base = self.render("infrastructure/workloads/base")
        self.assertEqual(0, base.returncode, base.stderr)
        self.assertIn(
            "transaction-service-pdb",
            {
                document["metadata"]["name"]
                for document in load_documents_from_text(base.stdout)
                if document.get("kind") == "PodDisruptionBudget"
            },
        )
        result = self.render("infrastructure/workloads/overlays/payu-dev")
        self.assertEqual(0, result.returncode, result.stderr)
        pdbs = [
            document["metadata"]["name"]
            for document in load_documents_from_text(result.stdout)
            if document.get("kind") == "PodDisruptionBudget"
        ]
        self.assertEqual([], pdbs, f"single-replica dev must not render PDBs: {pdbs}")

    def test_auth_login_client_allows_direct_access_grants(self) -> None:
        identity = load_documents(
            REPO_ROOT / "infrastructure/platform/identity/overlays/common/rhbk-keycloak.yaml"
        )
        realm_import = next(
            document for document in identity if document.get("kind") == "KeycloakRealmImport"
        )
        backend_client = next(
            client
            for client in realm_import["spec"]["realm"]["clients"]
            if client["clientId"] == "payu-backend"
        )
        self.assertTrue(backend_client["directAccessGrantsEnabled"])

    def test_dev_lending_uses_internal_keycloak_jwks_and_live_hostname(self) -> None:
        workloads = self.render("infrastructure/workloads/overlays/payu-dev")
        self.assertEqual(0, workloads.returncode, workloads.stderr)
        lending = next(
            document
            for document in load_documents_from_text(workloads.stdout)
            if document.get("kind") == "Deployment"
            and document.get("metadata", {}).get("name") == "lending-service"
        )
        env = {
            item["name"]: item.get("value")
            for item in lending["spec"]["template"]["spec"]["containers"][0]["env"]
        }
        self.assertEqual(
            "https://sso-dev.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com/realms/payu",
            env["OIDC_ISSUER"],
        )
        self.assertEqual(
            "http://payu-keycloak-service.payu-sso.svc.cluster.local:8080/realms/payu/protocol/openid-connect/certs",
            env["OIDC_JWK_SET_URI"],
        )

        identity = self.render("infrastructure/platform/identity/overlays/dev")
        self.assertEqual(0, identity.returncode, identity.stderr)
        keycloak = next(
            document
            for document in load_documents_from_text(identity.stdout)
            if document.get("kind") == "Keycloak"
            and document.get("metadata", {}).get("name") == "payu-keycloak"
        )
        self.assertEqual(
            "https://sso-dev.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com",
            keycloak["spec"]["hostname"]["hostname"],
        )

    def test_dev_quarkus_and_simulators_use_cluster_safe_runtime_config(self) -> None:
        workloads = self.render("infrastructure/workloads/overlays/payu-dev")
        self.assertEqual(0, workloads.returncode, workloads.stderr)
        documents = load_documents_from_text(workloads.stdout)
        deployments = {
            document["metadata"]["name"]: document
            for document in documents
            if document.get("kind") == "Deployment"
        }

        for name in ("bi-fast-simulator", "qris-simulator", "dukcapil-simulator"):
            with self.subTest(deployment=name):
                env = {
                    item["name"]: item.get("value")
                    for item in deployments[name]["spec"]["template"]["spec"]["containers"][0]["env"]
                }
                self.assertEqual("http://localhost:4317", env["OTEL_ENDPOINT"])

        notification_env = {
            item["name"]: item.get("value")
            for item in deployments["notification-service"]["spec"]["template"]["spec"]["containers"][0]["env"]
        }
        self.assertEqual("false", notification_env["QUARKUS_OIDC_DISCOVERY_ENABLED"])
        self.assertEqual(
            "/protocol/openid-connect/certs",
            notification_env["QUARKUS_OIDC_JWKS_PATH"],
        )
        self.assertFalse(
            any(document.get("kind") == "HorizontalPodAutoscaler" for document in documents)
        )

    def test_web_app_uses_internal_port_8080_end_to_end(self) -> None:
        web_app = REPO_ROOT / "infrastructure/workloads/base/web-app"
        deployment = load_documents(web_app / "deployment.yaml")[0]
        service = load_documents(web_app / "service.yaml")[0]
        route = load_documents(web_app / "route.yaml")[0]

        container = deployment["spec"]["template"]["spec"]["containers"][0]
        self.assertEqual(8080, container["ports"][0]["containerPort"])
        self.assertEqual(8080, service["spec"]["ports"][0]["port"])
        self.assertEqual(8080, service["spec"]["ports"][0]["targetPort"])
        self.assertEqual("http", route["spec"]["port"]["targetPort"])

    def test_account_service_runtime_image_is_pinned_red_hat(self) -> None:
        containerfile = (
            REPO_ROOT / "backend/account-service/Containerfile"
        ).read_text(encoding="utf-8")
        # Fleet pattern: 22 Java Containerfiles tag-pin
        # registry.access.redhat.com/ubi9/openjdk-25-runtime:<version>
        # (2 Python services digest-pin); Java digest alignment is a
        # separate platform decision — see sibling contract
        # test_account_image_uses_pinned_runtime_base_and_postgresql_cve_pin.
        code = "\n".join(
            line
            for line in containerfile.splitlines()
            if not line.lstrip().startswith("#")
        )
        from_refs = re.findall(
            r"(?im)^\s*FROM\s+(?:--platform(?:=|\s+)\S+\s+|--\S+\s+)*(\S+)", code
        )
        self.assertTrue(from_refs)
        for ref in from_refs:
            host = ref.split("/")[0]
            self.assertIn(
                host,
                {"registry.access.redhat.com", "registry.redhat.io"},
                "every FROM stage must use an official Red Hat registry host",
            )
            self.assertRegex(ref, r"(@sha256:[0-9a-f]{64}|:[A-Za-z0-9_.-]+)$")
            if "@" in ref:
                self.assertRegex(ref, r"@sha256:[0-9a-f]{64}$")
            if "@sha256:" not in ref:
                self.assertNotIn(":latest", ref)
        runtime_refs = [
            ref
            for ref in from_refs
            if re.match(
                r"(registry\.access\.redhat\.com|registry\.redhat\.io)/ubi9/openjdk-25-runtime(?=[:@])",
                ref,
            )
        ]
        self.assertTrue(runtime_refs)
        for ref in runtime_refs:
            self.assertRegex(ref, r"(@sha256:[0-9a-f]{64}|:\d+\.\d+-\d+)$")

    def test_build_pipeline_runs_tests_and_blocks_vulnerable_images(self) -> None:
        # Loop 181 (CICD-JAVA-TEST-GATE-001 resolved, Option A-prime):
        # compile GOALS no longer skip tests in the canonical pipeline, the
        # generic pipeline, the template, or any per-service pipeline —
        # package lifecycle runs surefire with the repo's unit-test
        # exclusion shape (test-pipeline.yaml), so a test failure fails
        # the compile TaskRun before buildah. Intentional remainders live
        # in tasks (SpotBugs reactor prep), not pipeline GOALS.
        tekton_root = REPO_ROOT / "infrastructure/platform/cicd/tekton"
        canonical = (tekton_root / "build-pipeline.yaml").read_text(encoding="utf-8")
        self.assertNotIn("-DskipTests", canonical)
        self.assertNotIn("-Dmaven.test.skip", canonical)
        self.assertIn("-Dtest=!**/*Integration*,!**/*IT*", canonical)

        pipeline_files = sorted((tekton_root / "pipelines").glob("**/*-pipeline.yaml"))
        self.assertTrue(pipeline_files)
        for pipeline_file in pipeline_files:
            text = pipeline_file.read_text(encoding="utf-8")
            if "-DskipTests" in text or "-Dmaven.test.skip" in text:
                self.fail(f"{pipeline_file.relative_to(REPO_ROOT)} still skips tests in GOALS")
            if "maven-java25" in text:
                self.assertIn("-Dtest=!**/*Integration*,!**/*IT*", text)

        for task_file in (
            tekton_root / "tasks" / "maven-task.yaml",
            tekton_root / "catalog" / "maven-task.yaml",
        ):
            task_text = task_file.read_text(encoding="utf-8")
            self.assertNotIn("-DskipTests", task_text)
            self.assertIn("-Dtest=!**/*Integration*,!**/*IT*", task_text)

        template = (
            REPO_ROOT
            / ".agents/resources/templates/payu-service-template/.tekton/pipeline.yaml"
        )
        self.assertNotIn("-DskipTests", template.read_text(encoding="utf-8"))

    def test_canonical_build_pipeline_blocks_vulnerable_images_fail_closed(self) -> None:
        pipeline = (
            REPO_ROOT / "infrastructure/platform/cicd/tekton/build-pipeline.yaml"
        ).read_text(encoding="utf-8")

        self.assertIn('name: EXIT_CODE\n          value: "1"', pipeline)
        self.assertNotIn("onError: continue", pipeline)

    def test_analytics_tekton_pipeline_supplies_reproducible_test_env(self) -> None:
        # Successor to the deleted GitHub workflow (a92a27314: Tekton is the
        # single CI source). Reproducibility now comes from the digest-pinned
        # pytest image and self-supplied test env (conftest), not GH secrets.
        tekton_root = REPO_ROOT / "infrastructure/platform/cicd/tekton"
        pipeline = load_documents(
            tekton_root / "pipelines/per-service/analytics-service-pipeline.yaml"
        )[0]
        tasks = {task["name"]: task for task in pipeline["spec"]["tasks"]}
        self.assertEqual("pytest", tasks["test"]["taskRef"]["name"])
        self.assertIn("test", tasks["build"].get("runAfter") or [])

        pytest_task = load_documents(tekton_root / "tasks/pytest-task.yaml")[0]
        params = {param["name"]: param for param in pytest_task["spec"]["params"]}
        self.assertRegex(
            params["PYTHON_IMAGE"]["default"],
            r"@sha256:[0-9a-f]{64}$",
        )

        pyproject = (
            REPO_ROOT / "backend/analytics-service/pyproject.toml"
        ).read_text(encoding="utf-8")
        self.assertIn(
            'asyncio_default_fixture_loop_scope = "function"',
            pyproject,
        )

        conftest = (
            REPO_ROOT / "backend/analytics-service/tests/conftest.py"
        ).read_text(encoding="utf-8")
        self.assertIn('os.environ.setdefault("SECRET_KEY"', conftest)
        self.assertIn("@pytest.fixture(autouse=True)\ndef isolate_app_runtime", conftest)

    def test_mandatory_security_tasks_are_fail_closed(self) -> None:
        tasks = REPO_ROOT / "infrastructure/platform/cicd/tekton/tasks"
        mandatory = (
            "semgrep-task.yaml",
            "trufflehog-task.yaml",
            "trivy-task.yaml",
            "grype-task.yaml",
            "pact-verify-task.yaml",
            "security-scan-task.yaml",
        )

        for filename in mandatory:
            with self.subTest(task=filename):
                content = (tasks / filename).read_text(encoding="utf-8")
                self.assertNotIn("|| true", content)

        security_scan = (tasks / "security-scan-task.yaml").read_text(
            encoding="utf-8"
        )
        self.assertNotIn("failOnError=false", security_scan)
        self.assertNotIn("|| echo", security_scan)
        self.assertNotIn("threshold enforcement disabled", security_scan)
        self.assertIn(
            "$(workspaces.source.path)/scripts/security/spotbugs-filter.xml",
            security_scan,
        )
        self.assertIn(
            "com.github.spotbugs:spotbugs-maven-plugin:4.10.3.0:check",
            security_scan,
        )
        reactor_install = (
            'mvn -f "$(params.MAVEN_POM)" -pl "$(params.MODULE)" -am install'
        )
        module_scan = 'mvn -f "$(params.CONTEXT_DIR)/pom.xml"'
        self.assertIn(reactor_install, security_scan)
        self.assertIn(module_scan, security_scan)
        self.assertLess(security_scan.index(reactor_install), security_scan.index(module_scan))
        self.assertIn('-Dspotbugs.threshold="$SPOTBUGS_THRESHOLD"', security_scan)
        self.assertNotIn("-Dspotbugs.threshold=Low", security_scan)
        self.assertIn("reports/spotbugsXml.xml", security_scan)
        self.assertNotIn("spotbugs-report.xml", security_scan)
        self.assertNotIn("spotbugs-report.html", security_scan)
        self.assertNotIn("org.owasp:dependency-check-maven", security_scan)

        build_pipeline = load_documents(
            REPO_ROOT / "infrastructure/platform/cicd/tekton/build-pipeline.yaml"
        )[0]
        sast_task = next(
            task
            for task in build_pipeline["spec"]["tasks"]
            if task["name"] == "sast-sca-scan"
        )
        sast_params = {param["name"]: param["value"] for param in sast_task["params"]}
        self.assertEqual("$(params.service-path)", sast_params["MODULE"])
        self.assertTrue(
            (REPO_ROOT / "scripts/security/spotbugs-filter.xml").is_file()
        )

        trufflehog = load_documents(tasks / "trufflehog-task.yaml")[0]
        results_default = next(
            param["default"]
            for param in trufflehog["spec"]["params"]
            if param["name"] == "RESULTS"
        )
        self.assertEqual("verified,unknown", results_default)
        excluded_default = next(
            param["default"]
            for param in trufflehog["spec"]["params"]
            if param["name"] == "EXCLUDE_DETECTORS"
        )
        self.assertEqual("JDBC,Postgres", excluded_default)

    def test_tekton_prefers_digest_pinned_red_hat_images(self) -> None:
        tasks = REPO_ROOT / "infrastructure/platform/cicd/tekton/tasks"
        for manifest in tasks.glob("*.yaml"):
            content = manifest.read_text(encoding="utf-8")
            self.assertNotIn("registry.access.redhat.com", content, str(manifest))
            self.assertNotIn("quay.io/openshift/origin-cli", content, str(manifest))
            for line in content.splitlines():
                if "image:" in line and "registry.redhat.io" in line:
                    self.assertIn("@sha256:", line, f"mutable Red Hat image: {manifest}: {line}")

        mandatory_scanners = (
            "gitleaks-task.yaml",
            "semgrep-task.yaml",
            "trufflehog-task.yaml",
            "trivy-task.yaml",
            "syft-task.yaml",
            "grype-task.yaml",
            "zap-baseline-task.yaml",
            "zap-full-owasp-task.yaml",
        )
        for filename in mandatory_scanners:
            for line in (tasks / filename).read_text(encoding="utf-8").splitlines():
                if line.strip().startswith("image:") and "$(params." not in line:
                    self.assertIn(
                        "@sha256:", line, f"mutable scanner image: {filename}: {line}"
                    )

        maven_java21 = load_documents(tasks / "maven-java21-task.yaml")[0]
        image_default = next(
            param["default"] for param in maven_java21["spec"]["params"]
            if param["name"] == "MAVEN_IMAGE"
        )
        self.assertEqual(
            "registry.redhat.io/ubi9/openjdk-25@sha256:f35678fbb52016a6b61ea586ee4413e616a300cdf0969bf0bfc5b7c6791033d6",
            image_default,
        )

        security_scan = load_documents(tasks / "security-scan-task.yaml")[0]
        security_image = next(
            param["default"]
            for param in security_scan["spec"]["params"]
            if param["name"] == "MAVEN_IMAGE"
        )
        self.assertEqual(image_default, security_image)

    def test_every_deployed_tekton_task_image_is_digest_pinned(self) -> None:
        root = REPO_ROOT / "infrastructure/platform/cicd/tekton"
        kustomization = load_documents(root / "kustomization.yaml")[0]
        task_resources = [
            resource for resource in kustomization["resources"]
            if resource.startswith("tasks/")
        ]

        for resource in task_resources:
            for task in load_documents(root / resource):
                if task.get("kind") != "Task":
                    continue
                defaults = {
                    param["name"]: param.get("default")
                    for param in task["spec"].get("params", [])
                }
                for step in task["spec"].get("steps", []):
                    image = step["image"]
                    if image.startswith("$(params."):
                        param_name = image.removeprefix("$(params.").removesuffix(")")
                        image = defaults.get(param_name)
                    self.assertIsInstance(image, str, f"missing image default: {resource}")
                    self.assertIn(
                        "@sha256:", image, f"mutable deployed Task image: {resource}: {image}"
                    )

    def test_python_and_nextjs_builds_run_fail_closed_unit_tests(self) -> None:
        root = REPO_ROOT / "infrastructure/platform/cicd/tekton"
        pipeline = load_documents(root / "build-pipeline.yaml")[0]
        tasks = {task["name"]: task for task in pipeline["spec"]["tasks"]}
        self.assertEqual("pytest", tasks["python-unit-tests"]["taskRef"]["name"])
        self.assertEqual("node-unit-tests", tasks["node-unit-tests"]["taskRef"]["name"])
        self.assertTrue(
            {"python-unit-tests", "node-unit-tests"}
            <= set(tasks["build-push-direct"]["runAfter"])
        )

        pytest_task = load_documents(root / "tasks/pytest-task.yaml")[0]
        self.assertEqual(1, len(pytest_task["spec"]["steps"]))
        self.assertNotIn(
            "MARKERS", {param["name"] for param in pytest_task["spec"]["params"]}
        )
        pytest_script = pytest_task["spec"]["steps"][0]["script"]
        self.assertIn("PIPESTATUS[0]", pytest_script)
        self.assertIn("exit 1", pytest_script)
        self.assertNotIn("--user", pytest_script)

        node_task = load_documents(root / "tasks/node-test-task.yaml")[0]
        node_script = node_task["spec"]["steps"][0]["script"]
        self.assertIn("npm ci", node_script)
        self.assertIn("npm run test -- --run", node_script)

    def test_tekton_results_retains_audit_records_for_one_year(self) -> None:
        root = REPO_ROOT / "infrastructure/platform/cicd/tekton"
        kustomization = load_documents(root / "kustomization.yaml")[0]
        self.assertIn("pipelines.yaml", kustomization["resources"])

        config = load_documents(root / "pipelines.yaml")[0]
        self.assertEqual("TektonConfig", config["kind"])
        retention = config["spec"]["result"]["options"]["configMaps"][
            "tekton-results-config-results-retention-policy"
        ]["data"]
        self.assertEqual("365d", retention["defaultRetention"])
        self.assertFalse(config["spec"]["result"]["route_enabled"])
        self.assertEqual("beta", config["spec"]["pipeline"]["enable-api-fields"])
        self.assertEqual("stable", config["spec"]["trigger"]["enable-api-fields"])

    def test_tekton_chains_generates_a_supported_signing_key(self) -> None:
        config = load_documents(
            REPO_ROOT / "infrastructure/platform/cicd/tekton/pipelines.yaml"
        )[0]
        chain = config["spec"]["chain"]
        self.assertFalse(chain["disabled"])
        self.assertTrue(chain["generateSigningSecret"])
        self.assertEqual("simplesigning", chain["artifacts.oci.format"])
        self.assertEqual("in-toto", chain["artifacts.pipelinerun.format"])

    def test_cluster_config_renders_with_aesgcm_etcd_encryption(self) -> None:
        root = REPO_ROOT / "infrastructure/foundation/cluster-config"
        render = subprocess.run(
            ["oc", "kustomize", str(root)],
            check=False,
            capture_output=True,
            text=True,
        )
        self.assertEqual(0, render.returncode, render.stderr)
        documents = [item for item in yaml.safe_load_all(render.stdout) if item]
        api_server = next(item for item in documents if item["kind"] == "APIServer")
        self.assertEqual("cluster", api_server["metadata"]["name"])
        self.assertEqual("aesgcm", api_server["spec"]["encryption"]["type"])

    def test_non_dev_namespaces_do_not_allow_unrestricted_egress(self) -> None:
        root = REPO_ROOT / "infrastructure/foundation/namespaces/overlays/shared"
        intra = load_documents(root / "allow-intra-namespace.yaml")
        by_namespace = {item["metadata"]["namespace"]: item for item in intra}
        for namespace in ("payu-sit", "payu-uat", "payu-preprod", "payu"):
            with self.subTest(namespace=namespace):
                rules = by_namespace[namespace]["spec"]["egress"]
                self.assertNotIn({}, rules)
                self.assertEqual(
                    {},
                    rules[0]["to"][0]["podSelector"],
                )

        dns = {
            item["metadata"]["namespace"]
            for item in load_documents(root / "allow-dns-egress.yaml")
        }
        routers = {
            item["metadata"]["namespace"]
            for item in load_documents(root / "allow-openshift-router.yaml")
        }
        expected = {"payu-dev", "payu-sit", "payu-uat", "payu-preprod", "payu"}
        self.assertEqual(expected, dns)
        self.assertEqual(expected, routers)

    def test_build_service_account_cannot_push_to_prod(self) -> None:
        # Loop 183 (CICD-PUSH-SCOPE-001 resolved): the pipeline SA may push
        # images only to non-prod namespaces. Automated digest promotion
        # to prod is removed by BOTH sides together — no image-builder
        # binding in `payu` AND no "prod" in promote-image when-values —
        # because either side alone drifts (binding without when = dead
        # privilege; when without binding = guaranteed Forbidden step).
        # Prod promotion is the manual `oc tag` fallback documented in
        # INFRASTRUCTURE_DEPLOYMENT_PROD.md (must precede writeback).
        bindings = load_documents(
            REPO_ROOT
            / "infrastructure/foundation/namespaces/base/cicd-image-push-rolebindings.yaml"
        )
        image_builders = [
            item for item in bindings
            if item["roleRef"]["name"] == "system:image-builder"
        ]
        self.assertEqual(
            ["payu-dev", "payu-sit", "payu-uat", "payu-preprod"],
            [item["metadata"]["namespace"] for item in image_builders],
        )

        tekton_root = REPO_ROOT / "infrastructure/platform/cicd/tekton"
        for pipeline_name in ("deploy-pipeline.yaml", "rollback-pipeline.yaml"):
            pipeline = load_documents(tekton_root / pipeline_name)[0]
            promote = next(
                task
                for task in pipeline["spec"]["tasks"]
                if task["name"] == "promote-image"
            )
            when = next(
                condition
                for condition in promote["when"]
                if condition["input"] == "$(params.environment)"
            )
            self.assertEqual(
                "in",
                when["operator"],
                f"{pipeline_name}: promote-image when-operator drifted",
            )
            self.assertEqual(
                ["sit", "uat", "preprod"],
                when["values"],
                f"{pipeline_name}: promote-image when-values drifted",
            )

    def test_contract_gate_rejects_missing_or_failed_pacts(self) -> None:
        deploy_pipeline = load_documents(
            REPO_ROOT / "infrastructure/platform/cicd/tekton/deploy-pipeline.yaml"
        )[0]
        contract_task = next(
            task
            for task in deploy_pipeline["spec"]["tasks"]
            if task["name"] == "contract-test-gate"
        )
        params = {param["name"]: param["value"] for param in contract_task["params"]}
        self.assertEqual("true", params["FAIL_ON_NO_PACTS"])
        self.assertEqual(
            [
                {
                    "input": "$(params.contract-tests-required)",
                    "operator": "in",
                    "values": ["true"],
                }
            ],
            contract_task["when"],
        )

    def test_supply_chain_controls_consume_builder_digest_and_pin_chains_transparency_posture(self) -> None:
        pipeline = load_documents(
            REPO_ROOT / "infrastructure/platform/cicd/tekton/build-pipeline.yaml"
        )[0]
        tasks = {task["name"]: task for task in pipeline["spec"]["tasks"]}
        digest_reference = "$(tasks.resolve-image-digest.results.IMAGE_URL)"

        self.assertIn("resolve-image-digest", tasks)
        for task_name in (
            "trivy-image-scan",
            "rhacs-image-scan",
            "rhacs-image-check",
            "generate-sbom",
        ):
            with self.subTest(task=task_name):
                params = {
                    param["name"]: param["value"]
                    for param in tasks[task_name].get("params", [])
                }
                self.assertEqual(digest_reference, params["IMAGE"])

        buildah = load_documents(
            REPO_ROOT / "infrastructure/platform/cicd/tekton/tasks/buildah-task.yaml"
        )[0]
        self.assertNotIn(
            "IMAGE_URL", {result["name"] for result in buildah["spec"]["results"]}
        )
        self.assertNotIn(
            "IMAGE_DIGEST", {result["name"] for result in buildah["spec"]["results"]}
        )
        build_script = buildah["spec"]["steps"][0]["script"]
        self.assertIn(".tekton-results/image-url", build_script)

        resolver = load_documents(
            REPO_ROOT
            / "infrastructure/platform/cicd/tekton/tasks/resolve-image-digest-task.yaml"
        )[0]
        resolver_script = resolver["spec"]["steps"][0]["script"]
        self.assertIn("@sha256:", resolver_script)

        release = load_documents(
            REPO_ROOT
            / "infrastructure/platform/cicd/tekton/tasks/release-image-task.yaml"
        )[0]
        self.assertEqual(
            {"IMAGE_URL", "IMAGE_DIGEST"},
            {result["name"] for result in release["spec"]["results"]},
        )
        self.assertEqual(
            1001,
            release["spec"]["steps"][0]["securityContext"]["runAsUser"],
        )
        release_run = tasks["release-signed-image"]
        self.assertEqual(["grype-sbom-check"], release_run["runAfter"])
        release_params = {
            param["name"]: param["value"] for param in release_run["params"]
        }
        self.assertEqual(digest_reference, release_params["IMAGE"])

        tekton_config = load_documents(
            REPO_ROOT / "infrastructure/platform/cicd/tekton/pipelines.yaml"
        )[0]
        # Transparency enabled 2026-12-26 (CICD-CHAIN-TLOG-001): RHTAS
        # Securesign/Rekor live and reachable at the pinned Service URL; a
        # smoke TaskRun produced chains.tekton.dev/signed=true + Rekor
        # logIndex=0 (treeSize=1).
        self.assertEqual("true", tekton_config["spec"]["chain"]["transparency.enabled"])
        self.assertEqual(
            "http://rekor-server.trusted-artifact-signer.svc",
            tekton_config["spec"]["chain"]["transparency.url"],
        )

    def test_trivy_reports_all_findings_and_uses_expiring_exceptions(self) -> None:
        trivy = load_documents(
            REPO_ROOT / "infrastructure/platform/cicd/tekton/tasks/trivy-task.yaml"
        )[0]
        script = trivy["spec"]["steps"][0]["args"][1]
        self.assertEqual(2, script.count("trivy image "))
        self.assertNotIn("--ignore-unfixed", script)
        self.assertEqual(1, script.count("--ignorefile"))

        exceptions_path = REPO_ROOT / "backend/account-service/.trivyignore.yaml"
        self.assertFalse((REPO_ROOT / ".trivyignore.yaml").exists())
        exceptions = load_documents(exceptions_path)[0]
        self.assertGreater(len(exceptions["vulnerabilities"]), 0)
        for exception in exceptions["vulnerabilities"]:
            self.assertIn("Owner platform-security", exception["statement"])
            self.assertGreaterEqual(str(exception["expired_at"]), "2026-08-21")

        pipeline = load_documents(
            REPO_ROOT / "infrastructure/platform/cicd/tekton/build-pipeline.yaml"
        )[0]
        trivy_run = next(
            task for task in pipeline["spec"]["tasks"]
            if task["name"] == "trivy-image-scan"
        )
        self.assertIn(
            {"name": "output", "workspace": "source"},
            trivy_run["workspaces"],
        )
        trivy_params = {
            param["name"]: param["value"] for param in trivy_run["params"]
        }
        self.assertEqual(
            "$(params.service-base-dir)/$(params.service-path)/.trivyignore.yaml",
            trivy_params["IGNORE_FILE"],
        )

    def test_gitleaks_covers_jdbc_credentials_before_trufflehog_excludes_jdbc(self) -> None:
        config = (REPO_ROOT / ".gitleaks.toml").read_text(encoding="utf-8")
        self.assertIn('id = "jdbc-embedded-credentials"', config)
        self.assertIn('id = "jdbc-password-parameter"', config)
        self.assertIn('id = "postgres-uri-credentials"', config)
        self.assertIn("replication-lag-service-monitor", config)

    def test_account_image_uses_pinned_runtime_base_and_postgresql_cve_pin(self) -> None:
        containerfile = (
            REPO_ROOT / "backend/account-service/Containerfile"
        ).read_text(encoding="utf-8")
        backend_pom = (REPO_ROOT / "backend/pom.xml").read_text(encoding="utf-8")
        # Runtime-only pattern (commit d6a37a2b2 "microdnf diet"): exact distro
        # package pins were superseded by a pinned current base image. Residual
        # OS-CVE coverage is the pinned base stream + report-only scans (Trivy
        # EXIT_CODE=0, RHACS non-blocking today) — no blocking CVE gate backs
        # this pin. Re-pin exact packages if a scan flags glib2/libacl/python3
        # on the account image. Emergency OS patch via pinned installs requires
        # deliberately amending the package-manager ban below.
        code = "\n".join(
            line
            for line in containerfile.splitlines()
            if not line.lstrip().startswith("#")
        )
        self.assertIsNone(
            re.search(
                r"(microdnf|dnf|yum|apt-get|apk)\b(?:\s+(?:--?[A-Za-z0-9_=\-./]+|\\|\S+))*\s*(update|upgrade|install|add)\b",
                code,
            )
        )
        from_refs = re.findall(
            r"(?im)^\s*FROM\s+(?:--platform(?:=|\s+)\S+\s+|--\S+\s+)*(\S+)", code
        )
        self.assertTrue(from_refs)
        for ref in from_refs:
            self.assertRegex(ref, r"(@sha256:[0-9a-f]{64}|:[A-Za-z0-9_.-]+)$")
            if "@" in ref:
                self.assertRegex(ref, r"@sha256:[0-9a-f]{64}$")
            if "@sha256:" not in ref:
                self.assertNotIn(":latest", ref)
        runtime_refs = [
            ref
            for ref in from_refs
            if re.match(
                r"(registry\.access\.redhat\.com|registry\.redhat\.io)/ubi9/openjdk-25-runtime(?=[:@])", ref
            )
        ]
        self.assertTrue(runtime_refs)
        for ref in runtime_refs:
            self.assertRegex(ref, r"(@sha256:[0-9a-f]{64}|:\d+\.\d+-\d+)$")
        # Deliberate driver CVE pin; bump deliberately with driver security updates.
        self.assertIn("<postgresql.version>42.7.12</postgresql.version>", backend_pom)

    def test_pipeline_persistent_volumes_use_odf_storage(self) -> None:
        tekton_root = REPO_ROOT / "infrastructure/platform/cicd/tekton"
        pvc_classes = {}
        for filename in ("m2-cache-shared-pvc.yaml", "trivy-cache-pvc.yaml"):
            pvc = load_documents(tekton_root / filename)[0]
            pvc_classes[pvc["metadata"]["name"]] = pvc["spec"]["storageClassName"]
        self.assertEqual(
            "ocs-storagecluster-ceph-rbd", pvc_classes["m2-cache-shared"]
        )
        self.assertEqual("ocs-storagecluster-cephfs", pvc_classes["trivy-cache"])

        run_files = sorted((tekton_root / "pipeline-runs").glob("*.yaml"))
        self.assertTrue(run_files)
        for run_file in run_files:
            for run in load_documents(run_file):
                for workspace in run.get("spec", {}).get("workspaces", []):
                    volume = workspace.get("volumeClaimTemplate")
                    if not volume:
                        continue
                    self.assertEqual(
                        "ocs-storagecluster-ceph-rbd",
                        volume["spec"].get("storageClassName"),
                        f"{run_file.name}:{workspace['name']}",
                    )

        pitest = (tekton_root / "cronjobs/pitest-nightly-cronjob.yaml").read_text(
            encoding="utf-8"
        )
        self.assertIn("storageClassName: ocs-storagecluster-ceph-rbd", pitest)

    def test_pipeline_source_pvc_cleanup_cronjob_protects_shared_caches(
        self,
    ) -> None:
        tekton_root = REPO_ROOT / "infrastructure/platform/cicd/tekton"
        kustomization = load_documents(tekton_root / "kustomization.yaml")[0]
        self.assertIn("cleanup-pvc-cronjob.yaml", kustomization["resources"])

        cronjob = load_documents(tekton_root / "cleanup-pvc-cronjob.yaml")[0]
        self.assertEqual("CronJob", cronjob["kind"])
        self.assertEqual("Forbid", cronjob["spec"]["concurrencyPolicy"])
        pod_spec = cronjob["spec"]["jobTemplate"]["spec"]["template"]["spec"]
        self.assertEqual("pipeline", pod_spec["serviceAccountName"])

        script = pod_spec["containers"][0]["args"][0]
        # Shared caches must stay protected; only ODF PVCs owned by a terminal
        # PipelineRun are candidates for deletion.
        self.assertIn("m2-cache-shared", script)
        self.assertIn("trivy-cache", script)
        self.assertIn("ocs-storagecluster-", script)
        self.assertIn("PipelineRun", script)
        self.assertIn("ownerReferences", script)
        self.assertIn("completionTime", script)
        self.assertIn("True|False", script)
        self.assertIn("Succeeded|Failed", script)
        # ose-cli-rhel9 image does not ship jq; keep the script oc+shell only.
        self.assertNotIn("jq ", script)

    def test_buildah_merges_red_hat_and_openshift_registry_auth(self) -> None:
        buildah = load_documents(
            REPO_ROOT / "infrastructure/platform/cicd/tekton/tasks/buildah-task.yaml"
        )[0]
        script = buildah["spec"]["steps"][0]["script"]
        self.assertIn("cp \"$(workspaces.dockerconfig.path)/.dockerconfigjson\"", script)
        self.assertIn("buildah login", script)
        self.assertIn("--password-stdin", script)

        # CICD-SECRET-001: all PipelineRuns bind the VaultStaticSecret output
        # redhat-registry-pull (provisioned from secret/payu/cicd/redhat-registry
        # after Vault/VSO are live). Universal assert so runs cannot diverge.
        bound_names = set()
        bound_count = 0
        for run_file in sorted(
            (REPO_ROOT / "infrastructure/platform/cicd/tekton/pipeline-runs").glob(
                "*.yaml"
            )
        ):
            for run in load_documents(run_file):
                for workspace in run.get("spec", {}).get("workspaces", []):
                    if workspace.get("name") == "dockerconfig":
                        bound_names.add(workspace["secret"]["secretName"])
                        bound_count += 1
        self.assertEqual({"redhat-registry-pull"}, bound_names)
        self.assertEqual(31, bound_count)

    def test_cicd_workspace_secrets_are_vault_backed(self) -> None:
        tekton = REPO_ROOT / "infrastructure/platform/cicd/tekton"
        self.assertFalse((tekton / "ci-secrets.yaml").exists())
        resources = load_documents(tekton / "vault-ci-credentials.yaml")
        vss = {
            doc["metadata"]["name"]: doc
            for doc in resources
            if doc.get("kind") == "VaultStaticSecret"
        }
        expected = {
            "redhat-registry-pull": ("payu/cicd/redhat-registry", "redhat-registry-pull"),
            "maven-settings": ("payu/cicd/maven-settings", "maven-settings"),
            "git-ssh-credentials": ("payu/cicd/git-ssh-credentials", "git-ssh-credentials"),
        }
        self.assertEqual(set(expected), set(vss))
        for name, (path, destination) in expected.items():
            spec = vss[name]["spec"]
            self.assertEqual(path, spec["path"])
            self.assertEqual(destination, spec["destination"]["name"])
            self.assertTrue(spec["destination"]["transformation"]["excludeRaw"])
        trigger = load_documents(tekton / "triggers/git-webhook-trigger.yaml")[0]
        workspaces = trigger["spec"]["resourcetemplates"][0]["spec"]["workspaces"]
        maven_ws = next(w for w in workspaces if w["name"] == "maven-settings")
        self.assertEqual({"secretName": "maven-settings"}, maven_ws["secret"])

    def test_rhacs_registry_reader_is_least_privilege(self) -> None:
        acs = REPO_ROOT / "infrastructure/platform/security/acs"
        kustomization = load_documents(acs / "kustomization.yaml")[0]
        self.assertIn("registry-reader-rbac.yaml", kustomization["resources"])
        resources = load_documents(acs / "registry-reader-rbac.yaml")
        service_account = next(item for item in resources if item["kind"] == "ServiceAccount")
        role_binding = next(item for item in resources if item["kind"] == "RoleBinding")
        self.assertEqual("payu-dev", service_account["metadata"]["namespace"])
        self.assertEqual("system:image-puller", role_binding["roleRef"]["name"])
        self.assertEqual(
            ["rhacs-registry-reader"],
            [subject["name"] for subject in role_binding["subjects"]],
        )

    def test_grype_can_read_the_generated_sbom_workspace(self) -> None:
        task = load_documents(
            REPO_ROOT / "infrastructure/platform/cicd/tekton/tasks/grype-task.yaml"
        )[0]
        self.assertIn("source", {item["name"] for item in task["spec"]["workspaces"]})
        # Canonical tasks/ copy only: catalog/grype-task.yaml diverges (no
        # --config, onError: continue) and is not deployed by any Argo app.
        scan = next(step for step in task["spec"]["steps"] if step["name"] == "scan")
        self.assertEqual(["/grype"], scan["command"])
        args = scan["args"]
        self.assertEqual(5, len(args))
        self.assertEqual("$(params.TARGET)", args[0])
        self.assertEqual("--fail-on", args[1])
        self.assertEqual("$(params.FAIL_ON)", args[2])
        self.assertEqual("--config", args[3])
        step_template_env = {
            item["name"]: item.get("value")
            for item in task["spec"].get("stepTemplate", {}).get("env") or []
        }
        self.assertEqual(
            step_template_env["TMPDIR"] + "/grype-config.yaml", args[4]
        )
        prepare = next(
            step for step in task["spec"]["steps"] if step["name"] == "prepare-cache-dirs"
        )
        self.assertIn("$TMPDIR/grype-config.yaml", " ".join(prepare.get("args") or []))
        self.assertNotIn("script", scan)

        pipeline = load_documents(
            REPO_ROOT / "infrastructure/platform/cicd/tekton/build-pipeline.yaml"
        )[0]
        grype = next(
            item for item in pipeline["spec"]["tasks"]
            if item["name"] == "grype-sbom-check"
        )
        self.assertIn(
            {"name": "source", "workspace": "source"},
            grype["workspaces"],
        )

    def test_argocd_manifests_do_not_contain_secret_material(self) -> None:
        argocd = REPO_ROOT / "infrastructure/platform/cicd/argocd"
        violations: list[str] = []
        for manifest in argocd.rglob("*.yaml"):
            for document in load_documents(manifest):
                if document.get("kind") != "Secret":
                    continue
                if document.get("data") or document.get("stringData"):
                    violations.append(str(manifest.relative_to(REPO_ROOT)))

        self.assertEqual([], violations, f"tracked secret material: {violations}")

    def test_workload_base_does_not_deploy_static_credentials(self) -> None:
        kustomization = load_documents(
            REPO_ROOT / "infrastructure/workloads/base/kustomization.yaml"
        )[0]
        resources = set(kustomization.get("resources", []))
        self.assertNotIn("dev-env-secrets.yaml", resources)
        self.assertNotIn("dev-secrets-patch.yaml", resources)

    def test_dev_keycloak_client_credentials_are_generated_once_and_synced(self) -> None:
        workload_result = self.render("infrastructure/workloads/overlays/payu-dev")
        self.assertEqual(0, workload_result.returncode, workload_result.stderr)
        workload_documents = [
            item
            for item in yaml.safe_load_all(workload_result.stdout)
            if isinstance(item, dict)
        ]
        generator = next(
            item
            for item in workload_documents
            if item.get("kind") == "Password"
            and item.get("metadata", {}).get("name")
            == "payu-keycloak-client-secrets"
        )
        self.assertEqual(
            [
                "payu-backend-client-secret",
                "payu-web-client-secret",
            ],
            generator["spec"]["secretKeys"],
        )
        source = next(
            item
            for item in workload_documents
            if item.get("kind") == "ExternalSecret"
            and item.get("metadata", {}).get("name")
            == "payu-keycloak-client-secrets"
        )
        # Pinned Periodic/8760h: frequent rotation desynced KC client secrets
        # (CHANGELOG Fase-1 gaps; generator comment in workloads overlays).
        self.assertEqual("Periodic", source["spec"]["refreshPolicy"])
        self.assertEqual("8760h0m0s", source["spec"]["refreshInterval"])
        self.assertEqual(
            "payu-keycloak-client-secrets",
            source["spec"]["target"]["name"],
        )

        identity_result = self.render("infrastructure/platform/identity/overlays/dev")
        self.assertEqual(0, identity_result.returncode, identity_result.stderr)
        identity_documents = [
            item
            for item in yaml.safe_load_all(identity_result.stdout)
            if isinstance(item, dict)
        ]
        sync = next(
            item
            for item in identity_documents
            if item.get("kind") == "ExternalSecret"
            and item.get("metadata", {}).get("name")
            == "payu-keycloak-client-secrets"
        )
        self.assertEqual(
            {"payu-backend-client-secret", "payu-web-client-secret"},
            {
                entry["secretKey"]
                for entry in sync["spec"]["data"]
            },
        )
        role = next(
            item
            for item in identity_documents
            if item.get("kind") == "ClusterRole"
            and item.get("metadata", {}).get("name")
            == "payu-dev-keycloak-secret-reader"
        )
        resource_names = {
            resource_name
            for rule in role["rules"]
            for resource_name in rule.get("resourceNames", [])
        }
        self.assertIn("payu-keycloak-client-secrets", resource_names)


    def test_promoted_workloads_are_environment_isolated(self) -> None:
        # Structural isolation + the three loop-11-fixed reference classes
        # (gateway OTEL endpoint, NP namespace selector, linked-quota
        # annotation). The dev-secret class is tracked separately by
        # test_promoted_workloads_do_not_render_dev_env_secret below; the old
        # blanket payu-dev substring assert aborted before the structural
        # asserts could run, and assertEqual([], static_secrets) failed on
        # the five non-dev static secrets, masking both. Secret names are
        # pinned as an exact posture set (drift guard, not approval).
        environments = {
            "payu-sit": ("sit", "payu-sit"),
            "payu-uat": ("uat", "payu-uat"),
            "payu-preprod": ("preprod", "payu-preprod"),
            "payu-prod": ("prod", "payu"),
        }
        expected_secret_names = set()
        for overlay, (env_name, namespace) in environments.items():
            with self.subTest(environment=overlay):
                result = self.render(
                    f"infrastructure/workloads/overlays/{overlay}"
                )
                self.assertEqual(0, result.returncode, result.stderr)
                documents = [
                    item
                    for item in yaml.safe_load_all(result.stdout)
                    if isinstance(item, dict)
                ]
                namespace_document = next(
                    item for item in documents if item.get("kind") == "Namespace"
                )
                self.assertEqual(namespace, namespace_document["metadata"]["name"])
                for document in documents:
                    ns = document.get("metadata", {}).get("namespace")
                    if ns is not None:
                        self.assertEqual(namespace, ns)
                gateway = next(
                    item
                    for item in documents
                    if item.get("kind") in ("Deployment", "Rollout")
                    and item["metadata"]["name"] == "gateway-service"
                )
                otel_values = [
                    env["value"]
                    for env in gateway["spec"]["template"]["spec"]["containers"][0][
                        "env"
                    ]
                    if env["name"] == "QUARKUS_OTEL_EXPORTER_OTLP_ENDPOINT"
                ]
                self.assertEqual(
                    [f"http://otel-collector.{namespace}.svc.cluster.local:4317"],
                    otel_values,
                )
                policy = next(
                    item
                    for item in documents
                    if item.get("kind") == "NetworkPolicy"
                    and item["metadata"]["name"]
                    == "allow-payu-namespaces-to-postgres"
                )
                selectors = {
                    peer["namespaceSelector"]["matchLabels"][
                        "kubernetes.io/metadata.name"
                    ]
                    for entry in policy["spec"]["ingress"]
                    for peer in entry["from"]
                }
                self.assertEqual({"payu-sso", namespace}, selectors)
                self.assertEqual(
                    {
                        "app.kubernetes.io/name": "postgresql",
                        "cnpg.io/cluster": "payu-database",
                    },
                    policy["spec"]["podSelector"]["matchLabels"],
                )
                budget = next(
                    item
                    for item in documents
                    if item.get("kind") == "ConfigMap"
                    and item["metadata"]["name"] == "workload-resource-budget"
                )
                self.assertEqual(
                    f"{overlay}-quota",
                    budget["metadata"]["annotations"][
                        "payu.fajjjar.my.id/linked-quota"
                    ],
                )
                secret_names = {
                    item["metadata"]["name"]
                    for item in documents
                    if item.get("kind") == "Secret"
                }
                self.assertEqual(expected_secret_names, secret_names)
                vss = {
                    item["metadata"]["name"]: item["spec"]["path"]
                    for item in documents
                    if item.get("kind") == "VaultStaticSecret"
                }
                self.assertEqual(
                    {
                        "payu-security-secrets": f"payu/{env_name}/workloads/runtime",
                        "payu-session-secrets": f"payu/{env_name}/workloads/runtime",
                    },
                    vss,
                )
                self.assertEqual(
                    [],
                    [
                        item for item in documents
                        if item.get("kind") in ("ExternalSecret", "Password")
                    ],
                )

    def test_promotion_layers_use_env_scoped_vaultstaticsecrets(self) -> None:
        # VSO owns every promotion secret: no static Secret or ESO generator
        # may render, and every VaultStaticSecret path must be env-scoped.
        expected = {
            "sit": {
                "data": {
                    "db-secrets", "payu-cache-client-ca", "payu-cache-client-tls",
                    "payu-cache-credentials", "payu-cache-server-tls",
                    "payu-database-app", "payu-database-superuser",
                },
                "messaging": {"payu-broker-credentials", "payu-kafka-console-oidc"},
                "identity": {
                    "payu-keycloak-admin", "payu-keycloak-client-secrets",
                    "payu-keycloak-db",
                },
                "workloads": {"payu-security-secrets", "payu-session-secrets"},
            },
            "preprod": {},
            "prod": {},
            "uat": {},
        }
        for env in ("preprod", "prod", "uat"):
            expected[env] = expected["sit"]
        for env_name, layers in expected.items():
            for layer, names in layers.items():
                overlay = (
                    f"infrastructure/workloads/overlays/payu-{env_name}"
                    if layer == "workloads"
                    else f"infrastructure/platform/{layer}/overlays/{env_name}"
                )
                with self.subTest(environment=env_name, layer=layer):
                    result = self.render(overlay)
                    self.assertEqual(0, result.returncode, result.stderr)
                    documents = [
                        item for item in yaml.safe_load_all(result.stdout)
                        if isinstance(item, dict)
                    ]
                    self.assertEqual(
                        [],
                        [
                            item["metadata"]["name"] for item in documents
                            if item.get("kind") == "Secret"
                        ],
                    )
                    self.assertEqual(
                        [],
                        [
                            item["metadata"]["name"] for item in documents
                            if item.get("kind") in ("ExternalSecret", "Password")
                        ],
                    )
                    vss = [
                        item for item in documents
                        if item.get("kind") == "VaultStaticSecret"
                    ]
                    self.assertEqual(names, {item["metadata"]["name"] for item in vss})
                    for item in vss:
                        path = item["spec"]["path"]
                        self.assertTrue(path.startswith(f"payu/{env_name}/"), path)
                        self.assertNotIn("/environment/", path)
                        self.assertEqual("payu-vault", item["spec"]["vaultAuthRef"])

    def test_promoted_workloads_do_not_render_dev_env_secret(self) -> None:
        # PLAT-ENV-ISOLATION-001(a): promoted workloads consume env-scoped
        # VaultStaticSecrets only; base dev-env-secrets and static Secret
        # manifests are absent from every promoted render. No skip/xfail gate.
        for overlay in ("payu-sit", "payu-uat", "payu-preprod", "payu-prod"):
            with self.subTest(environment=overlay):
                result = self.render(
                    f"infrastructure/workloads/overlays/{overlay}"
                )
                self.assertEqual(0, result.returncode, result.stderr)
                documents = [
                    item
                    for item in yaml.safe_load_all(result.stdout)
                    if isinstance(item, dict)
                ]
                secrets = [
                    item for item in documents if item.get("kind") == "Secret"
                ]
                self.assertNotIn(
                    "dev-env-secrets",
                    [item["metadata"]["name"] for item in secrets],
                )
                for secret in secrets:
                    values = [
                        *secret.get("data", {}).values(),
                        *secret.get("stringData", {}).values(),
                    ]
                    for value in values:
                        self.assertNotIn("payu-dev", str(value).lower())

    def test_production_identity_has_no_test_users_or_inline_credentials(self) -> None:
        result = self.render("infrastructure/platform/identity/overlays/prod")
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertNotIn("payu-dev", result.stdout)
        documents = [
            item
            for item in yaml.safe_load_all(result.stdout)
            if isinstance(item, dict)
        ]
        realm_import = next(
            item for item in documents
            if item.get("kind") == "KeycloakRealmImport"
        )
        realm = realm_import["spec"]["realm"]
        self.assertEqual([], realm.get("users", []))
        expected_placeholders = {
            "payu-web-app": "PAYU_WEB_CLIENT_SECRET",
            "payu-backend": "PAYU_BACKEND_CLIENT_SECRET",
        }
        for client in realm.get("clients", []):
            client_id = client["clientId"]
            if client_id in expected_placeholders:
                self.assertEqual(
                    f"${{{expected_placeholders[client_id]}}}",
                    client.get("secret"),
                )
            else:
                self.assertNotIn("secret", client)
        placeholders = realm_import["spec"].get("placeholders", {})
        for placeholder in expected_placeholders.values():
            self.assertEqual(
                "payu-keycloak-client-secrets",
                placeholders[placeholder]["secret"]["name"],
            )
        vss = [
            item for item in documents
            if item.get("kind") == "VaultStaticSecret"
        ]
        self.assertEqual(
            {
                "payu-keycloak-admin",
                "payu-keycloak-db",
                "payu-keycloak-client-secrets",
            },
            {item["metadata"]["name"] for item in vss},
        )
        for item in vss:
            self.assertTrue(
                item["spec"]["path"].startswith("payu/prod/"),
                item["spec"]["path"],
            )
        self.assertEqual(
            [],
            [item for item in documents if item.get("kind") == "Secret"],
        )

    def test_promoted_database_pvc_fits_namespace_limit_range(self) -> None:
        limits = {
            item["metadata"]["namespace"]: item
            for item in load_documents(
                REPO_ROOT / "infrastructure/foundation/namespaces/base/limit-ranges.yaml"
            )
        }
        for environment, namespace in (
            ("sit", "payu-sit"),
            ("uat", "payu-uat"),
            ("preprod", "payu-preprod"),
            ("prod", "payu"),
        ):
            with self.subTest(environment=environment):
                result = self.render(
                    f"infrastructure/platform/data/overlays/{environment}"
                )
                self.assertEqual(0, result.returncode, result.stderr)
                cluster = next(
                    item
                    for item in yaml.safe_load_all(result.stdout)
                    if isinstance(item, dict)
                    and item.get("kind") == "Cluster"
                    and item.get("apiVersion", "").startswith("postgresql.cnpg.io/")
                )
                requested = int(cluster["spec"]["storage"]["size"].removesuffix("Gi"))
                pvc_limit = next(
                    entry
                    for entry in limits[namespace]["spec"]["limits"]
                    if entry["type"] == "PersistentVolumeClaim"
                )
                maximum = int(pvc_limit["max"]["storage"].removesuffix("Gi"))
                self.assertLessEqual(requested, maximum)

    def test_platform_network_policies_allow_kube_api_after_service_dnat(self) -> None:
        policy_path = (
            REPO_ROOT
            / "infrastructure/platform/data/overlays/common/network-policy-egress.yaml"
        )
        for policy in load_documents(policy_path):
            with self.subTest(policy=policy["metadata"]["name"]):
                self.assertTrue(
                    any(
                        rule.get("to") == [{"ipBlock": {"cidr": "10.0.0.0/8"}}]
                        and {"protocol": "TCP", "port": 6443}
                        in rule.get("ports", [])
                        for rule in policy["spec"]["egress"]
                    )
                )

    def test_promoted_datagrid_storage_is_not_smaller_than_memory(self) -> None:
        # Promoted envs (sit shown) run the standalone StatefulSet, same
        # successor as dev; memory request vs PVC storage request, Mi/Gi aware.
        def to_mib(value: str) -> int:
            if value.endswith("Gi"):
                return int(value.removesuffix("Gi")) * 1024
            return int(value.removesuffix("Mi"))

        result = self.render("infrastructure/platform/data/overlays/sit")
        self.assertEqual(0, result.returncode, result.stderr)
        cache = next(
            item
            for item in yaml.safe_load_all(result.stdout)
            if isinstance(item, dict)
            and item.get("kind") == "StatefulSet"
            and item.get("metadata", {}).get("name") == "payu-cache"
        )
        container = cache["spec"]["template"]["spec"]["containers"][0]
        memory = to_mib(container["resources"]["requests"]["memory"])
        storage = to_mib(
            cache["spec"]["volumeClaimTemplates"][0]["spec"]["resources"]["requests"][
                "storage"
            ]
        )
        self.assertGreaterEqual(storage, memory)

    def test_prod_cache_mtls_contract(self) -> None:
        # CACHE-PROD-MTLS-ENABLEMENT-001: prod workloads speak mTLS + Hot Rod
        # EXTERNAL against payu-cache:11222. The server truststore is the PEM
        # bundle (CA + client cert) required by truststore-realm; clients use
        # the Java-compatible keytool PKCS12 truststore.
        hotrod_services = {
            "account-service", "analytics-service", "api-portal-service",
            "auth-service", "backoffice-service", "billing-service",
            "cms-service", "compliance-service", "dispute-service",
            "fx-service", "gateway-service", "integration-service",
            "investment-service", "kyc-service", "lending-service",
            "loan-origination-process", "notification-service",
            "partner-service", "product-catalog-service",
            "promotion-service", "statement-service", "support-service",
            "transaction-service", "wallet-service",
        }

        def assert_mtls(workload, label):
            pod_spec = workload["spec"]["template"]["spec"]
            container = pod_spec["containers"][0]
            env = {e["name"]: e for e in container.get("env", [])}
            self.assertEqual(
                "true",
                env.get("PAYU_CACHE_HOTROD_USE_SSL", {}).get("value"),
                f"{label}: USE_SSL must be literal true",
            )
            self.assertEqual(
                "EXTERNAL",
                env.get("PAYU_CACHE_HOTROD_SASL_MECHANISM", {}).get("value"),
                f"{label}: SASL must be EXTERNAL for truststore-realm",
            )
            self.assertEqual(
                "developer",
                env.get("PAYU_CACHE_HOTROD_AUTH_USERNAME", {}).get("value"),
                f"{label}: auth username",
            )
            expected_refs = {
                "PAYU_CACHE_HOTROD_AUTH_PASSWORD": ("payu-cache-credentials", "password"),
                "PAYU_CACHE_HOTROD_TRUST_STORE_PASSWORD": ("payu-cache-client-tls", "truststore-password"),
                "PAYU_CACHE_HOTROD_KEY_STORE_PASSWORD": ("payu-cache-client-tls", "keystore-password"),
            }
            for name, (secret, key) in expected_refs.items():
                self.assertEqual(
                    {"secretKeyRef": {"name": secret, "key": key}},
                    env.get(name, {}).get("valueFrom"),
                    f"{label}: {name}",
                )
            self.assertEqual(
                "/var/run/payu-cache/tls/truststore.p12",
                env.get("PAYU_CACHE_HOTROD_TRUST_STORE_FILE_NAME", {}).get("value"),
                f"{label}: truststore file",
            )
            self.assertEqual(
                "/var/run/payu-cache/tls/keystore.p12",
                env.get("PAYU_CACHE_HOTROD_KEY_STORE_FILE_NAME", {}).get("value"),
                f"{label}: keystore file",
            )
            self.assertIn(
                env.get("PAYU_CACHE_HOTROD_SNI_HOST_NAME", {}).get("value"),
                ("payu-cache", "payu-cache.payu.svc.cluster.local"),
                f"{label}: SNI host",
            )
            volume = next(
                v for v in pod_spec.get("volumes", [])
                if v["name"] == "datagrid-client-tls"
            )
            self.assertEqual(
                "payu-cache-client-tls",
                volume["secret"]["secretName"],
                f"{label}: tls secret",
            )
            mount = next(
                m for m in container.get("volumeMounts", [])
                if m["name"] == "datagrid-client-tls"
            )
            self.assertEqual(
                "/var/run/payu-cache/tls",
                mount["mountPath"],
                f"{label}: tls mount",
            )

        result = self.render("infrastructure/workloads/overlays/payu-prod")
        self.assertEqual(0, result.returncode, result.stderr)
        root_workloads = [
            item for item in load_documents_from_text(result.stdout)
            if item.get("kind") == "Rollout"
            and item["metadata"]["name"] in hotrod_services
        ]
        self.assertEqual(
            hotrod_services - {"account-service"},
            {item["metadata"]["name"] for item in root_workloads},
        )
        for workload in root_workloads:
            assert_mtls(workload, workload["metadata"]["name"])

        for service in sorted(hotrod_services):
            with self.subTest(service=service):
                result = self.render(
                    f"infrastructure/workloads/overlays/payu-prod/{service}"
                )
                self.assertEqual(0, result.returncode, result.stderr)
                workload = next(
                    item for item in load_documents_from_text(result.stdout)
                    if item.get("kind") == "Rollout"
                    and item["metadata"]["name"] == service
                )
                assert_mtls(workload, service)

    def test_prod_cache_server_requires_mtls_and_vault_pem_templates(self) -> None:
        result = self.render("infrastructure/platform/data/overlays/prod")
        self.assertEqual(0, result.returncode, result.stderr)
        documents = load_documents_from_text(result.stdout)
        cache = next(
            item for item in documents
            if item.get("kind") == "StatefulSet"
            and item["metadata"]["name"] == "payu-cache"
        )
        config = next(
            item for item in documents
            if item.get("kind") == "ConfigMap"
            and item["metadata"]["name"] == "payu-cache-custom-config"
        )
        xml = config["data"]["infinispan.xml"]
        for token in (
            '<security-realm name="default">',
            "<truststore-realm/>",
            'require-ssl-client-auth="true"',
            'path="/etc/payu/cache/tls/server.pem"',
            'path="/etc/payu/cache/tls/truststore.pem"',
        ):
            self.assertIn(token, xml)
        pod_spec = cache["spec"]["template"]["spec"]
        volume = next(
            v for v in pod_spec["volumes"] if v["name"] == "cache-tls"
        )
        self.assertEqual(
            "payu-cache-server-tls", volume["secret"]["secretName"]
        )
        vss = next(
            item for item in documents
            if item.get("kind") == "VaultStaticSecret"
            and item["metadata"]["name"] == "payu-cache-server-tls"
        )
        templates = vss["spec"]["destination"]["transformation"]["templates"]
        self.assertEqual(
            '{{ get .Secrets "tls.crt" }}{{ get .Secrets "tls.key" }}',
            templates["server.pem"]["text"],
        )
        self.assertEqual(
            '{{ get .Secrets "ca.crt" }}{{ get .Secrets "client.crt" }}',
            templates["truststore.pem"]["text"],
        )

    def test_prod_workloads_render_argorollouts_bluegreen_with_analysis(self) -> None:
        # Production progressive delivery: the OpenShift GitOps RolloutManager
        # runs Argo Rollouts, every prod workload is a BlueGreen Rollout with a
        # post-promotion health AnalysisTemplate (auto-rollback on failure),
        # and HPAs target the Rollout scale subresource.
        manager = load_documents(
            REPO_ROOT
            / "infrastructure/platform/cicd/argocd/bootstrap/rollout-manager.yaml"
        )[0]
        self.assertEqual("RolloutManager", manager["kind"])
        self.assertEqual("openshift-gitops", manager["metadata"]["namespace"])
        self.assertFalse(manager["spec"]["namespaceScoped"])
        self.assertTrue(manager["spec"]["ha"]["enabled"])
        bootstrap = (
            REPO_ROOT / "infrastructure/platform/cicd/argocd/bootstrap/kustomization.yaml"
        ).read_text(encoding="utf-8")
        self.assertIn("rollout-manager.yaml", bootstrap)

        project_docs = load_documents(
            REPO_ROOT / "infrastructure/platform/cicd/argocd/projects/payu-projects.yaml"
        )
        prod_project = next(doc for doc in project_docs if doc["metadata"]["name"] == "payu")
        allowed = {
            (entry["group"], entry["kind"])
            for entry in prod_project["spec"]["namespaceResourceWhitelist"]
        }
        for kind in ("Rollout", "AnalysisTemplate", "AnalysisRun"):
            self.assertIn(("argoproj.io", kind), allowed)

        result = self.render("infrastructure/workloads/overlays/payu-prod")
        self.assertEqual(0, result.returncode, result.stderr)
        documents = load_documents_from_text(result.stdout)
        self.assertEqual(
            [],
            [doc["metadata"]["name"] for doc in documents if doc.get("kind") == "Deployment"],
        )
        rollouts = {
            doc["metadata"]["name"]: doc
            for doc in documents
            if doc.get("kind") == "Rollout"
        }
        self.assertEqual(29, len(rollouts))
        analysis_template = next(
            doc
            for doc in documents
            if doc.get("kind") == "AnalysisTemplate"
            and doc["metadata"]["name"] == "payu-rollout-health"
        )
        self.assertEqual(
            "{{args.url}}",
            analysis_template["spec"]["metrics"][0]["provider"]["web"]["url"],
        )
        for name, rollout in rollouts.items():
            self.assertEqual("argoproj.io/v1alpha1", rollout["apiVersion"])
            blue_green = rollout["spec"]["strategy"]["blueGreen"]
            self.assertEqual(name, blue_green["activeService"], name)
            self.assertFalse(blue_green["autoPromotionEnabled"], name)
            post = blue_green["postPromotionAnalysis"]
            self.assertEqual(
                [{"templateName": "payu-rollout-health"}],
                post["templates"],
                name,
            )
            self.assertTrue(
                post["args"][0]["value"].startswith(
                    f"http://{name}.payu.svc.cluster.local:8080/"
                ),
                name,
            )
        hpas = [doc for doc in documents if doc.get("kind") == "HorizontalPodAutoscaler"]
        self.assertTrue(hpas)
        for hpa in hpas:
            self.assertEqual(
                {"apiVersion": "argoproj.io/v1alpha1", "kind": "Rollout"},
                {
                    "apiVersion": hpa["spec"]["scaleTargetRef"]["apiVersion"],
                    "kind": hpa["spec"]["scaleTargetRef"]["kind"],
                },
                hpa["metadata"]["name"],
            )

        network_policy = next(
            doc
            for doc in documents
            if doc.get("kind") == "NetworkPolicy"
            and doc["metadata"]["name"] == "allow-rollout-analysis-ingress"
        )
        peer = network_policy["spec"]["ingress"][0]["from"][0]
        self.assertEqual(
            "openshift-gitops",
            peer["namespaceSelector"]["matchLabels"]["kubernetes.io/metadata.name"],
        )
        self.assertEqual(
            {"app.kubernetes.io/name": "argo-rollouts"},
            peer["podSelector"]["matchLabels"],
        )

        leaf = self.render("infrastructure/workloads/overlays/payu-prod/wallet-service")
        self.assertEqual(0, leaf.returncode, leaf.stderr)
        leaf_docs = load_documents_from_text(leaf.stdout)
        self.assertEqual(
            [],
            [doc["metadata"]["name"] for doc in leaf_docs if doc.get("kind") == "Deployment"],
        )
        self.assertEqual(
            ["wallet-service"],
            [
                doc["metadata"]["name"]
                for doc in leaf_docs
                if doc.get("kind") == "Rollout"
            ],
        )

        mesh = self.render("infrastructure/platform/mesh/overlays/payu")
        self.assertEqual(0, mesh.returncode, mesh.stderr)
        mesh_docs = load_documents_from_text(mesh.stdout)
        probe = next(
            doc
            for doc in mesh_docs
            if doc.get("kind") == "PeerAuthentication"
            and doc["metadata"]["name"] == "allow-rollout-analysis-and-router-8080"
        )
        self.assertEqual(
            "PERMISSIVE",
            probe["spec"]["portLevelMtls"]["8080"]["mode"],
        )
        authz = next(
            doc
            for doc in mesh_docs
            if doc.get("kind") == "AuthorizationPolicy"
            and doc["metadata"]["name"] == "allow-rollout-health-readiness"
        )
        self.assertIn("/actuator/health/readiness", authz["spec"]["rules"][0]["to"][0]["operation"]["paths"])

    def test_cnpg_uses_synchronous_quorum_rpo_zero(self) -> None:
        # ADR-0031 RPO=0: synchronous_commit=on + ANY 1 quorum + failover
        # quorum on the 3-instance CNPG clusters.
        base = load_documents(
            REPO_ROOT / "infrastructure/platform/data/cnpg/cnpg-cluster.yaml"
        )[0]
        ha_patch = load_documents(
            REPO_ROOT / "infrastructure/platform/data/overlays/common/ha-patch.yaml"
        )[0]
        for label, postgresql in (
            ("base", base["spec"]["postgresql"]),
            ("ha-patch", ha_patch["spec"]["postgresql"]),
        ):
            self.assertEqual("on", postgresql["parameters"]["synchronous_commit"], label)
            self.assertEqual(
                {
                    "method": "any",
                    "number": 1,
                    "dataDurability": "required",
                    "failoverQuorum": True,
                },
                postgresql["synchronous"],
                label,
            )
        result = self.render("infrastructure/platform/data/overlays/prod")
        self.assertEqual(0, result.returncode, result.stderr)
        cluster = next(
            doc for doc in load_documents_from_text(result.stdout)
            if doc.get("kind") == "Cluster"
            and doc["metadata"]["name"] == "payu-database"
        )
        self.assertEqual("on", cluster["spec"]["postgresql"]["parameters"]["synchronous_commit"])
        self.assertTrue(cluster["spec"]["postgresql"]["synchronous"]["failoverQuorum"])

    def test_no_env_or_base_renders_operator_infinispan_cr(self) -> None:
        # Loop 184 (PLAT-DATAGRID-BASE-001): standalone StatefulSet is the
        # topology in EVERY env (webhook-panic fallback made permanent);
        # the operator CR under data/base was dead manifest + false
        # "promoted path" claims and is deleted. Base must render no CR.
        for env in ("dev", "sit", "uat", "preprod", "prod"):
            with self.subTest(env=env):
                result = self.render(f"infrastructure/platform/data/overlays/{env}")
                self.assertEqual(0, result.returncode, result.stderr)
                documents = load_documents_from_text(result.stdout)
                self.assertNotIn("Infinispan", [item.get("kind") for item in documents])
                self.assertTrue(
                    any(
                        item.get("kind") == "StatefulSet"
                        and item.get("metadata", {}).get("name") == "payu-cache"
                        for item in documents
                    ),
                    f"{env}: payu-cache StatefulSet missing",
                )

        common_result = self.render("infrastructure/platform/data/overlays/common")
        self.assertEqual(0, common_result.returncode, common_result.stderr)

        base_result = self.render("infrastructure/platform/data/base")
        self.assertEqual(0, base_result.returncode, base_result.stderr)
        base_documents = load_documents_from_text(base_result.stdout)
        self.assertNotIn("Infinispan", [item.get("kind") for item in base_documents])

    def test_dev_datagrid_is_plain_standalone_without_operator_cr(self) -> None:
        # Dev deliberately skips the operator Infinispan CR (webhook panic,
        # overlays/dev/kustomization.yaml) and serves plain Hot Rod via the
        # standalone StatefulSet. The old NON_XA transaction intent is
        # superseded by the Redis RESP path for atomic ops (VelocityGuard Lua,
        # redis-standalone) - not carried into the standalone XML.
        result = self.render("infrastructure/platform/data/overlays/dev")
        self.assertEqual(0, result.returncode, result.stderr)
        documents = load_documents_from_text(result.stdout)
        self.assertNotIn("Infinispan", [item.get("kind") for item in documents])
        cache = next(
            item
            for item in documents
            if item.get("kind") == "StatefulSet"
            and item.get("metadata", {}).get("name") == "payu-cache"
        )
        pod_spec = cache["spec"]["template"]["spec"]
        self.assertEqual(
            "quay.io/infinispan/server:16.2.1",
            pod_spec["containers"][0]["image"],
        )
        for volume in pod_spec["volumes"]:
            self.assertTrue(
                "configMap" in volume or "emptyDir" in volume,
                f"unexpected volume source in dev cache: {volume}",
            )
        cache_config = next(
            item
            for item in documents
            if item.get("kind") == "ConfigMap"
            and item.get("metadata", {}).get("name") == "payu-cache-custom-config"
        )
        self.assertIn(
            '<distributed-cache name="payu"',
            cache_config["data"]["infinispan.xml"],
        )

    def test_security_controls_remain_enforced_during_acs_migration(self) -> None:
        policy_root = REPO_ROOT / "infrastructure/platform/security/kyverno/policies"
        kustomization = load_documents(policy_root / "kustomization.yaml")[0]
        resources = set(kustomization.get("resources", []))
        required_until_acs_enforcement_is_proven = {
            "disallow-root-user.yaml",
            "disallow-host-namespaces.yaml",
            "require-approved-registry.yaml",
            "require-labels.yaml",
            "readonly-root-filesystem.yaml",
        }
        self.assertTrue(required_until_acs_enforcement_is_proven <= resources)
        # Kyverno Enforce is the current signature admission (8948b5237);
        # ACS signed-image verification is unfinished
        # (DEVSECOPS_ARCHITECTURE.md:789), so the boundary overlap with ACS
        # remains unresolved until that proof lands.
        self.assertIn("require-cosign-signature.yaml", resources)
        cosign_policy = load_documents(
            policy_root / "require-cosign-signature.yaml"
        )[0]
        self.assertEqual(
            "Enforce", cosign_policy["spec"]["validationFailureAction"]
        )

    def test_admission_policies_are_enforced_with_documented_exclusions(self) -> None:
        # Audit->Enforce deliberate since 8948b5237 (operator installs in
        # promotion namespaces); some policies carry broad exclusions
        # (e.g. require-labels whole-namespace) - recorded here, not hidden.
        policies = REPO_ROOT / "infrastructure/platform/security/kyverno/policies"
        for filename in (
            "disallow-root-user.yaml",
            "require-approved-registry.yaml",
            "require-labels.yaml",
            "disallow-host-namespaces.yaml",
        ):
            with self.subTest(policy=filename):
                policy = load_documents(policies / filename)[0]
                self.assertEqual("Enforce", policy["spec"]["validationFailureAction"])

    def test_rhacs_central_lets_the_operator_own_persistence(self) -> None:
        kustomization = load_documents(
            REPO_ROOT / "infrastructure/platform/security/acs/kustomization.yaml"
        )[0]
        self.assertNotIn("rhacs-pvc.yaml", kustomization.get("resources", []))
        self.assertNotIn("rhacs-secrets.yaml", kustomization.get("resources", []))

        central = load_documents(
            REPO_ROOT / "infrastructure/platform/security/acs/rhacs.yaml"
        )[0]
        self.assertTrue(central["spec"]["central"]["exposure"]["route"]["enabled"])
        self.assertEqual(
            "payu-central-serving-tls",
            central["spec"]["central"]["defaultTLSSecret"]["name"],
        )
        self.assertNotIn("persistence", central["spec"]["central"])
        scanner_pvc = central["spec"]["scannerV4"]["db"]["persistence"][
            "persistentVolumeClaim"
        ]
        self.assertEqual("gp3-csi", scanner_pvc["storageClassName"])
        self.assertEqual("50Gi", scanner_pvc["size"])

    def test_kyverno_controllers_are_highly_available(self) -> None:
        values_path = REPO_ROOT / "infrastructure/platform/security/kyverno/values.yaml"
        values = load_documents(values_path)[0]
        self.assertNotIn(": latest", values_path.read_text(encoding="utf-8"))
        for controller in (
            "admissionController",
            "backgroundController",
            "cleanupController",
            "reportsController",
        ):
            with self.subTest(controller=controller):
                self.assertGreaterEqual(values[controller]["replicas"], 2)

    def test_kyverno_chart_is_kubernetes_133_compatible(self) -> None:
        kustomization = load_documents(
            REPO_ROOT / "infrastructure/platform/security/kyverno/kustomization.yaml"
        )[0]
        self.assertEqual("3.8.2", kustomization["helmCharts"][0]["version"])

    def test_kyverno_allows_openshift_to_assign_uid(self) -> None:
        values = load_documents(
            REPO_ROOT / "infrastructure/platform/security/kyverno/values.yaml"
        )[0]
        contexts = (
            values["admissionController"]["initContainer"]["securityContext"],
            values["admissionController"]["container"]["securityContext"],
            values["backgroundController"]["securityContext"],
            values["cleanupController"]["securityContext"],
            values["reportsController"]["securityContext"],
            values["crds"]["migration"]["securityContext"],
            values["webhooksCleanup"]["securityContext"],
            values["test"]["securityContext"],
        )
        for context in contexts:
            self.assertIsNone(context["runAsUser"])
            self.assertIsNone(context["runAsGroup"])

    def test_secured_cluster_uses_standard_roxctl_init_bundle(self) -> None:
        secured_cluster = load_documents(
            REPO_ROOT / "infrastructure/platform/security/acs/rhacs.yaml"
        )[1]
        self.assertNotIn("registrationSecret", secured_cluster["spec"])

    def test_rhacs_admission_is_enabled_after_policy_validation(self) -> None:
        # Promoted 2026-12-26 (PLAT-RHACS-ADMISSION-001): Central reported
        # PolicyValidated=True for the PayU privileged-container policy (only
        # enforced policy; scoped sit/uat/preprod/payu) and default policies
        # carry no enforcement actions. Manifest + pin flip together.
        documents = load_documents(
            REPO_ROOT / "infrastructure/platform/security/acs/rhacs.yaml"
        )
        secured_cluster = next(item for item in documents if item["kind"] == "SecuredCluster")
        admission = secured_cluster["spec"]["admissionControl"]
        self.assertEqual("Enabled", admission["enforcement"])
        self.assertEqual("Fail", admission["failurePolicy"])
        self.assertEqual("BreakGlassAnnotation", admission["bypass"])
        self.assertNotIn("listenOnCreates", admission)
        self.assertNotIn("listenOnUpdates", admission)
        self.assertNotIn("listenOnEvents", admission)

    def test_rhacs_ci_tasks_use_short_lived_projected_identity(self) -> None:
        tekton_root = REPO_ROOT / "infrastructure/platform/cicd/tekton"
        task_file = (
            tekton_root / "tasks/rhacs-tasks.yaml"
        ).read_text(encoding="utf-8")
        self.assertNotIn("ROX_ADMIN_PASSWORD", task_file)
        self.assertNotIn("rox-admin-password", task_file)
        self.assertNotIn("ROX_API_TOKEN", task_file)
        self.assertNotIn("roxctl-api-token", task_file)
        self.assertEqual(3, task_file.count("audience: central.stackrox.io"))
        self.assertEqual(3, task_file.count("expirationSeconds: 600"))
        self.assertEqual(
            3,
            task_file.count("--token-file /var/run/rhacs-identity/token"),
        )
        rhacs_tasks = load_documents(tekton_root / "tasks/rhacs-tasks.yaml")
        deployment_check = next(
            task for task in rhacs_tasks
            if task["metadata"]["name"] == "rhacs-deployment-check"
        )
        self.assertIn(
            "set -euo pipefail",
            deployment_check["spec"]["steps"][0]["script"],
        )
        self.assertNotIn("INSECURE_SKIP_TLS_VERIFY", task_file)
        self.assertNotIn("--insecure", task_file)
        self.assertNotIn("|| true", task_file)
        self.assertNotIn("Continuing build", task_file)
        self.assertNotIn("Pipeline continues", task_file)
        self.assertIn("--ca /var/run/rhacs-ca/ca.pem", task_file)
        self.assertIn("central.stackrox.svc:443", task_file)

        # Loop 186 (CICD-RHACS-TOKEN-001 in-repo scope): BOTH deployed
        # copies carry the identical projected-token shape (L-526 drift
        # guard), the scan swallow is gone, the rhacs-ci SA exists and is
        # bound on every example PipelineRun, and the long-lived-token
        # ExternalSecret is deleted. Live Central M2M config + Vault
        # revocation remain ops residuals (see TODOS row).
        catalog_text = (
            tekton_root / "catalog/rhacs-tasks.yaml"
        ).read_text(encoding="utf-8")
        self.assertEqual(task_file, catalog_text, "rhacs task copies drifted")
        for text in (task_file, catalog_text):
            self.assertNotIn("roxctl-api-token", text)
            self.assertEqual(3, text.count("audience: central.stackrox.io"))
            self.assertEqual(3, text.count("expirationSeconds: 600"))
            self.assertNotIn("non-blocking", text)
            self.assertNotIn("continuing", text.lower())
        self.assertIn("set -euo pipefail", task_file)
        # Swallow removal scoped to the SCAN task: rhacs-image-check keeps
        # its set+e status capture because it must write the Tekton result
        # (PASS/FAIL) before exiting 1 — fail-closed either way.
        scan_task = next(
            task for task in load_documents(tekton_root / "tasks/rhacs-tasks.yaml")
            if task["metadata"]["name"] == "rhacs-image-scan"
        )
        scan_script = scan_task["spec"]["steps"][0]["script"]
        self.assertNotIn("set +e", scan_script)
        self.assertIn("set -euo pipefail", scan_script)

        for task_doc in load_documents(tekton_root / "tasks/rhacs-tasks.yaml"):
            volumes = task_doc["spec"].get("volumes", [])
            identity = next(
                (v for v in volumes if v["name"] == "rhacs-identity"), None
            )
            self.assertIsNotNone(identity, task_doc["metadata"]["name"])
            projected = identity["projected"]["sources"][0]["serviceAccountToken"]
            self.assertEqual(
                {
                    "audience": "central.stackrox.io",
                    "expirationSeconds": 600,
                    "path": "token",
                },
                projected,
            )

        sa = load_documents(tekton_root / "catalog/rhacs-ci-sa.yaml")[0]
        self.assertEqual("ServiceAccount", sa["kind"])
        self.assertEqual("rhacs-ci", sa["metadata"]["name"])
        self.assertEqual("payu-cicd", sa["metadata"]["namespace"])
        # Loop 186 audit: automount must stay ON — sibling tasks in the
        # same PipelineRun read the SA token mount (promote-image, oc tasks).
        self.assertTrue(sa.get("automountServiceAccountToken", True))

        secret_docs = load_documents(
            REPO_ROOT / "infrastructure/platform/security/acs/rhacs-secrets.yaml"
        )
        self.assertNotIn(
            "roxctl-api-token",
            [d["metadata"]["name"] for d in secret_docs],
        )

        bindings = load_documents(
            REPO_ROOT
            / "infrastructure/foundation/namespaces/base/cicd-image-push-rolebindings.yaml"
        )
        for binding in bindings:
            subjects = {
                (s["kind"], s["name"], s.get("namespace"))
                for s in binding.get("subjects", [])
            }
            self.assertIn(
                ("ServiceAccount", "rhacs-ci", "payu-cicd"),
                subjects,
                f"{binding['metadata']['namespace']}: rhacs-ci missing from image-builder subjects",
            )

        run_files = sorted((tekton_root / "pipeline-runs").glob("*.yaml"))
        self.assertTrue(run_files)
        for run_file in run_files:
            with self.subTest(run_file=run_file.name):
                run_doc = load_documents(run_file)[0]
                self.assertEqual(
                    "rhacs-ci",
                    run_doc["spec"].get("taskRunTemplate", {}).get("serviceAccountName"),
                )

        kustomization = load_documents(tekton_root / "kustomization.yaml")[0]
        self.assertIn("rhacs-central-ca.yaml", kustomization["resources"])
        self.assertIn("catalog/rhacs-ci-sa.yaml", kustomization["resources"])
        ca_config = load_documents(tekton_root / "rhacs-central-ca.yaml")[0]
        self.assertEqual("ConfigMap", ca_config["kind"])
        self.assertIn("BEGIN CERTIFICATE", ca_config["data"]["ca.pem"])


    def test_rhacs_blocks_privileged_workloads_outside_dev(self) -> None:
        policies = load_documents(
            REPO_ROOT / "infrastructure/platform/security/acs/security-policies.yaml"
        )
        privileged = next(
            item for item in policies
            if item["metadata"]["name"] == "payu-block-privileged-containers"
        )
        spec = privileged["spec"]
        self.assertFalse(spec["disabled"])
        self.assertEqual(["DEPLOY"], spec["lifecycleStages"])
        self.assertTrue(
            {
                "FAIL_DEPLOYMENT_CREATE_ENFORCEMENT",
                "FAIL_DEPLOYMENT_UPDATE_ENFORCEMENT",
                "SCALE_TO_ZERO_ENFORCEMENT",
            }
            <= set(spec["enforcementActions"])
        )
        self.assertEqual(
            {"payu-sit", "payu-uat", "payu-preprod", "payu"},
            {scope["namespace"] for scope in spec["scope"]},
        )

    def test_compliance_scan_binds_cis_and_pci_profiles(self) -> None:
        # Successor of the deleted cis-scan.yaml (8948b5237): ScanSetting and
        # ScanSettingBinding live in scans.yaml with top-level fields (the CRD
        # prunes a spec wrapper). PLAT-CIS-PCI-001 re-binds the PCI-DSS
        # profiles for the payment platform alongside CIS.
        documents = load_documents(
            REPO_ROOT
            / "infrastructure/platform/security/compliance-operator/scans.yaml"
        )
        scan_setting = next(
            doc for doc in documents if doc.get("kind") == "ScanSetting"
        )
        binding = next(
            doc for doc in documents if doc.get("kind") == "ScanSettingBinding"
        )
        self.assertFalse(scan_setting["autoApplyRemediations"])
        self.assertEqual("0 3 * * 1", scan_setting["schedule"])
        self.assertEqual("payu-weekly", scan_setting["metadata"]["name"])
        profiles = {
            (profile["kind"], profile["name"]) for profile in binding["profiles"]
        }
        self.assertEqual(
            {
                ("Profile", "ocp4-cis-node"),
                ("TailoredProfile", "payu-cis"),
                ("TailoredProfile", "payu-pci"),
                ("Profile", "ocp4-pci-dss-node-4-0"),
            },
            profiles,
        )
        self.assertEqual("payu-weekly", binding["settingsRef"]["name"])

        tailored_docs = load_documents(
            REPO_ROOT
            / "infrastructure/platform/security/compliance-operator/tailored-cis.yaml"
        )
        by_name = {d["metadata"]["name"]: d for d in tailored_docs}
        self.assertEqual("ocp4-cis", by_name["payu-cis"]["spec"]["extends"])
        self.assertEqual("ocp4-pci-dss-4-0", by_name["payu-pci"]["spec"]["extends"])
        self.assertEqual(
            ["ocp4-openshift-api-server-audit-log-path"],
            [r["name"] for r in by_name["payu-cis"]["spec"]["disableRules"]],
        )
        self.assertEqual(
            [
                "ocp4-openshift-api-server-audit-log-path",
                "ocp4-ocp-idp-no-htpasswd",
            ],
            [r["name"] for r in by_name["payu-pci"]["spec"]["disableRules"]],
        )

    def test_logging_operators_use_supported_channels_and_namespaces(self) -> None:
        documents = load_documents(
            REPO_ROOT
            / "infrastructure/platform/observability/logging/logging-operator.yaml"
        )
        subscriptions = {
            document["metadata"]["name"]: document
            for document in documents
            if document["kind"] == "Subscription"
        }
        self.assertEqual({"openshift-logging", "loki-operator"}, set(subscriptions))
        for sub in subscriptions.values():
            self.assertEqual("stable-6.6", sub["spec"]["channel"])
        groups = [d for d in documents if d["kind"] == "OperatorGroup"]
        self.assertEqual(1, len(groups))
        self.assertNotIn("targetNamespaces", groups[0]["spec"])

    def test_cluster_operators_does_not_declare_pipelines_subscription(self) -> None:
        # OCP pre-installs Subscription `openshift-pipelines-operator` (package
        # openshift-pipelines-operator-rh, channel pipelines-1.18, snapshot
        # catalog). A repo-declared `-rh` subscription from redhat-operators
        # with channel `latest` (v1.21+, unsatisfiable on OCP 4.22 whose
        # preinstalled CSV is v1.18.1) ResolutionFailed-poisons OLM resolution
        # for the whole openshift-operators namespace (verified live
        # 2026-12-13: CNPG/datagrid/amq-streams/ESO all failed until the live
        # sub was deleted). Pinning channel=pipelines-1.18 does not fix it:
        # that channel does not exist in the redhat-operators catalog.
        documents = load_documents(
            REPO_ROOT / "infrastructure/foundation/cluster-operators/subscriptions.yaml"
        )
        subscriptions = [d for d in documents if d.get("kind") == "Subscription"]
        self.assertGreater(len(subscriptions), 5)
        self.assertNotIn(
            "openshift-pipelines-operator-rh",
            {s["metadata"]["name"] for s in subscriptions},
        )
        self.assertNotIn(
            "openshift-pipelines-operator-rh",
            {s["spec"]["name"] for s in subscriptions},
        )
        pipelines_operator = load_documents(
            REPO_ROOT / "infrastructure/platform/cicd/pipelines-operator.yaml"
        )[0]
        self.assertEqual("Subscription", pipelines_operator["kind"])
        self.assertEqual("openshift-operators", pipelines_operator["metadata"]["namespace"])
        self.assertEqual("pipelines-1.25", pipelines_operator["spec"]["channel"])
        self.assertEqual("openshift-pipelines-operator-rh", pipelines_operator["spec"]["name"])

    def test_payu_dev_root_overlay_wires_auth_service_web_client_secret(self) -> None:
        # The direct-apply path (root payu-dev overlay) must wire the
        # web client secret into auth-service exactly like the
        # per-service overlay does (E2E-CLIENTSECRET-001): without it
        # webClientSecret resolves empty and Keycloak rejects the
        # authorization-code exchange with 401 (browser login broken,
        # proven live 2026-12-13 via web-app/auth-service logs).
        result = self.render("infrastructure/workloads/overlays/payu-dev")
        self.assertEqual(0, result.returncode, result.stderr)
        documents = [d for d in yaml.safe_load_all(result.stdout) if isinstance(d, dict)]
        auth = next(
            d for d in documents
            if d.get("kind") == "Deployment" and d["metadata"]["name"] == "auth-service"
        )
        env = {
            entry["name"]: entry
            for entry in auth["spec"]["template"]["spec"]["containers"][0].get("env", [])
        }
        self.assertIn("PAYU_KEYCLOAK_WEB_CLIENT_ID", env)
        self.assertEqual("payu-web-app", env["PAYU_KEYCLOAK_WEB_CLIENT_ID"]["value"])
        self.assertIn("PAYU_KEYCLOAK_WEB_CLIENT_SECRET", env)
        ref = env["PAYU_KEYCLOAK_WEB_CLIENT_SECRET"]["valueFrom"]["secretKeyRef"]
        self.assertEqual("payu-keycloak-client-secrets", ref["name"])
        self.assertEqual("payu-web-client-secret", ref["key"])

    def _payu_dev_root_deployments(self) -> dict:
        result = self.render("infrastructure/workloads/overlays/payu-dev")
        self.assertEqual(0, result.returncode, result.stderr)
        documents = [d for d in yaml.safe_load_all(result.stdout) if isinstance(d, dict)]
        return {
            d["metadata"]["name"]: d
            for d in documents
            if d.get("kind") == "Deployment"
        }

    def _deployment_env(self, deployments: dict, name: str) -> dict:
        containers = deployments[name]["spec"]["template"]["spec"]["containers"]
        return {e["name"]: e for e in containers[0].get("env", [])}

    def test_payu_dev_root_overlay_wires_webapp_ws_ticket_secret(self) -> None:
        # WEB-OS-008: the BFF ws-ticket route 500s without WS_TICKET_SECRET
        # (route unit test pins the fail-closed branch). The per-service
        # web-app overlay wires it from payu-secrets; the root direct-apply
        # overlay must carry the same secretKeyRef (no plaintext value) or
        # analytics live-update stays broken on dev.
        env = self._deployment_env(
            self._payu_dev_root_deployments(), "web-app"
        )
        self.assertIn("WS_TICKET_SECRET", env)
        entry = env["WS_TICKET_SECRET"]
        self.assertNotIn("value", entry)
        ref = entry["valueFrom"]["secretKeyRef"]
        self.assertEqual("payu-secrets", ref["name"])
        self.assertEqual("WS_TICKET_SECRET", ref["key"])
        self.assertEqual(
            "wss://analytics-ws.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com",
            env["WS_URL"]["value"],
        )

    def test_payu_dev_root_overlay_wires_account_health_and_kyc_keycloak_url(
        self,
    ) -> None:
        # ROOT-OVERLAY-DRIFT-001 audit residuals that change runtime
        # behavior on the root direct-apply path: account-service health
        # details (per-service intent vs container-profile default) and
        # kyc-service KEYCLOAK_URL (jwt_auth fails closed without it;
        # missing on BOTH surfaces because dev-oidc had no kyc target).
        deployments = self._payu_dev_root_deployments()
        account_env = self._deployment_env(deployments, "account-service")
        self.assertEqual(
            "always",
            account_env["MANAGEMENT_ENDPOINT_HEALTH_SHOW_DETAILS"]["value"],
        )
        kyc_env = self._deployment_env(deployments, "kyc-service")
        self.assertNotIn("OIDC_ISSUER", kyc_env)
        self.assertEqual(
            "http://payu-keycloak-service.payu-sso.svc.cluster.local:8080",
            kyc_env["KEYCLOAK_URL"]["value"],
        )
        self.assertEqual(
            "http://dukcapil-simulator:8080/api/v1",
            kyc_env["DUKCAPIL_URL"]["value"],
        )

    def test_logging_bundle_contains_no_placeholder_storage(self) -> None:
        root = REPO_ROOT / "infrastructure/platform/observability/logging"
        kustomization = load_documents(root / "kustomization.yaml")[0]
        self.assertEqual(
            {
                "logging-namespace.yaml",
                "logging-operator.yaml",
                "lokistack-obc.yaml",
                "lokistack.yaml",
                "cluster-logging-rbac.yaml",
                "clusterlogforwarder.yaml",
            },
            set(kustomization.get("resources", [])),
        )
        self.assertNotIn("secretGenerator", kustomization)
        self.assertFalse((root / "lokistack-storage-secret.yaml").exists())
        self.assertFalse((root / "lokistack-token-secret.yaml").exists())

    def test_canonical_build_pipeline_delegates_signing_to_chains(self) -> None:
        # Canonical pipeline delegates SLSA signing to Tekton Chains
        # (DEVSECOPS_ARCHITECTURE.md:311). Per-service pipelines (ADR-0066)
        # deliberately keypair-sign via the cosign-sign task; Chains-only
        # migration is unfinished (DEVSECOPS_ARCHITECTURE.md:789: Rekor, key
        # backup/rotation, SBOM retention, admission verification pending).
        pipeline = load_documents(
            REPO_ROOT / "infrastructure/platform/cicd/tekton/build-pipeline.yaml"
        )[0]
        self.assertNotIn(
            "signing-secrets",
            {workspace["name"] for workspace in pipeline["spec"]["workspaces"]},
        )
        self.assertNotIn(
            "sign-image",
            {task["name"] for task in pipeline["spec"]["tasks"]},
        )

        tekton_root = REPO_ROOT / "infrastructure/platform/cicd/tekton"
        # Deployed webhook entrypoint must not carry keypair signing
        # secrets; example PipelineRuns legitimately bind signing-secrets
        # under the ADR-0066 per-service model.
        trigger = load_documents(
            tekton_root / "triggers/git-webhook-trigger.yaml"
        )[0]
        run_spec = trigger["spec"]["resourcetemplates"][0]["spec"]
        self.assertNotIn(
            "signing-secrets",
            {workspace["name"] for workspace in run_spec["workspaces"]},
        )

        # Consumer-visible contract: every per-service Pipeline binds the
        # cosign-sign task, and the root kustomization (which deploys those
        # pipelines) must deploy the Task definition — otherwise submission
        # fails CouldntGetTask. The catalog copy alone is not deployed by
        # any Argo application, so it does not count as resolution.
        consumers = []
        pipeline_count = 0
        for path in sorted((tekton_root / "pipelines/per-service").glob("*.yaml")):
            for document in load_documents(path):
                if document.get("kind") != "Pipeline":
                    continue
                pipeline_count += 1
                for task in document.get("spec", {}).get("tasks") or []:
                    if (task.get("taskRef") or {}).get("name") == "cosign-sign":
                        consumers.append(path.name)
        self.assertEqual(
            pipeline_count,
            len(set(consumers)),
            "every per-service Pipeline must bind cosign-sign",
        )

        root_kustomization = load_documents(tekton_root / "kustomization.yaml")[0]
        self.assertIn(
            "tasks/cosign-task.yaml",
            root_kustomization.get("resources") or [],
            "root kustomization must deploy the cosign-sign task",
        )
        task_names = {
            (document.get("metadata") or {}).get("name")
            for document in load_documents(tekton_root / "tasks/cosign-task.yaml")
            if document.get("kind") == "Task"
        }
        self.assertIn("cosign-sign", task_names)

    def test_unauthenticated_webhook_trigger_is_not_deployed(self) -> None:
        root = REPO_ROOT / "infrastructure/platform/cicd/tekton"
        kustomization = load_documents(root / "kustomization.yaml")[0]
        self.assertNotIn(
            "triggers/git-webhook-trigger.yaml",
            kustomization["resources"],
        )
        self.assertNotIn(
            "triggers/tekton-triggers-rbac.yaml",
            kustomization["resources"],
        )

    def test_opencost_is_internal_and_verifies_thanos_tls(self) -> None:
        root = REPO_ROOT / "infrastructure/platform/cost/opencost"
        kustomization = load_documents(root / "kustomization.yaml")[0]
        resources = set(kustomization["resources"])
        self.assertNotIn("route.yaml", resources)
        self.assertIn("service-ca.yaml", resources)

        documents = load_documents(root / "opencost-generated.yaml")
        self.assertFalse(
            any(document.get("kind") == "Secret" for document in documents),
            "generated OpenCost bundle must not contain credential material",
        )
        deployment = next(
            document for document in documents if document.get("kind") == "Deployment"
        )
        container = deployment["spec"]["template"]["spec"]["containers"][0]
        env = {entry["name"]: entry.get("value") for entry in container["env"]}
        self.assertEqual("false", env["INSECURE_SKIP_VERIFY"])
        self.assertEqual("false", env["MCP_SERVER_ENABLED"])
        self.assertEqual("true", env["KUBE_RBAC_PROXY_ENABLED"])
        self.assertNotIn("DB_BEARER_TOKEN", env)
        self.assertEqual("/var/run/configmaps/service-ca/service-ca.crt", env["SSL_CERT_FILE"])
        mounts = {mount["name"]: mount["mountPath"] for mount in container["volumeMounts"]}
        self.assertEqual("/var/configs", mounts["pricing-config"])

        rbac_documents = load_documents(root / "rbac.yaml")
        self.assertFalse(
            any(
                document.get("kind") == "Secret"
                and document.get("type") == "kubernetes.io/service-account-token"
                for document in rbac_documents
            )
        )

    def test_rhtas_production_dependencies_are_ha_and_durable(self) -> None:
        root = REPO_ROOT / "infrastructure/platform/security/rhtas"
        kustomization = load_documents(root / "kustomization.yaml")[0]
        resources = set(kustomization["resources"])
        self.assertIn("postgresql.yaml", resources)
        self.assertIn("redis-ha.yaml", resources)
        self.assertIn("securesign-ha.yaml", resources)

        postgres = load_documents(root / "postgresql.yaml")[0]
        self.assertEqual("Cluster", postgres["kind"])
        self.assertGreaterEqual(postgres["spec"]["instances"], 3)
        self.assertEqual("gp3-csi", postgres["spec"]["storage"]["storageClass"])
        self.assertIn("@sha256:", postgres["spec"]["imageName"])

        credentials = load_documents(root / "credentials-request.yaml")
        self.assertEqual(2, len(credentials))
        by_secret = {
            item["spec"]["secretRef"]["name"]: item
            for item in credentials
        }
        self.assertEqual(
            {"rhtas-aws-credentials", "rhtas-postgres-aws-credentials"},
            set(by_secret),
        )
        rekor_resources = str(
            by_secret["rhtas-aws-credentials"]["spec"]["providerSpec"]["statementEntries"]
        )
        postgres_resources = str(
            by_secret["rhtas-postgres-aws-credentials"]["spec"]["providerSpec"]["statementEntries"]
        )
        self.assertNotIn("backups", rekor_resources)
        self.assertNotIn("rhtas-339712853697", postgres_resources)
        self.assertNotIn("s3:DeleteObject", rekor_resources)

        redis_documents = load_documents(root / "redis-ha.yaml")
        redis = next(item for item in redis_documents if item["kind"] == "StatefulSet")
        self.assertGreaterEqual(redis["spec"]["replicas"], 3)
        image = redis["spec"]["template"]["spec"]["containers"][0]["image"]
        self.assertTrue(image.startswith("registry.redhat.io/"))
        self.assertIn("@sha256:", image)

        securesign = load_documents(root / "securesign-ha.yaml")[0]
        self.assertEqual("Securesign", securesign["kind"])
        for component in ("rekor", "fulcio", "ctlog", "tuf", "tsa"):
            self.assertGreaterEqual(securesign["spec"][component]["replicas"], 3)
        self.assertFalse(securesign["spec"]["trillian"]["database"]["create"])
        self.assertFalse(securesign["spec"]["rekor"]["searchIndex"]["create"])
        self.assertTrue(securesign["spec"]["tuf"]["pvc"]["retain"])

        network_policy = load_documents(root / "network-policies.yaml")[0]
        operator_ingress = next(
            rule
            for rule in network_policy["spec"]["ingress"]
            if any(port.get("port") == 3000 for port in rule.get("ports", []))
        )
        self.assertEqual(
            "openshift-operators",
            operator_ingress["from"][0]["namespaceSelector"]["matchLabels"]
            ["kubernetes.io/metadata.name"],
        )
        self.assertEqual(
            "operator-controller-manager",
            operator_ingress["from"][0]["podSelector"]["matchLabels"]
            ["control-plane"],
        )
        chains_ingress = next(
            rule
            for rule in network_policy["spec"]["ingress"]
            if any(
                source.get("namespaceSelector", {})
                .get("matchLabels", {})
                .get("kubernetes.io/metadata.name")
                == "openshift-pipelines"
                for source in rule.get("from", [])
            )
        )
        self.assertEqual(
            "tekton-chains-controller",
            chains_ingress["from"][0]["podSelector"]["matchLabels"]["app"],
        )
        self.assertEqual([{"protocol": "TCP", "port": 3000}], chains_ingress["ports"])
    def test_messaging_kafka_policies_allow_unrestricted_egress(self) -> None:
        # KAFKA-QUORUM-001: `allow-kafka-platform` egress with a
        # namespaceSelector->openshift-dns :53 rule blackholed DNS for
        # Strimzi pods on OVN-Kubernetes (pod-IP OK, ClusterIP FAIL),
        # crashing brokers 25h+. KAFKA-UAT-001 matches the same
        # signature. OVN-K cannot enforce fine-grained egress
        # (L-188; wazuh Ingress-only; logging/api-egress `- {}`).
        overlays = (
            "infrastructure/platform/messaging/overlays/sit",
            "infrastructure/platform/messaging/overlays/uat",
            "infrastructure/platform/messaging/overlays/preprod",
            "infrastructure/platform/messaging/overlays/prod",
        )
        names = (
            "allow-kafka-platform",
            "allow-amq-platform",
            "allow-kafka-console-platform",
        )
        for overlay in overlays:
            with self.subTest(overlay=overlay):
                result = self.render(overlay)
                self.assertEqual(0, result.returncode, result.stderr)
                policies = {
                    item["metadata"]["name"]: item
                    for item in load_documents_from_text(result.stdout)
                    if item.get("kind") == "NetworkPolicy"
                }
                for name in names:
                    with self.subTest(policy=name):
                        policy = policies[name]
                        self.assertIn({}, policy["spec"]["egress"])
                        for rule in policy["spec"]["egress"]:
                            ports = rule.get("ports", [])
                            self.assertNotIn(
                                {"protocol": "UDP", "port": 53}, ports
                            )
                            self.assertNotIn(
                                {"protocol": "TCP", "port": 53}, ports
                            )

    def test_dev_messaging_has_no_kafka_egress_policy(self) -> None:
        # Differential evidence for KAFKA-QUORUM-001: dev (no policy)
        # stayed healthy while sit/uat/preprod (policy) lost DNS.
        result = self.render(
            "infrastructure/platform/messaging/overlays/payu-dev"
        )
        self.assertEqual(0, result.returncode, result.stderr)
        names = {
            item["metadata"]["name"]
            for item in load_documents_from_text(result.stdout)
            if item.get("kind") == "NetworkPolicy"
        }
        self.assertNotIn("allow-kafka-platform", names)

    def test_no_mesh_manifest_defines_istio_system_peer_authentication(self) -> None:
        # MESH-002: a root-namespace (istio-system) STRICT PeerAuthentication
        # binds every namespace in the mesh, so on a cluster hosting
        # payu-dev alongside sit/uat the dev debugging path dies too.
        # No manifest under infrastructure/platform/mesh may define a
        # PeerAuthentication in the istio-system namespace; the posture
        # lives in the per-env overlays (namespace-scoped, no selector).
        mesh_root = REPO_ROOT / "infrastructure/platform/mesh"
        offenders = [
            str(path.relative_to(REPO_ROOT))
            for path in sorted(mesh_root.rglob("*.yaml"))
            if any(
                document.get("kind") == "PeerAuthentication"
                and document.get("metadata", {}).get("namespace")
                == "istio-system"
                for document in load_documents(path)
            )
        ]
        self.assertEqual([], offenders)

    def test_partner_service_idempotency_interceptor_covers_non_api_routes(self) -> None:
        # IDEMPOTENCY-PARTNER-PATH-001: all 8 @Idempotent handlers live outside
        # /api/**; partner-config must register the interceptor for /**.
        config = load_documents(
            REPO_ROOT / "backend/partner-service/src/main/resources/application.yml"
        )[0]
        self.assertEqual(
            "/**",
            config["payu"]["idempotency"]["interceptor"]["path-pattern"],
        )

    def test_vault_snapshot_retries_raft_snapshot_across_service(self) -> None:
        # ClusterIP vault service load-balances across Raft peers; snapshot
        # save requires the leader, so the init container must retry instead
        # of failing the CronJob on a standby response.
        documents = load_documents(
            REPO_ROOT
            / "infrastructure/platform/security/vault/promotion/snapshot.yaml"
        )
        cronjob = next(doc for doc in documents if doc.get("kind") == "CronJob")
        init_container = cronjob["spec"]["jobTemplate"]["spec"]["template"][
            "spec"
        ]["initContainers"][0]
        script = init_container["args"][0]
        self.assertIn("while [ \"${attempt}\" -le 9 ]", script)
        self.assertIn("vault operator raft snapshot save", script)
        self.assertIn("[ -s /snapshot/vault.snap ]", script)
        self.assertIn("exit 1", script)

    def test_schemathesis_task_has_fuzz_path_timeout_and_fixed_seed(self) -> None:
        # CICD-FUZZ-001: SIT schemathesis flaked on request_timeout for garbage
        # fuzz paths (e.g. /v1.0/{bytes}) at the pinned default 10000ms and the
        # failing case was not reproducible (no seed). Pinned image is
        # schemathesis v3.39.16 (OCI label on digest in the task): there
        # --request-timeout is MILLISECONDS and the seed flag is
        # --hypothesis-seed (v4 renames/units differ, do not "fix" to v4 names).
        for relative in (
            "infrastructure/platform/cicd/tekton/catalog/schemathesis-task.yaml",
            "infrastructure/platform/cicd/tekton/tasks/schemathesis-task.yaml",
        ):
            with self.subTest(relative=relative):
                task = load_documents(REPO_ROOT / relative)[0]
                params = {
                    param["name"]: param for param in task["spec"]["params"]
                }
                self.assertEqual(
                    "30000", str(params["REQUEST_TIMEOUT_MS"]["default"])
                )
                self.assertGreater(
                    int(str(params["HYPOTHESIS_SEED"]["default"])), 0
                )
                script = task["spec"]["steps"][0]["script"]
                self.assertEqual(
                    2,
                    script.count(
                        '--request-timeout "$(params.REQUEST_TIMEOUT_MS)"'
                    ),
                )
                self.assertEqual(
                    2,
                    script.count(
                        '--hypothesis-seed "$(params.HYPOTHESIS_SEED)"'
                    ),
                )


if __name__ == "__main__":
    unittest.main()
