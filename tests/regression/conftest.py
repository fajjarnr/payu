"""
Configuration and fixtures for regression tests
"""

import pytest
import requests
import time
from typing import Generator

BASE_URL = "http://localhost:8080"
KEYCLOAK_URL = "http://localhost:8099"
SERVICES = {
    "gateway": "http://localhost:8080",
    "account": "http://localhost:8001",
    "keycloak": "http://localhost:8099",
    "transaction": "http://localhost:8003",
    "wallet": "http://localhost:8004",
    "billing": "http://localhost:8005",
    "statement": "http://localhost:8015",
}

def pytest_configure(config):
    """Configure pytest markers"""
    config.addinivalue_line(
        "markers",
        "critical: Critical financial flows that must always work"
    )
    config.addinivalue_line(
        "markers",
        "regression: Tests that prevent feature regressions"
    )
    config.addinivalue_line(
        "markers",
        "performance: Performance and SLA tests"
    )
    config.addinivalue_line(
        "markers",
        "smoke: Quick smoke tests"
    )


@pytest.fixture(scope="session", autouse=True)
def check_services_running():
    """Gate the suite on the local stack being up.

    Autouse so fixtureless tests are gated too. Without the stack the
    suite SKIPS (mirrors tests/e2e_blackbox) instead of failing every
    test — a missing local stack is an environment condition, not a
    regression signal.
    """
    failed_services = []

    for service_name, service_url in SERVICES.items():
        try:
            response = requests.get(
                f"{service_url}/actuator/health",
                timeout=2
            )
            if response.status_code != 200:
                failed_services.append(service_name)
        except Exception:
            failed_services.append(service_name)

    if failed_services:
        pytest.skip(
            f"Required services not running: {', '.join(failed_services)}\n"
            f"Start services with: podman compose -f infrastructure/local/podman/podman-compose.yml up -d"
        )


# NOTE: the auth_token fixture lives in test_financial_flows.py (local
# definition shadows any conftest one; password grant was removed by
# LOGIN-003, so the dead conftest fixtures were deleted with the gating
# conversion — nothing here referenced them).


def pytest_collection_modifyitems(items):
    """
    Modify test collection to add markers dynamically
    """
    for item in items:
        # Add regression marker to all tests in this directory
        if "test_" in item.name:
            item.add_marker("regression")
