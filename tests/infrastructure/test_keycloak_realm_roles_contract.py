"""Contract: every realm source must issue tokens carrying realm roles.

Live bug (2026-12-10): the payu realm defined no built-in ``roles`` client
scope, so access tokens carried no ``realm_access.roles`` claim. Downstream
Spring services derive fine-grained authorities (``read:transaction`` etc.)
from realm roles only, so every ``@PreAuthorize("hasAuthority('read:...')")``
endpoint returned 403 for browser users while ``isAuthenticated()``
endpoints (wallet balance) worked. The realm-roles-only ``roles`` scope
below restores ``realm_access`` issuance (built-in client-roles/audience
mappers intentionally omitted: no client roles are defined). Every realm
source must also define/assign ``profile`` + ``email`` — the BFF requests
``openid profile email`` and fresh-import realms do not auto-create them.
"""

from __future__ import annotations

import json
import subprocess
import unittest
from pathlib import Path

import yaml

REPO_ROOT = Path(__file__).resolve().parents[2]

REALM_IMPORT_YAML = (
    REPO_ROOT
    / "infrastructure/platform/identity/keycloak/keycloak-realm-import.yaml"
)
COMMON_OVERLAY_YAML = (
    REPO_ROOT
    / "infrastructure/platform/identity/overlays/common/rhbk-keycloak.yaml"
)
REALM_EXPORT_JSON = (
    REPO_ROOT
    / "infrastructure/platform/identity/keycloak/payu-realm-export.json"
)


def load_yaml_documents(path: Path) -> list[dict]:
    return [
        doc
        for doc in yaml.safe_load_all(path.read_text(encoding="utf-8"))
        if isinstance(doc, dict)
    ]


def realm_from_import_yaml(path: Path) -> dict:
    realm_import = next(
        doc for doc in load_yaml_documents(path) if doc.get("kind") == "KeycloakRealmImport"
    )
    return realm_import["spec"]["realm"]


def realm_from_export_json(path: Path) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def render(relative_path: str) -> subprocess.CompletedProcess[str]:
    return subprocess.run(
        ["oc", "kustomize", relative_path],
        cwd=REPO_ROOT,
        capture_output=True,
        text=True,
        timeout=120,
        check=False,
    )


class KeycloakRealmRolesContractTest(unittest.TestCase):
    def assert_roles_scope_issued_for_web_client(self, realm: dict, source: str) -> None:
        with self.subTest(source=source):
            scopes = {
                scope["name"]: scope for scope in realm.get("clientScopes") or []
            }
            self.assertIn("roles", scopes, f"{source}: roles client scope missing")
            roles_scope = scopes["roles"]
            self.assertEqual("openid-connect", roles_scope.get("protocol"))

            # Realm-roles-only parity: the scope must not leak into the
            # token `scope` claim; it only contributes the realm_access claim.
            attributes = roles_scope.get("attributes") or {}
            self.assertEqual(
                "false",
                str(attributes.get("include.in.token.scope", "")).lower(),
            )

            mappers = [
                mapper
                for mapper in roles_scope.get("protocolMappers") or []
                if mapper.get("protocolMapper") == "oidc-usermodel-realm-role-mapper"
            ]
            self.assertEqual(1, len(mappers), f"{source}: realm roles mapper missing")
            config = mappers[0].get("config") or {}
            self.assertEqual("realm_access.roles", config.get("claim.name"))
            self.assertEqual("true", str(config.get("multivalued", "")).lower())
            self.assertEqual(
                "true", str(config.get("access.token.claim", "")).lower()
            )

            # BFF requests openid profile email; fresh realms must define
            # and default-assign profile/email or browser login invalid_scope.
            for required_scope in ("profile", "email"):
                self.assertIn(
                    required_scope,
                    scopes,
                    f"{source}: {required_scope} client scope missing",
                )

            clients_by_id = {
                client.get("clientId"): client
                for client in realm.get("clients") or []
            }
            web_client = clients_by_id["payu-web-app"]
            web_defaults = web_client.get("defaultClientScopes") or []
            for required_scope in ("profile", "email", "roles"):
                self.assertIn(
                    required_scope,
                    web_defaults,
                    f"{source}: payu-web-app must carry {required_scope} by default",
                )

            # Security boundary (AUTH-REALM-ROLES-002): user realm roles must
            # not ride service/mobile/gateway client tokens.
            self.assertIn("payu-backend", clients_by_id)
            for excluded_id in ("payu-backend", "payu-mobile", "payu-gateway"):
                excluded = clients_by_id.get(excluded_id)
                if excluded is None:
                    continue
                self.assertNotIn(
                    "roles",
                    excluded.get("defaultClientScopes") or [],
                    f"{source}: {excluded_id} must not carry the roles scope",
                )

    def test_realm_import_yaml_issues_realm_roles(self) -> None:
        self.assert_roles_scope_issued_for_web_client(
            realm_from_import_yaml(REALM_IMPORT_YAML), str(REALM_IMPORT_YAML)
        )

    def test_common_overlay_realm_issues_realm_roles(self) -> None:
        self.assert_roles_scope_issued_for_web_client(
            realm_from_import_yaml(COMMON_OVERLAY_YAML), str(COMMON_OVERLAY_YAML)
        )

    def test_realm_export_json_issues_realm_roles(self) -> None:
        self.assert_roles_scope_issued_for_web_client(
            realm_from_export_json(REALM_EXPORT_JSON), str(REALM_EXPORT_JSON)
        )

    def test_cluster_admin_role_group_and_oauth_groups_mapping(self) -> None:
        realm = realm_from_import_yaml(REALM_IMPORT_YAML)
        role_names = {role["name"] for role in realm["roles"]["realm"]}
        self.assertIn("cluster-admin", role_names)
        self.assertIn(
            {"name": "cluster-admin", "realmRoles": ["cluster-admin"]},
            realm.get("groups") or [],
        )
        admin = next(u for u in realm["users"] if u["username"] == "admin")
        self.assertIn("cluster-admin", admin["realmRoles"])
        self.assertIn("/cluster-admin", admin.get("groups") or [])
        common = realm_from_import_yaml(COMMON_OVERLAY_YAML)
        self.assertIn(
            "cluster-admin",
            {role["name"] for role in common["roles"]["realm"]},
        )
        oauth = load_yaml_documents(
            REPO_ROOT / "infrastructure/foundation/cluster-config/oauth.yaml"
        )[0]
        provider = oauth["spec"]["identityProviders"][0]
        self.assertEqual("HTPasswd", provider["type"])
        self.assertEqual("htpasswd_provider", provider["name"])
        self.assertEqual("htpasswd", provider["htpasswd"]["fileData"]["name"])
        script = (REPO_ROOT / "scripts/configure-ocp-oidc-idp.sh").read_text(encoding="utf-8")
        self.assertIn("oidc-group-membership-mapper", script)
        self.assertIn('groups: ["groups"]', script)

    def test_dev_overlay_never_reimports_realm(self) -> None:
        # overlays/dev deletes the KeycloakRealmImport on purpose (L-377:
        # never re-import over live state). Live realm fixes go through the
        # Admin API; the YAML sources above codify fresh-env imports.
        result = render("infrastructure/platform/identity/overlays/dev")
        self.assertEqual(0, result.returncode, result.stderr)
        docs = list(yaml.safe_load_all(result.stdout))
        self.assertNotIn(
            "KeycloakRealmImport", [doc.get("kind") for doc in docs if isinstance(doc, dict)]
        )

    def test_sit_and_uat_overlays_seed_all_journey_users(self) -> None:
        expected = {
            "customer1": "750e8400-e29b-41d4-a716-446655440001",
            "customer2": "750e8400-e29b-41d4-a716-446655440004",
            "admin": "750e8400-e29b-41d4-a716-446655440005",
        }
        for overlay in ("sit", "uat"):
            with self.subTest(overlay=overlay):
                result = render(f"infrastructure/platform/identity/overlays/{overlay}")
                self.assertEqual(0, result.returncode, result.stderr)
                realm_import = next(
                    doc
                    for doc in yaml.safe_load_all(result.stdout)
                    if isinstance(doc, dict) and doc.get("kind") == "KeycloakRealmImport"
                )
                users = {
                    user["username"]: user
                    for user in realm_import["spec"]["realm"]["users"]
                }
                self.assertTrue({"customer1", "customer2", "admin", "backoffice"} <= set(users))
                for username, account_id in expected.items():
                    attributes = users[username].get("attributes") or {}
                    self.assertEqual(
                        [account_id],
                        attributes.get("accountId"),
                        f"{overlay}:{username} accountId",
                    )

    def test_sit_overlay_roles_scope_survives_patches(self) -> None:
        result = render("infrastructure/platform/identity/overlays/sit")
        self.assertEqual(0, result.returncode, result.stderr)
        realm_import = next(
            doc
            for doc in yaml.safe_load_all(result.stdout)
            if isinstance(doc, dict) and doc.get("kind") == "KeycloakRealmImport"
        )
        self.assert_roles_scope_issued_for_web_client(
            realm_import["spec"]["realm"], "rendered sit overlay"
        )

    def test_uat_per_service_overlays_point_at_uat_keycloak(self) -> None:
        # Root/per-service asymmetry guard (AUTH-REALM-ROLES-001 follow-up):
        # base points at the dev Keycloak in payu-sso; the per-service UAT
        # overlays must override to the UAT Keycloak or UAT tokens verify
        # against dev JWKS (INVALID_TOKEN) and code exchange hits dev KC.
        expectations = {
            "infrastructure/workloads/overlays/payu-uat/gateway-service": {
                "QUARKUS_OIDC_AUTH_SERVER_URL": "http://payu-keycloak-service.payu-uat.svc.cluster.local:8080/realms/payu",
            },
            "infrastructure/workloads/overlays/payu-uat/auth-service": {
                "PAYU_KEYCLOAK_SERVER_URL": "http://payu-keycloak-service.payu-uat.svc.cluster.local:8080",
            },
        }
        for overlay, expected_env in expectations.items():
            with self.subTest(overlay=overlay):
                result = render(overlay)
                self.assertEqual(0, result.returncode, result.stderr)
                deployment = next(
                    doc
                    for doc in yaml.safe_load_all(result.stdout)
                    if isinstance(doc, dict) and doc.get("kind") == "Deployment"
                )
                containers = deployment["spec"]["template"]["spec"]["containers"]
                env = {
                    item["name"]: item.get("value", "")
                    for container in containers
                    for item in container.get("env") or []
                }
                for name, expected_value in expected_env.items():
                    self.assertEqual(expected_value, env.get(name))
                for value in env.values():
                    self.assertNotIn("payu-keycloak-service.payu-sso", value)


if __name__ == "__main__":
    unittest.main()
