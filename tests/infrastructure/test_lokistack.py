"""Tests for OpenShift Logging 6.6 (LokiStack + ClusterLogForwarder) manifests."""

import os
import yaml

LOGGING_DIR = "infrastructure/platform/observability/logging"
REQUIRED_FILES = [
    "logging-namespace.yaml",
    "logging-operator.yaml",
    "lokistack-obc.yaml",
    "lokistack.yaml",
    "cluster-logging-rbac.yaml",
    "clusterlogforwarder.yaml",
]


def load_yaml(filename: str, multi_doc: bool = False):
    with open(os.path.join(LOGGING_DIR, filename)) as f:
        if multi_doc:
            return [d for d in yaml.safe_load_all(f) if d]
        return yaml.safe_load(f)


class TestLoggingInfrastructure:
    def test_required_files_exist(self):
        for filename in REQUIRED_FILES:
            assert os.path.exists(os.path.join(LOGGING_DIR, filename)), filename

    def test_namespace_avoids_payu_workload_label(self):
        data = load_yaml("logging-namespace.yaml")
        assert data["kind"] == "Namespace"
        assert data["metadata"]["name"] == "openshift-logging"
        # Kyverno's default-deny generator targets app.kubernetes.io/part-of=payu.
        assert "app.kubernetes.io/part-of" not in data["metadata"].get("labels", {})

    def test_operator_installs_all_namespaces_with_both_operators(self):
        docs = load_yaml("logging-operator.yaml", multi_doc=True)
        groups = [d for d in docs if d.get("kind") == "OperatorGroup"]
        assert len(groups) == 1
        assert groups[0]["metadata"]["namespace"] == "openshift-logging"
        assert "targetNamespaces" not in groups[0].get("spec", {})

        subs = {d["metadata"]["name"]: d for d in docs if d.get("kind") == "Subscription"}
        assert set(subs) == {"openshift-logging", "loki-operator"}
        for sub in subs.values():
            assert sub["metadata"]["namespace"] == "openshift-logging"
            assert sub["spec"]["channel"] == "stable-6.6"
            assert sub["spec"]["source"] == "redhat-operators"

    def test_lokistack_uses_logging_6_6_schema(self):
        data = load_yaml("lokistack.yaml")
        assert data["apiVersion"] == "loki.grafana.com/v1"
        assert data["kind"] == "LokiStack"
        assert data["metadata"]["name"] == "loki"
        assert data["metadata"]["namespace"] == "openshift-logging"
        spec = data["spec"]
        assert spec["size"] == "1x.small"
        assert spec["storageClassName"] == "gp3-csi"
        assert spec["tenants"]["mode"] == "openshift-logging"
        assert spec["managementState"] == "Managed"
        assert spec["replication"]["factor"] == 1
        assert spec["storage"]["secret"] == {"name": "loki-storage", "type": "s3"}
        schemas = spec["storage"]["schemas"]
        assert schemas == [{"effectiveDate": "2026-12-25", "version": "v13"}]
        assert "visualization" not in spec
        assert spec["rules"]["enabled"] is True
        assert spec["rules"]["namespaceSelector"]["matchLabels"] == {
            "app.kubernetes.io/part-of": "payu"
        }
        limits = spec["limits"]
        assert limits["global"]["ingestion"]["ingestionRate"] == 16
        assert limits["global"]["ingestion"]["perStreamRateLimit"] == 20
        assert limits["global"]["retention"]["days"] == 30
        assert set(limits["tenants"]) == {"application", "infrastructure", "audit"}
        template = spec["template"]
        assert template["ingester"]["replicas"] == 2
        for component in ("compactor", "distributor", "gateway", "indexGateway", "querier", "queryFrontend", "ruler"):
            assert "replicas" in template[component]
            assert "resources" not in template[component]

    def test_storage_is_dynamic_s3_without_placeholder_credentials(self):
        obc = load_yaml("lokistack-obc.yaml")
        assert obc["apiVersion"] == "objectbucket.io/v1alpha1"
        assert obc["kind"] == "ObjectBucketClaim"
        assert obc["metadata"]["namespace"] == "openshift-logging"
        assert obc["spec"]["storageClassName"] == "openshift-storage.noobaa.io"
        assert obc["spec"]["bucketName"] == "payu-loki-9l5kc"
        assert not os.path.exists(os.path.join(LOGGING_DIR, "lokistack-storage-secret.yaml"))
        assert not os.path.exists(os.path.join(LOGGING_DIR, "lokistack-token-secret.yaml"))

    def test_clusterlogforwarder_uses_observability_v1_lokistack_output(self):
        data = load_yaml("clusterlogforwarder.yaml")
        assert data["apiVersion"] == "observability.openshift.io/v1"
        assert data["kind"] == "ClusterLogForwarder"
        assert data["metadata"]["name"] == "payu-log-forwarder"
        spec = data["spec"]
        assert spec["serviceAccount"]["name"] == "logcollector"
        assert spec["outputs"] == [
            {
                "name": "loki-output",
                "type": "lokiStack",
                "tls": {"insecureSkipVerify": True},
                "lokiStack": {
                    "target": {"name": "loki", "namespace": "openshift-logging"},
                    "authentication": {"token": {"from": "serviceAccount"}},
                },
            }
        ]
        inputs = {
            ref for pipeline in spec["pipelines"] for ref in pipeline["inputRefs"]
        }
        assert inputs == {"application", "infrastructure", "audit"}
        assert all(p["outputRefs"] == ["loki-output"] for p in spec["pipelines"])

    def test_collector_service_account_has_expected_cluster_roles(self):
        docs = load_yaml("cluster-logging-rbac.yaml", multi_doc=True)
        assert any(
            d.get("kind") == "ServiceAccount"
            and d["metadata"]["name"] == "logcollector"
            and d["metadata"]["namespace"] == "openshift-logging"
            for d in docs
        )
        bindings = {
            d["roleRef"]["name"]: d for d in docs if d.get("kind") == "ClusterRoleBinding"
        }
        assert set(bindings) == {
            "collect-audit-logs",
            "collect-application-logs",
            "collect-infrastructure-logs",
            "logging-collector-logs-writer",
        }
        for binding in bindings.values():
            assert binding["subjects"] == [
                {"kind": "ServiceAccount", "name": "logcollector", "namespace": "openshift-logging"}
            ]

    def test_kustomization_wires_all_logging_resources(self):
        kustomization = load_yaml("kustomization.yaml")
        assert set(kustomization["resources"]) == set(REQUIRED_FILES)
        assert "secretGenerator" not in kustomization
        assert "labels" not in kustomization
