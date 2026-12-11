package id.payu.security.keycloak;

import id.payu.security.keycloak.KeycloakJwtAuthoritiesConverter;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Characterization of KeycloakJwtAutoConfiguration bean wiring (loop 72)
 * via behavioral probes: JwtAuthenticationConverter in spring-security
 * 7.1.0 exposes no getter for its delegate, so property plumbing and
 * delegation are proven through convert() outcomes (same JWT shape as
 * KeycloakJwtAuthoritiesConverterTest), never private-field reflection.
 */
class KeycloakJwtAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    id.payu.security.keycloak.KeycloakJwtAutoConfiguration.class));

    static class CustomAuthoritiesConverter extends KeycloakJwtAuthoritiesConverter {
        CustomAuthoritiesConverter() {
            super(true);
        }

        @Override
        public java.util.Collection<org.springframework.security.core.GrantedAuthority> convert(Jwt jwt) {
            return List.of(new SimpleGrantedAuthority("CUSTOM"));
        }
    }

    private static Jwt jwtWithRealmRoles(String... roles) {
        return Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("sub", "user-1")
                .claim("realm_access", Map.of("roles", List.of(roles)))
                .claim("scope", "openid profile email")
                .build();
    }

    private static Set<String> authoritiesOf(JwtAuthenticationConverter converter, Jwt jwt) {
        return converter.convert(jwt).getAuthorities().stream()
                .map(org.springframework.security.core.GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
    }

    @Test
    void defaultsRegisterBothBeansAndDerivePermissions() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(KeycloakJwtAuthoritiesConverter.class);
            assertThat(context).hasSingleBean(JwtAuthenticationConverter.class);

            JwtAuthenticationConverter converter = context.getBean(JwtAuthenticationConverter.class);
            assertThat(authoritiesOf(converter, jwtWithRealmRoles("USER")))
                    .contains("ROLE_USER", "read:transaction");
        });
    }

    @Test
    void derivePermissionsFalseSkipsDerivedPermissionsBehaviorally() {
        runner.withPropertyValues("payu.security.keycloak.derive-permissions=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    JwtAuthenticationConverter converter = context.getBean(JwtAuthenticationConverter.class);
                    assertThat(authoritiesOf(converter, jwtWithRealmRoles("USER")))
                            .contains("ROLE_USER")
                            .doesNotContain("read:transaction");
                });
    }

    @Test
    void customJwtAuthenticationConverterBacksOff() {
        JwtAuthenticationConverter custom = new JwtAuthenticationConverter();
        runner.withBean(JwtAuthenticationConverter.class, () -> custom)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(JwtAuthenticationConverter.class)).isSameAs(custom);
                    assertThat(context).hasSingleBean(KeycloakJwtAuthoritiesConverter.class);
                });
    }

    @Test
    void customAuthoritiesConverterIsDelegatedToBehaviorally() {
        CustomAuthoritiesConverter custom = new CustomAuthoritiesConverter();
        runner.withBean(KeycloakJwtAuthoritiesConverter.class, () -> custom)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(KeycloakJwtAuthoritiesConverter.class)).isSameAs(custom);
                    JwtAuthenticationConverter converter = context.getBean(JwtAuthenticationConverter.class);
                    assertThat(authoritiesOf(converter, jwtWithRealmRoles("USER")))
                            .contains("CUSTOM")
                            .doesNotContain("ROLE_USER", "read:transaction");
                });
    }
}
