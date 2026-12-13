package id.payu.investment.integration;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Shared Testcontainers configuration for investment-service integration tests.
 */
@TestConfiguration
public class InvestmentTestConfig {

    static final String TEST_USER_ID = UUID.randomUUID().toString();

    @Bean
    @ServiceConnection
    static PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer("postgres:16-alpine")
                .withDatabaseName("investment_test")
                .withUsername("test")
                .withPassword("test");
    }

    @Bean
    public JwtDecoder jwtDecoder() {
        return token -> buildTestJwt(TEST_USER_ID);
    }

    /**
     * Test-profile mirror of the starter chain's posture: the starter
     * auto-configuration is @Profile("!test"), so without this bean Boot's
     * default chain authenticates even /actuator/health and the health
     * test sees 401 while deployed probes pass unauthenticated. Matchers
     * mirror WebSecurityAutoConfiguration exactly; JWT decoding delegates
     * to the fake JwtDecoder bean above. No @EnableMethodSecurity here —
     * @PreAuthorize stays inert in tests as it is today.
     */
    @Bean
    public SecurityFilterChain testSecurityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                .requestMatchers("/actuator/**").authenticated()
                .anyRequest().authenticated())
            .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> {}));
        return http.build();
    }

    static Jwt buildTestJwt(String userId) {
        return new Jwt(
                "test-token",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "RS256"),
                Map.of(
                        "sub", userId,
                        "iss", "https://fake-issuer.example.com",
                        "preferred_username", "testuser",
                        "realm_access", Map.of("roles", List.of("user", "investor")),
                        "scope", "openid profile email"
                )
        );
    }

    static String bearerToken() {
        return "Bearer test-token";
    }
}
