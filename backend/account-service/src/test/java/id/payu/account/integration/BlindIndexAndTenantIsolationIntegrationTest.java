package id.payu.account.integration;

import id.payu.account.adapter.client.DukcapilSimulatorClient;
import id.payu.account.adapter.client.IdentityProviderAdapter;
import id.payu.account.adapter.persistence.UserBlindIndexBackfillBatch;
import id.payu.account.adapter.persistence.repository.UserRepository;
import id.payu.account.application.service.UserApplicationService;
import id.payu.account.domain.model.User;
import id.payu.account.interfaces.dto.RegisterUserRequest;
import id.payu.account.interfaces.dto.VerifyNikResponse;
import id.payu.security.multitenancy.TenantContext;
import id.payu.security.crypto.BlindIndexService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

/**
 * ACCOUNT-001 + ACCOUNT-003 integration: blind-index PII lookup with real
 * PostgreSQL, and cross-tenant isolation through the enforced tenant filter.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Testcontainers(disabledWithoutDocker = true)
@ActiveProfiles("test")
@DisplayName("Blind index and tenant isolation integration")
@org.junit.jupiter.api.Tag("integration")
class BlindIndexAndTenantIsolationIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    private UserApplicationService userApplicationService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private id.payu.account.domain.port.out.UserPersistencePort userPersistencePort;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private BlindIndexService blindIndexService;

    @Autowired
    private UserBlindIndexBackfillBatch blindIndexBackfillBatch;

    @MockitoBean
    private DukcapilSimulatorClient dukcapilSimulatorClient;

    @MockitoBean
    private IdentityProviderAdapter identityProviderAdapter;

    private static final String EMAIL = "blindindex@example.com";
    private static final String PHONE = "+6281999000111";

    @BeforeAll
    static void startContainer() {
        postgres.start();
    }

    @AfterAll
    static void stopContainer() {
        postgres.stop();
    }

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        // App binds spring.datasource.primary.hikari.*; plain spring.datasource.url is ignored.
         registry.add("spring.datasource.primary.hikari.jdbc-url", postgres::getJdbcUrl);
         registry.add("spring.datasource.primary.hikari.username", postgres::getUsername);
         registry.add("spring.datasource.primary.hikari.password", postgres::getPassword);
         registry.add("spring.datasource.primary.hikari.driver-class-name", () -> "org.postgresql.Driver");
         registry.add("spring.jpa.properties.hibernate.dialect", () -> "org.hibernate.dialect.PostgreSQLDialect");
         registry.add("spring.flyway.enabled", () -> "true");
        // Prove the Flyway schema (V105 composite uniques), not a
        // Hibernate-generated one: application-test.yml still says create-drop.
        // (TC superuser bypasses V107 FORCE RLS; isolation proven here is the
        // explicit tenant predicate + composite uniques, not RLS.)
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "none");
    }

    @AfterEach
    void clearTenant() {
        // Unique email/phone/NIK per registration means rows never collide (V115).
        TenantContext.clear();
    }

    private static String uniqueEmail() {
        return "blind-" + UUID.randomUUID() + "@example.com";
    }

    private static final java.util.concurrent.atomic.AtomicInteger NIK_COUNTER =
            new java.util.concurrent.atomic.AtomicInteger();

    private static String uniqueNik() {
        return String.format("3201234567%06d", NIK_COUNTER.incrementAndGet());
    }

    @Test
    @DisplayName("email lookup works through the blind index and ciphertext stays at rest")
    void emailLookupWorksAndPlaintextNeverPersisted() throws Exception {
        String email = uniqueEmail();
        User registered = register(email, PHONE, "blindindex-user");

        Optional<User> byEmail = userPersistencePort.findByEmail(email);
        assertThat(byEmail).isPresent();
        assertThat(byEmail.get().getId()).isEqualTo(registered.getId());

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT email, email_hash, phone_number_hash FROM users WHERE id = ?::uuid",
                registered.getId().toString());
        assertThat(row.get("email")).isNotEqualTo(email);
        assertThat(row.get("email_hash"))
                .isEqualTo(blindIndexService.index(email.trim().toLowerCase(Locale.ROOT)));
        assertThat(row.get("phone_number_hash"))
                .isEqualTo(blindIndexService.index(PHONE.trim()));
    }

    @Test
    @DisplayName("duplicate email is rejected in the same tenant")
    void duplicateEmailRejectedInSameTenant() throws Exception {
        String email = uniqueEmail();
        register(email, "+6281999000222", "dup-user-1");
        assertThatThrownBy(() -> register(email, "+6281999000333", "dup-user-2"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Email already exists");
    }

    @Test
    @DisplayName("the same email may exist in a different tenant (tenant-scoped uniqueness)")
    void sameEmailAllowedInDifferentTenant() throws Exception {
        String email = uniqueEmail();
        register(email, "+6281999000444", "tenant-a-user");
        TenantContext.setTenantId("tenant-b");
        User second = register(email, "+6281999000555", "tenant-b-user");

        assertThat(second.getId()).isNotNull();
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT tenant_id FROM users WHERE id = ?::uuid", second.getId().toString());
        assertThat(row.get("tenant_id")).isEqualTo("tenant-b");
    }

    @Test
    @DisplayName("same username may exist in a different tenant (V116 composite uniqueness)")
    void sameUsernameAllowedInDifferentTenant() throws Exception {
        String username = "shared-" + UUID.randomUUID().toString().substring(0, 8);
        TenantContext.setTenantId("tenant-a");
        register(uniqueEmail(), "+6281999000711", username);
        TenantContext.setTenantId("tenant-b");
        User second = register(uniqueEmail(), "+6281999000712", username);

        assertThat(second.getId()).isNotNull();
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT tenant_id FROM users WHERE id = ?::uuid", second.getId().toString());
        assertThat(row.get("tenant_id")).isEqualTo("tenant-b");
    }

    @Test
    @DisplayName("legacy V113 seed rows with NULL hashes are backfilled")
    void legacySeededRowsAreBackfilled() {
        TenantContext.setTenantId("default");
        assertThat(userPersistencePort.existsByEmail("customer1@payu.fajjjar.my.id")).isFalse();
        assertThat(blindIndexBackfillBatch.migrateNextBatch()).isGreaterThanOrEqualTo(6);

        assertThat(userPersistencePort.existsByEmail("customer1@payu.fajjjar.my.id")).isTrue();
        assertThat(userPersistencePort.existsByNik("3201234567890001")).isTrue();
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT email_hash, phone_number_hash FROM users WHERE id = '650e8400-e29b-41d4-a716-446655440001'::uuid");
        assertThat(row.get("email_hash")).isEqualTo(
                blindIndexService.index("customer1@payu.fajjjar.my.id"));
        assertThat(row.get("phone_number_hash")).isEqualTo(
                blindIndexService.index("+6281234567890"));
    }

    @Test
    @DisplayName("phone lookup is isolated across tenants")
    void phoneLookupIsolatedAcrossTenants() throws Exception {
        TenantContext.setTenantId("tenant-a");
        register(uniqueEmail(), PHONE, "tenant-a-phone-user");

        TenantContext.setTenantId("tenant-b");
        assertThat(userPersistencePort.findByPhoneNumber(PHONE)).isEmpty();

        TenantContext.setTenantId("tenant-a");
        assertThat(userPersistencePort.findByPhoneNumber(PHONE)).isPresent();
    }

    @Test
    @DisplayName("duplicate NIK is rejected in the same tenant")
    void duplicateNikRejectedInSameTenant() throws Exception {
        String nik = uniqueNik();
        register(uniqueEmail(), "+6281999000666", "nik-user-1", nik);
        assertThatThrownBy(() -> register(uniqueEmail(), "+6281999000777", "nik-user-2", nik))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("NIK already exists");
    }

    @Test
    @DisplayName("the same NIK may exist in a different tenant (tenant-scoped uniqueness)")
    void sameNikAllowedInDifferentTenant() throws Exception {
        String nik = uniqueNik();
        register(uniqueEmail(), "+6281999000888", "nik-tenant-a-user", nik);
        TenantContext.setTenantId("tenant-b");
        User second = register(uniqueEmail(), "+6281999000999", "nik-tenant-b-user", nik);

        assertThat(second.getId()).isNotNull();
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT tenant_id, nik_hash FROM profiles WHERE id = ?::uuid", second.getId().toString());
        assertThat(row.get("tenant_id")).isEqualTo("tenant-b");
        assertThat(row.get("nik_hash")).isEqualTo(blindIndexService.index(nik));
    }

    private User register(String email, String phone, String username) throws Exception {
        return register(email, phone, username, uniqueNik());
    }

    private User register(String email, String phone, String username, String nik) throws Exception {
        RegisterUserRequest request = new RegisterUserRequest(
                UUID.randomUUID().toString(),
                username,
                email,
                phone,
                "Blind Index Tester",
                nik,
                "SecureP@ss123"
        );
        given(identityProviderAdapter.provisionUser(any(), any(), any(), any()))
                .willReturn("iam-" + username);
        given(dukcapilSimulatorClient.verifyNik(any()))
                .willReturn(new VerifyNikResponse(
                        UUID.randomUUID().toString(),
                        request.nik(),
                        true,
                        request.fullName(),
                        "Jakarta",
                        LocalDate.of(1990, 1, 1),
                        "MALE",
                        "Jl. Test",
                        "ACTIVE",
                        "00",
                        "Success"
                ));
        return userApplicationService.registerUser(request).get();
    }
}
