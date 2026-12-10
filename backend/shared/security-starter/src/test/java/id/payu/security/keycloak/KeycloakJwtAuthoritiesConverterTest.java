package id.payu.security.keycloak;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Behavior contract for {@link KeycloakJwtAuthoritiesConverter}.
 *
 * <p>Realm roles in every PayU realm are uppercase (USER, ADMIN, BACKOFFICE, ...).
 * Regression context AUTH-REALM-ROLES-001: tokens without realm_access derive
 * no read:* permissions and every hasAuthority('read:*') endpoint 403s.
 */
class KeycloakJwtAuthoritiesConverterTest {

    private static final List<String> USER_PERMISSIONS = List.of(
            "read:wallet", "write:wallet",
            "read:transaction", "write:transaction",
            "write:payment",
            "read:account", "write:account");

    private final KeycloakJwtAuthoritiesConverter converter =
            new KeycloakJwtAuthoritiesConverter();

    private static Set<String> authoritiesOf(KeycloakJwtAuthoritiesConverter converter, Jwt jwt) {
        return converter.convert(jwt).stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
    }

    private Set<String> authoritiesOf(Jwt jwt) {
        return authoritiesOf(converter, jwt);
    }

    private static Jwt jwtWithRealmRoles(String... roles) {
        return Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("sub", "user-1")
                .claim("realm_access", Map.of("roles", List.of(roles)))
                .claim("scope", "openid profile email")
                .build();
    }

    @Test
    void uppercaseUserRoleDerivesUserPermissions() {
        Set<String> authorities = authoritiesOf(jwtWithRealmRoles("USER"));

        assertThat(authorities).contains("ROLE_USER");
        assertThat(authorities).containsAll(USER_PERMISSIONS);
        assertThat(authorities).contains("SCOPE_openid", "SCOPE_profile", "SCOPE_email");
    }

    @Test
    void uppercaseAdminRoleDerivesUserPermissions() {
        Set<String> authorities = authoritiesOf(jwtWithRealmRoles("ADMIN"));

        assertThat(authorities).containsExactlyInAnyOrder(
                "ROLE_ADMIN", "ROLE_USER",
                "read:wallet", "write:wallet",
                "read:transaction", "write:transaction",
                "write:payment",
                "read:account", "write:account",
                "SCOPE_openid", "SCOPE_profile", "SCOPE_email");
    }

    @Test
    void nearMissRoleNameDerivesNothing() {
        Set<String> authorities = authoritiesOf(jwtWithRealmRoles("ADMINISTRATOR"));

        assertThat(authorities).doesNotContain("ROLE_ADMIN", "ROLE_USER", "read:transaction");
    }

    @Test
    void nullRoleElementDoesNotThrowAndStillDerives() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("sub", "user-1")
                .claim("realm_access",
                        Map.of("roles", java.util.Arrays.asList("USER", null)))
                .build();

        assertThat(authoritiesOf(jwt)).contains("read:transaction");
    }

    @Test
    void lowercaseAdminRoleStillDerivesCanonicalRoles() {
        Set<String> authorities = authoritiesOf(jwtWithRealmRoles("admin"));

        assertThat(authorities).contains("ROLE_ADMIN", "ROLE_USER");
        assertThat(authorities).containsAll(USER_PERMISSIONS);
    }

    @Test
    void uppercaseBackofficeRoleMapsToRoleBackoffice() {
        assertThat(authoritiesOf(jwtWithRealmRoles("BACKOFFICE")))
                .contains("ROLE_BACKOFFICE")
                .doesNotContain(USER_PERMISSIONS.get(0));
    }

    @Test
    void lowercaseBackofficeRoleStillMapsToCanonicalRole() {
        assertThat(authoritiesOf(jwtWithRealmRoles("backoffice")))
                .contains("ROLE_BACKOFFICE");
    }

    @Test
    void uppercasePartnerAndSystemRolesMap() {
        assertThat(authoritiesOf(jwtWithRealmRoles("PARTNER"))).contains("ROLE_PARTNER");
        assertThat(authoritiesOf(jwtWithRealmRoles("SYSTEM"))).contains("ROLE_SYSTEM");
    }

    @Test
    void defaultRolesPayuDerivesUserPermissions() {
        Set<String> authorities = authoritiesOf(jwtWithRealmRoles("default-roles-payu"));

        assertThat(authorities).contains("ROLE_USER");
        assertThat(authorities).containsAll(USER_PERMISSIONS);
    }

    @Test
    void uppercaseDefaultRolesPayuDerivesUserPermissions() {
        Set<String> authorities = authoritiesOf(jwtWithRealmRoles("DEFAULT-ROLES-PAYU"));

        assertThat(authorities).contains("ROLE_USER");
        assertThat(authorities).containsAll(USER_PERMISSIONS);
    }

    @Test
    void seededAdminShapeUnchanged() {
        Set<String> authorities = authoritiesOf(jwtWithRealmRoles("ADMIN", "USER"));

        assertThat(authorities).contains("ROLE_ADMIN", "ROLE_USER");
        assertThat(authorities).containsAll(USER_PERMISSIONS);
    }

    @Test
    void scopeOnlyTokenDerivesNoPermissions() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("sub", "user-1")
                .claim("scope", "openid profile email")
                .build();

        Set<String> authorities = authoritiesOf(jwt);

        assertThat(authorities).contains("SCOPE_openid", "SCOPE_profile", "SCOPE_email");
        assertThat(authorities).doesNotContain("read:transaction", "ROLE_USER");
    }

    @Test
    void resourceAccessRoleDoesNotDerivePermissions() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("sub", "user-1")
                .claim("resource_access",
                        Map.of("payu-backend", Map.of("roles", List.of("admin"))))
                .build();

        Set<String> authorities = authoritiesOf(jwt);

        assertThat(authorities).contains("ROLE_admin");
        assertThat(authorities).doesNotContain("read:transaction", "ROLE_ADMIN", "ROLE_USER");
    }

    @Test
    void flatRolesClaimFallbackFeedsDerivation() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("sub", "user-1")
                .claim("roles", List.of("ADMIN"))
                .build();

        Set<String> authorities = authoritiesOf(jwt);

        assertThat(authorities).contains("ROLE_ADMIN");
        assertThat(authorities).containsAll(USER_PERMISSIONS);
    }

    @Test
    void nonListRealmRolesFallsBackToFlatClaim() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("sub", "user-1")
                .claim("realm_access", Map.of("roles", "USER"))
                .claim("roles", List.of("USER"))
                .build();

        assertThat(authoritiesOf(jwt)).contains("read:transaction");
    }

    @Test
    void nonListRealmRolesWithoutFlatClaimIsEmpty() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("sub", "user-1")
                .claim("realm_access", Map.of("roles", "USER"))
                .build();

        assertThat(authoritiesOf(jwt)).doesNotContain("read:transaction", "ROLE_USER");
    }

    @Test
    void derivePermissionsDisabledSkipsPermissions() {
        Set<String> authorities = authoritiesOf(
                new KeycloakJwtAuthoritiesConverter(false), jwtWithRealmRoles("USER"));

        assertThat(authorities).contains("ROLE_USER");
        assertThat(authorities).doesNotContain("read:transaction");
    }

    @Test
    void emptyClaimsYieldNoAuthorities() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("sub", "user-1")
                .build();

        assertThat(authoritiesOf(jwt)).isEmpty();
    }
}
