"""Autoscaling contract for sandbox2214 / cluster-9l5kc (single shared OCP cluster)."""

import unittest
from pathlib import Path

import yaml

REPO_ROOT = Path(__file__).resolve().parents[2]
MACHINES_DIR = REPO_ROOT / "infrastructure" / "foundation" / "cluster-config" / "machines"
CLUSTER_AUTOSCALER = MACHINES_DIR / "cluster-autoscaler.yaml"
MACHINE_AUTOSCALERS = MACHINES_DIR / "worker-machineautoscalers.yaml"
MACHINESET_PREFIX = "cluster-9l5kc-xx55g-worker-us-east-2"

# Current live worker MachineSet replica baseline on sandbox2214 (updated
# 2026-12-26): us-east-2a=3 (LokiStack 1x.small capacity), us-east-2b=2,
# us-east-2c=1. Min pins baseline so the autoscaler cannot scale below current
# capacity; max allows growth up to 12 workers (3 masters + 12 workers = 15
# nodes, matching resourceLimits).
EXPECTED_WORKERS = {
    f"{MACHINESET_PREFIX}a": (3, 4),
    f"{MACHINESET_PREFIX}b": (2, 4),
    f"{MACHINESET_PREFIX}c": (1, 4),
}


def _docs(path):
    return [d for d in yaml.safe_load_all(path.read_text(encoding="utf-8")) if d]


class AutoscalingContractTest(unittest.TestCase):
    def test_cluster_autoscaler_limits_match_cluster_capacity(self):
        docs = [d for d in _docs(CLUSTER_AUTOSCALER) if d.get("kind") == "ClusterAutoscaler"]
        self.assertEqual(len(docs), 1)
        doc = docs[0]
        self.assertEqual(doc["apiVersion"], "autoscaling.openshift.io/v1")
        self.assertEqual(doc["metadata"]["name"], "default")
        spec = doc["spec"]
        self.assertEqual(spec["podPriorityThreshold"], -10)
        limits = spec["resourceLimits"]
        self.assertEqual(limits["maxNodesTotal"], 15)
        self.assertEqual(limits["cores"], {"min": 48, "max": 240})
        self.assertEqual(limits["memory"], {"min": 256, "max": 960})
        self.assertTrue(spec["scaleDown"]["enabled"])
        text = CLUSTER_AUTOSCALER.read_text(encoding="utf-8")
        self.assertNotIn("payu-c5pjf", text)
        self.assertNotIn("ap-southeast-1", text)
        self.assertIn("cluster-9l5kc", text)

    def test_worker_machineautoscalers_target_live_machinesets(self):
        docs = [d for d in _docs(MACHINE_AUTOSCALERS) if d.get("kind") == "MachineAutoscaler"]
        self.assertEqual(len(docs), 3)
        seen = {}
        for doc in docs:
            self.assertEqual(doc["apiVersion"], "autoscaling.openshift.io/v1beta1")
            self.assertEqual(doc["metadata"]["namespace"], "openshift-machine-api")
            target = doc["spec"]["scaleTargetRef"]
            self.assertEqual(target["apiVersion"], "machine.openshift.io/v1beta1")
            self.assertEqual(target["kind"], "MachineSet")
            seen[target["name"]] = (doc["spec"]["minReplicas"], doc["spec"]["maxReplicas"])
        self.assertEqual(seen, EXPECTED_WORKERS)
        self.assertEqual(sum(mn for mn, _ in seen.values()), 6)
        self.assertEqual(sum(mx for _, mx in seen.values()), 12)
        for target in seen:
            self.assertNotIn("gpu", target)
        text = MACHINE_AUTOSCALERS.read_text(encoding="utf-8")
        self.assertNotIn("payu-c5pjf", text)

    def test_cluster_config_kustomization_wires_autoscaler_manifests(self):
        kust = (MACHINES_DIR.parent / "kustomization.yaml").read_text(encoding="utf-8")
        self.assertIn("machines/cluster-autoscaler.yaml", kust)
        self.assertIn("machines/worker-machineautoscalers.yaml", kust)


if __name__ == "__main__":
    unittest.main()
