"""Static safety contract for Litmus/Krkn manifests (single shared cluster)."""

import re
import unittest
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
CHAOS_ROOT = REPO_ROOT / "infrastructure" / "platform" / "chaos"
SECURITY_CHAOS = REPO_ROOT / "infrastructure" / "platform" / "security" / "chaos"
LITMUS_DIR = REPO_ROOT / "infrastructure" / "platform" / "security" / "litmus"


def _yaml_files(*roots):
    for root in roots:
        yield from root.rglob("*.yaml")


class ChaosSafetyContractTest(unittest.TestCase):
    def test_no_prod_or_legacy_payu_cid_chaos_overlays(self):
        overlays = CHAOS_ROOT / "overlays"
        self.assertFalse((overlays / "payu").exists())
        self.assertFalse((overlays / "payu-cid").exists())
        for env in ("payu-sit", "payu-uat", "payu-preprod"):
            self.assertTrue((overlays / env / "kustomization.yaml").is_file(), env)

    def test_no_chaos_resources_target_production_or_legacy_namespaces(self):
        forbidden = re.compile(
            r"^(\s*namespace:\s*['\"]?(payu|payu-cid)['\"]?\s*$"
            r"|\s*appns:\s*['\"]?(payu|payu-cid)['\"]?\s*$"
            r"|\s*name:\s*['\"]?payu(-cid)?-chaos['\"]?\s*$)"
        )
        offenders = []
        for path in _yaml_files(CHAOS_ROOT, SECURITY_CHAOS, LITMUS_DIR):
            lines = path.read_text(encoding="utf-8", errors="ignore").splitlines()
            for lineno, line in enumerate(lines, 1):
                if forbidden.search(line):
                    offenders.append(f"{path.relative_to(REPO_ROOT)}:{lineno}: {line.strip()}")
        self.assertEqual(offenders, [], "\n".join(offenders))

    def test_litmus_scc_does_not_grant_prod_or_legacy_accounts(self):
        scc = (LITMUS_DIR / "scc.yaml").read_text(encoding="utf-8")
        users = re.findall(r"^\s*-\s*(system:serviceaccount:\S+)\s*$", scc, re.M)
        self.assertIn("system:serviceaccount:payu-preprod:litmus-admin", users)
        self.assertIn("system:serviceaccount:payu-sit:litmus-admin", users)
        self.assertIn("system:serviceaccount:payu-uat:litmus-admin", users)
        for user in users:
            self.assertNotIn("system:serviceaccount:payu:", user)
            self.assertNotIn("system:serviceaccount:payu-cid:", user)
        self.assertNotIn("system:serviceaccount:payu-preprod:kraken-chaos", users)

    def test_chaos_verify_script_enforces_zero_prod_chaos(self):
        script = (REPO_ROOT / "scripts" / "chaos-verify.sh").read_text(encoding="utf-8")
        self.assertIn("3b) Zero chaos in production (payu)", script)
        self.assertIn("oc get chaosengine,chaosexperiment,chaosresult -n payu", script)
        self.assertIn("system:serviceaccount:(payu|payu-cid):", script)
        self.assertNotIn("for NS in payu-sit payu-uat payu-preprod payu;", script)
        self.assertNotIn("for NS in payu-preprod payu;", script)

    def test_no_forbidden_krkn_scenarios_or_stale_hosts_in_chaos(self):
        forbidden = (
            "scenarios/openshift/etcd.yml",
            "scenarios/openshift/openshift-apiserver.yml",
            "scenarios/openshift/openshift-kube-apiserver.yml",
            "node_scenarios:",
            "zone_outages_scenarios:",
            "time_scenarios:",
            "cluster_shut_down_scenarios:",
            "pvc_scenarios:",
            "storage_throttle_scenarios:",
            "network_chaos_scenarios:",
            "service_disruption_scenarios:",
            "http_load_scenarios:",
            "vmi_outage:",
            "apps.payu.ocp.fajjjar.my.id",
            "gateway-preprod.apps.fajjjar.my.id",
            "app-preprod.apps.fajjjar.my.id",
        )
        roots = [
            CHAOS_ROOT,
            SECURITY_CHAOS,
            REPO_ROOT / "infrastructure" / "platform" / "cicd" / "tekton" / "tasks",
            REPO_ROOT / "infrastructure" / "platform" / "cicd" / "tekton" / "catalog",
        ]
        offenders = []
        for path in _yaml_files(*roots):
            text = path.read_text(encoding="utf-8", errors="ignore")
            for token in forbidden:
                if token in text:
                    offenders.append(f"{path.relative_to(REPO_ROOT)}: {token}")
        self.assertEqual(offenders, [], "\n".join(offenders))

    def test_kraken_configmaps_parse_and_separate_globals_from_scenarios(self):
        import yaml

        for rel in (
            "infrastructure/platform/security/chaos/kraken/kraken-config.yaml",
            "infrastructure/platform/chaos/overlays/payu-preprod/kraken.yaml",
        ):
            docs = [d for d in yaml.safe_load_all((REPO_ROOT / rel).read_text(encoding="utf-8")) if d]
            cm = next(d for d in docs if d.get("kind") == "ConfigMap" and d["metadata"]["name"] == "kraken-config")
            config = yaml.safe_load(cm["data"]["config.yaml"])
            scenarios = yaml.safe_load(cm["data"]["pod-scenarios.yml"])
            for key in ("kraken", "cerberus", "tunings", "health_checks"):
                self.assertIn(key, config, rel)
            self.assertNotIn("cerberus", cm["data"]["pod-scenarios.yml"], rel)
            self.assertIsInstance(scenarios, list, rel)
            self.assertEqual(scenarios[0]["id"], "kill-pods", rel)
            self.assertEqual(scenarios[0]["config"]["namespace_pattern"], "^payu-preprod$", rel)

    def test_preprod_kraken_scenario_is_pinned_to_nonprod_app_pods(self):
        for rel in (
            "infrastructure/platform/security/chaos/kraken/kraken-config.yaml",
            "infrastructure/platform/chaos/overlays/payu-preprod/kraken.yaml",
        ):
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertIn("/tmp/kraken-config/pod-scenarios.yml", text, rel)
            self.assertIn("namespace_pattern: ^payu-preprod$", text, rel)
            self.assertIn("label_selector: app.kubernetes.io/name=account-service", text, rel)
            self.assertIn("kill: 1", text, rel)
        for rel in (
            "infrastructure/platform/security/chaos/kraken/runtime.yaml",
            "infrastructure/platform/chaos/overlays/payu-preprod/kraken.yaml",
        ):
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertIn('args: ["--config", "/tmp/kraken-config/config.yaml"]', text, rel)
            self.assertIn("mountPath: /tmp/kraken-config", text, rel)
        console_url = "https://console-openshift-console.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com"
        for rel in (
            "infrastructure/platform/security/chaos/kraken/kraken-config.yaml",
            "infrastructure/platform/security/chaos/kraken/cerberus-config.yaml",
            "infrastructure/platform/chaos/overlays/payu-preprod/kraken.yaml",
        ):
            self.assertIn(console_url, (REPO_ROOT / rel).read_text(encoding="utf-8"), rel)

    def test_cerberus_watch_url_routes_use_list_of_lists(self):
        import yaml

        console_url = "https://console-openshift-console.apps.cluster-9l5kc.9l5kc.sandbox2214.opentlc.com"
        for rel in (
            "infrastructure/platform/security/chaos/kraken/cerberus-config.yaml",
            "infrastructure/platform/chaos/overlays/payu-preprod/kraken.yaml",
        ):
            docs = [d for d in yaml.safe_load_all((REPO_ROOT / rel).read_text(encoding="utf-8")) if d]
            cm = next(d for d in docs if d.get("kind") == "ConfigMap" and d["metadata"]["name"] == "cerberus-config")
            config = yaml.safe_load(cm["data"]["config.yaml"])
            routes = config["cerberus"]["watch_url_routes"]
            self.assertIsInstance(routes, list, rel)
            self.assertGreaterEqual(len(routes), 1, rel)
            for entry in routes:
                self.assertIsInstance(entry, list, f"{rel}: bare string route {entry!r}")
                self.assertIn(len(entry), (1, 2), f"{rel}: {entry!r}")
                self.assertTrue(all(isinstance(v, str) and v.startswith("https://") for v in entry), rel)
            self.assertTrue(any(console_url in entry for entry in routes), rel)

    def test_chaos_rbac_is_namespace_confined_plus_narrow_cluster_reads(self):
        for path in _yaml_files(CHAOS_ROOT, SECURITY_CHAOS, LITMUS_DIR):
            text = path.read_text(encoding="utf-8", errors="ignore")
            self.assertNotIn("name: cluster-admin", text, str(path))
            self.assertNotRegex(text, r"^\s*name: chaos\s*$", str(path))
        scc_role = (CHAOS_ROOT / "clusterrole-chaos.yaml").read_text(encoding="utf-8")
        self.assertIn("name: chaos-scc", scc_role)
        self.assertIn("securitycontextconstraints", scc_role)
        self.assertIn('resourceNames: ["litmus-chaos", "litmus-portal"]', scc_role)
        self.assertNotIn("pods", scc_role)
        for env in ("payu-sit", "payu-uat", "payu-preprod"):
            rbac = (CHAOS_ROOT / "overlays" / env / "rbac.yaml").read_text(encoding="utf-8")
            self.assertIn("name: chaos-scc", rbac, env)
            self.assertIn("chaosengines/finalizers", rbac, env)
            self.assertIn("kind: RoleBinding", rbac, env)
        for rel in (
            "infrastructure/platform/security/chaos/kraken/runtime.yaml",
            "infrastructure/platform/chaos/overlays/payu-preprod/kraken.yaml",
        ):
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertIn("name: kraken-pod-reader-payu-preprod", text, rel)
            self.assertIn('resources: ["pods", "namespaces"]', text, rel)
            self.assertIn("name: kraken-chaos-payu-preprod", text, rel)
            self.assertIn("namespace: payu-preprod", text, rel)
            self.assertIn("kind: RoleBinding", text, rel)
            self.assertNotIn("name: kraken-chaos-admin-payu-preprod", text, rel)

    def test_env_runbooks_use_canonical_chaos_overlays(self):
        preprod = (REPO_ROOT / "docs" / "operations" / "INFRASTRUCTURE_DEPLOYMENT_PREPROD.md").read_text(
            encoding="utf-8")
        self.assertIn("infrastructure/platform/chaos/overlays/payu-preprod", preprod)
        for path in sorted((REPO_ROOT / "docs" / "operations").glob("INFRASTRUCTURE_DEPLOYMENT_*.md")):
            self.assertNotIn("infrastructure/platform/security/chaos/kraken", path.read_text(encoding="utf-8"), path.name)
        preprod_overlay = CHAOS_ROOT / "overlays" / "payu-preprod" / "kustomization.yaml"
        self.assertIn("kraken.yaml", preprod_overlay.read_text(encoding="utf-8"))
        self.assertTrue((CHAOS_ROOT / "overlays" / "payu-sit" / "kustomization.yaml").is_file())

    def test_chaos_verify_script_matches_per_env_litmus_agent_and_pipeline_rbac(self):
        import yaml

        script = (REPO_ROOT / "scripts" / "chaos-verify.sh").read_text(encoding="utf-8")
        self.assertIn("oc get crd chaosengines.litmuschaos.io chaosexperiments.litmuschaos.io chaosresults.litmuschaos.io", script)
        self.assertIn('oc get deployment litmus-agent -n "$NS"', script)
        self.assertIn('oc get pods -n "$NS" -l app=litmus', script)
        self.assertIn('oc get role pipeline-chaos-access -n "$NS"', script)
        self.assertIn('oc get rolebinding pipeline-chaos-access -n "$NS"', script)
        self.assertIn('oc kustomize infrastructure/platform/chaos/overlays/payu-sit', script)
        self.assertIn('oc kustomize infrastructure/platform/chaos/overlays/payu-preprod', script)
        self.assertIn("CRD_MISSING=1", script)
        self.assertIn("STATIC_FAIL=1", script)
        self.assertNotIn("payu-tekton-litmus-gate", script)
        self.assertNotIn("-n litmus", script)
        for env in ("payu-sit", "payu-uat", "payu-preprod"):
            rbac_path = CHAOS_ROOT / "overlays" / env / "rbac.yaml"
            docs = [d for d in yaml.safe_load_all(rbac_path.read_text(encoding="utf-8")) if d]
            kinds = {(d["kind"], d["metadata"]["name"]) for d in docs}
            self.assertIn(("Role", "pipeline-chaos-access"), kinds, env)
            self.assertIn(("RoleBinding", "pipeline-chaos-access"), kinds, env)
            agent_path = CHAOS_ROOT / "overlays" / env / "litmus-agent.yaml"
            agent_text = agent_path.read_text(encoding="utf-8")
            agent_docs = [d for d in yaml.safe_load_all(agent_text) if d]
            self.assertTrue(
                any(
                    d["kind"] == "Deployment"
                    and d["metadata"]["name"] == "litmus-agent"
                    and d["spec"]["template"]["metadata"]["labels"].get("app") == "litmus"
                    for d in agent_docs
                ),
                env,
            )

    def test_chaos_gate_tasks_assert_scope_before_apply(self):
        for rel in (
            "infrastructure/platform/cicd/tekton/tasks/litmus-gate-task.yaml",
            "infrastructure/platform/cicd/tekton/catalog/litmus-gate-task.yaml",
        ):
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertIn("payu-sit|payu-uat|payu-preprod)", text, rel)
            self.assertIn("Refusing Litmus chaos outside non-prod allowlist", text, rel)
            self.assertIn("Refusing rendered Litmus resources targeting production", text, rel)
            self.assertIn("oc kustomize", text, rel)
        for rel in (
            "infrastructure/platform/cicd/tekton/tasks/kraken-gate-task.yaml",
            "infrastructure/platform/cicd/tekton/catalog/kraken-gate-task.yaml",
        ):
            text = (REPO_ROOT / rel).read_text(encoding="utf-8")
            self.assertIn("payu-preprod) ;;", text, rel)
            self.assertIn("Refusing Krkn chaos outside payu-preprod", text, rel)
            self.assertIn("must pin namespace_pattern ^payu-preprod$", text, rel)
            self.assertIn("must pin an explicit label_selector", text, rel)
            self.assertIn("Forbidden cluster/node/control-plane Krkn scenario", text, rel)
            self.assertIn("must not match payu/openshift-*/kube-*", text, rel)


    def test_chaos_pipelines_and_tasks_pin_existing_overlays_and_resource_names(self):
        import yaml

        tekton = REPO_ROOT / "infrastructure" / "platform" / "cicd" / "tekton"
        litmus_overlay = "infrastructure/platform/chaos/overlays/payu-sit"
        kraken_overlay = "infrastructure/platform/chaos/overlays/payu-preprod"

        def load_docs(path):
            return [d for d in yaml.safe_load_all(path.read_text(encoding="utf-8")) if d]

        def overlay_objects(rel):
            engines, jobs = set(), set()
            self.assertTrue((REPO_ROOT / rel / "kustomization.yaml").is_file(), rel)
            for yaml_path in sorted((REPO_ROOT / rel).glob("*.yaml")):
                for doc in load_docs(yaml_path):
                    if doc.get("kind") == "ChaosEngine":
                        engines.add(doc["metadata"]["name"])
                    elif doc.get("kind") == "Job":
                        jobs.add(doc["metadata"]["name"])
            return engines, jobs

        litmus_engines, _ = overlay_objects(litmus_overlay)
        _, kraken_jobs = overlay_objects(kraken_overlay)
        self.assertEqual(litmus_engines, {"payu-sit-chaos"})
        self.assertEqual(kraken_jobs, {"kraken-run"})
        litmus_name = next(iter(litmus_engines))
        kraken_name = next(iter(kraken_jobs))

        pipelines = [
            p for p in sorted((tekton / "pipelines").rglob("*.yaml"))
            if p.name != "kustomization.yaml"
        ]
        self.assertGreaterEqual(len(pipelines), 31)
        for path in pipelines:
            pipeline = load_docs(path)[0]
            tasks = {t["name"]: t for t in pipeline["spec"]["tasks"]}
            for gate, kustomize_dir, name_param, expected_name in (
                ("litmus", litmus_overlay, "CHAOSENGINE_NAME", litmus_name),
                ("kraken", kraken_overlay, "JOB_NAME", kraken_name),
            ):
                params = {p["name"]: p["value"] for p in tasks[gate]["params"]}
                rel = path.relative_to(REPO_ROOT)
                self.assertEqual(params["KUSTOMIZE_DIR"], kustomize_dir, f"{rel}:{gate}")
                self.assertEqual(params[name_param], expected_name, f"{rel}:{gate}")
                self.assertTrue(
                    (REPO_ROOT / params["KUSTOMIZE_DIR"] / "kustomization.yaml").is_file(),
                    f"{rel}:{gate} KUSTOMIZE_DIR must exist",
                )

        for rel, kind in (
            ("infrastructure/platform/cicd/tekton/tasks/litmus-gate-task.yaml", "litmus"),
            ("infrastructure/platform/cicd/tekton/catalog/litmus-gate-task.yaml", "litmus"),
            ("infrastructure/platform/cicd/tekton/tasks/kraken-gate-task.yaml", "kraken"),
            ("infrastructure/platform/cicd/tekton/catalog/kraken-gate-task.yaml", "kraken"),
        ):
            task = load_docs(REPO_ROOT / rel)[0]
            defaults = {p["name"]: p.get("default") for p in task["spec"]["params"]}
            if kind == "litmus":
                self.assertEqual(defaults["KUSTOMIZE_DIR"], litmus_overlay, rel)
                self.assertEqual(defaults["CHAOSENGINE_NAME"], litmus_name, rel)
            else:
                self.assertEqual(defaults["KUSTOMIZE_DIR"], kraken_overlay, rel)
                self.assertEqual(defaults["JOB_NAME"], kraken_name, rel)
            self.assertTrue(
                (REPO_ROOT / defaults["KUSTOMIZE_DIR"] / "kustomization.yaml").is_file(),
                f"{rel} KUSTOMIZE_DIR default must exist",
            )

        drift = (
            "infrastructure/platform/chaos/litmus",
            "infrastructure/platform/security/chaos/litmus",
            "infrastructure/platform/security/chaos/kraken",
            "$(params.service-name)-chaos",
            "{name: JOB_NAME, value: kraken}",
        )
        roots = [tekton / "pipelines", tekton / "tasks", tekton / "catalog"]
        offenders = []
        for root in roots:
            for path in sorted(root.rglob("*.yaml")):
                text = path.read_text(encoding="utf-8")
                for token in drift:
                    if token in text:
                        offenders.append(f"{path.relative_to(REPO_ROOT)}: {token}")
        self.assertEqual(offenders, [], "\n".join(offenders))

        script = (REPO_ROOT / "scripts" / "chaos-verify.sh").read_text(encoding="utf-8")
        script_drift = (
            "infrastructure/platform/security/chaos/litmus",
            "infrastructure/platform/security/chaos/kraken",
        )
        self.assertIn(litmus_overlay, script)
        self.assertIn(kraken_overlay, script)
        for token in script_drift:
            self.assertNotIn(token, script)


if __name__ == "__main__":
    unittest.main()
