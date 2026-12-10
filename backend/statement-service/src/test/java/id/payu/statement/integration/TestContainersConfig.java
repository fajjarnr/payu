package id.payu.statement.integration;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Shared test configuration for statement-service integration tests.
 * Provides:
 * <ul>
 *   <li>Mock {@link JwtDecoder} that accepts any Bearer token and produces a
 *       deterministic {@link Jwt} with configurable claims</li>
 * </ul>
 * <p>
 * Uses H2 in-memory database configured in application-test.yml
 */
@TestConfiguration(proxyBeanMethods = false)
@org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
public class TestContainersConfig {

    /** Fixed customer ID used for all test tokens unless overridden. */
    public static final String TEST_CUSTOMER_ID = "00000000-0000-0000-0000-000000000001";
    public static final String TEST_ACCOUNT_NUMBER = "1234567890";

    private static final String ISSUER = "https://fake-issuer.example.com";

    /**
     * Mock JWT decoder that bypasses real token validation.
     * Every incoming token string is accepted and mapped to a JWT
     * with customer_id and account_id claims.
     */
    @Bean
    @Primary
    JwtDecoder jwtDecoder() {
        return token -> buildTestJwt(TEST_CUSTOMER_ID);
    }

    /**
     * Loop 30: test-profile resource-server chain (starter chain is
     * @Profile("!test")) defaults to SCOPE_* authorities only, so the mock
     * Jwt's "roles" claim must be mapped explicitly or hasRole checks deny all.
     */
    @Bean
    org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter jwtAuthenticationConverter() {
        org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter converter =
                new org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            java.util.List<org.springframework.security.core.GrantedAuthority> auths =
                    new java.util.ArrayList<>(new org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter().convert(jwt));
            Object roles = jwt.getClaim("roles");
            if (roles instanceof java.util.Collection<?> cols) {
                cols.forEach(r -> auths.add(new org.springframework.security.core.authority.SimpleGrantedAuthority(r.toString())));
            }
            return auths;
        });
        return converter;
    }

    /**
     * Loop 30: payu.outbox.enabled=false (test profile) removes the starter
     * bean StatementService requires. Sole caller discards the return value
     * (publishStatementGeneratedEvent), so a mock is behavior-faithful here.
     */
    @Bean
    @Primary
    id.payu.outbox.service.OutboxService outboxService() {
        return org.mockito.Mockito.mock(id.payu.outbox.service.OutboxService.class);
    }

    /**
     * Build a fake JWT with standard claims.
     *
     * @param customerId the customer ID to embed in claims
     * @return a fully-populated {@link Jwt}
     */
    public static Jwt buildTestJwt(String customerId) {
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plusSeconds(3600);

        return Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .header("typ", "JWT")
                .issuer(ISSUER)
                .subject(customerId)
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .claim("customer_id", customerId)
                .claim("account_id", TEST_ACCOUNT_NUMBER)
                .claim("scope", List.of("openid", "statement"))
                .claim("roles", List.of("ROLE_USER"))
                .build();
    }

    /**
     * Build admin JWT for admin-only endpoints.
     */
    public static Jwt buildAdminJwt() {
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plusSeconds(3600);

        return Jwt.withTokenValue("admin-token")
                .header("alg", "RS256")
                .header("typ", "JWT")
                .issuer(ISSUER)
                .subject(TEST_CUSTOMER_ID)
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .claim("customer_id", TEST_CUSTOMER_ID)
                .claim("account_id", TEST_ACCOUNT_NUMBER)
                .claim("scope", List.of("openid", "statement"))
                .claim("roles", List.of("ROLE_ADMIN"))
                .build();
    }

    /**
     * Returns a Bearer Authorization header value.
     */
    public static String bearerToken() {
        return "Bearer test-token";
    }

    /**
     * Returns admin Bearer Authorization header value.
     */
    public static String adminBearerToken() {
        return "Bearer admin-token";
    }

    /**
     * Context initializer referenced by integration tests.
     * Uses H2 in-memory database (configured in application-test.yml),
     * so no Testcontainers setup is needed here.
     */
    public static class Initializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        @Override
        public void initialize(ConfigurableApplicationContext applicationContext) {
            // No-op: H2 in-memory database is configured via application-test.yml
        }
    }
}
