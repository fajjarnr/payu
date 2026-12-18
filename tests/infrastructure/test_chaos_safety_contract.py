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
        console_url = "https://console-openshift-console.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com"
        for rel in (
            "infrastructure/platform/security/chaos/kraken/kraken-config.yaml",
            "infrastructure/platform/security/chaos/kraken/cerberus-config.yaml",
            "infrastructure/platform/chaos/overlays/payu-preprod/kraken.yaml",
        ):
            self.assertIn(console_url, (REPO_ROOT / rel).read_text(encoding="utf-8"), rel)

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


if __name__ == "__main__":
    unittest.main()
