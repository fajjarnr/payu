"""Static pins for the local monitoring configs (loop 182).

Replaces the retired live-stack suite test_monitoring_alerting.py
(OBS-LEGACY-COMPOSE-001): that suite drove a root docker-compose stack
deleted from the repo (its podman successor defines none of the five
services), so it ERRORed by design in every infra sweep. These tests
preserve every unique assertion that has a living successor artifact —
the local podman config files — as cheap static parses. Honest caveat:
the configs are currently mounted by no compose service (orphan
artifacts); these pins assert the artifacts, not a running stack. The
legacy Prometheus `retention.time` assertion is dropped explicitly: the
successor prometheus.yml has no such key (retention is a container CLI
flag, not file content). A future live suite must first add the services
to podman-compose and follow test_docker_infrastructure.py's gated
read-only pattern.
"""

import unittest
from pathlib import Path

import yaml

REPO_ROOT = Path(__file__).resolve().parents[2]
CONFIG_DIR = REPO_ROOT / "infrastructure" / "local" / "podman" / "config"

LEGACY_PROMETHEUS_JOBS = {
    "account-service",
    "auth-service",
    "transaction-service",
    "wallet-service",
    "billing-service",
    "notification-service",
    "gateway-service",
    "compliance-service",
    "kyc-service",
    "analytics-service",
    "investment-service",
    "lending-service",
    "backoffice-service",
    "partner-service",
    "promotion-service",
    "support-service",
}


def load_yaml(relative: str):
    path = CONFIG_DIR / relative
    assert path.exists(), f"missing config artifact: {path}"
    return yaml.safe_load(path.read_text(encoding="utf-8"))


class TestLocalMonitoringConfig(unittest.TestCase):
    def test_prometheus_jobs_include_legacy_targets(self):
        cfg = load_yaml("prometheus.yml")
        jobs = {s.get("job_name") for s in cfg.get("scrape_configs", [])}
        self.assertTrue(
            LEGACY_PROMETHEUS_JOBS.issubset(jobs),
            f"missing legacy jobs: {sorted(LEGACY_PROMETHEUS_JOBS - jobs)}",
        )

    def test_alert_rule_groups_preserved(self):
        alerts = load_yaml("prometheus-alerts.yml")
        groups = {g.get("name") for g in alerts.get("groups", [])}
        self.assertTrue(
            {"payu_service_health", "payu_performance", "payu_transactions"}.issubset(groups),
            f"missing legacy alert groups transitions: {groups}",
        )

    def test_loki_config_keys_and_retention(self):
        loki = load_yaml("loki-config.yml")
        self.assertIn("schema_config", loki)
        self.assertIn("limits_config", loki)
        self.assertIs(loki.get("compactor", {}).get("retention_enabled"), True)

    def test_grafana_datasources_include_prometheus_and_loki(self):
        ds = load_yaml("grafana/provisioning/datasources/datasources.yml")
        names = {d.get("name") for d in ds.get("datasources", [])}
        self.assertTrue({"Prometheus", "Loki"}.issubset(names))

    def test_promtail_config_parses_with_clients(self):
        promtail = load_yaml("promtail-config.yml")
        self.assertTrue(promtail.get("clients"), "promtail clients must be non-empty")

    def test_grafana_dashboards_provisioning_parses(self):
        provisioning = load_yaml("grafana/provisioning/dashboards/dashboards.yml")
        self.assertTrue(provisioning.get("providers"), "grafana dashboard providers must be non-empty")

    def test_alertmanager_route_and_receivers(self):
        am = load_yaml("alertmanager-config.yml")
        self.assertIn("route", am)
        self.assertTrue(am.get("receivers"), "alertmanager receivers must be non-empty")


if __name__ == "__main__":
    unittest.main()
