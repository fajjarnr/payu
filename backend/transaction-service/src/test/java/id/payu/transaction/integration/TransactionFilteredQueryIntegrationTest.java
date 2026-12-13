package id.payu.transaction.integration;

import static org.assertj.core.api.Assertions.assertThat;

import id.payu.transaction.adapter.persistence.entity.TransactionEntity;
import id.payu.transaction.adapter.persistence.repository.TransactionJpaRepository;
import id.payu.transaction.config.TestcontainersConfig;
import id.payu.transaction.domain.model.TransactionStatus;
import id.payu.transaction.domain.model.TransactionType;
import id.payu.transaction.domain.port.out.TransactionPersistencePort;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * TXN-FILTERED-JPQL-SLICE-001: real PostgreSQL execution proof for the
 * filtered account-transactions query, exercised through the persistence
 * port (handler → adapter → Specification). History: the loop-176 version
 * of this test targeted the {@code (:param IS NULL OR ...)} JPQL directly
 * and was only ever compiled + skipped on dockerless hosts; first real
 * execution (2026-12-13, rootful Podman Postgres 16) failed 7/7 with PG
 * 42P18 "could not determine data type of parameter $7" — the same error
 * the live payu-dev cluster served as HTTP 500. The JPQL was replaced by
 * a JPA Specification that adds predicates only for non-null filters
 * (no untyped NULL parameters); this test now pins that production path.
 * The all-null case is the dominant production caller shape.
 *
 * <p>Wiring mirrors {@code OutboxAtomicityIntegrationTest} (proven module
 * pattern): PG Testcontainers with real Flyway schema; {@code @DataJpaTest}
 * does not exist on Boot 4.1, hence {@code @SpringBootTest}. The
 * {@code @Tag("integration")} deviates from sibling ITs deliberately so the
 * default surefire exclusion applies. Dockerless hosts skip via
 * {@code disabledWithoutDocker} — execution proof requires a container
 * runtime, e.g.:
 * {@code DOCKER_HOST=tcp://127.0.0.1:23750
 * TESTCONTAINERS_RYUK_DISABLED=true mvn -f backend/pom.xml test
 * -pl :transaction-service -am
 * -Dtest=TransactionFilteredQueryIntegrationTest
 * -Dtest.excluded.groups=} (7/7 green expected).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"payu.grpc.server.port=0", "spring.jpa.hibernate.ddl-auto=none"})
@Import(TestcontainersConfig.class)
@Testcontainers(disabledWithoutDocker = true)
@Tag("integration")
@DisplayName("TXN-FILTERED-JPQL-SLICE-001 — filtered query real PG execution")
class TransactionFilteredQueryIntegrationTest {

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        // App binds spring.datasource.primary.hikari.*; plain spring.datasource.url is ignored.
        registry.add("spring.datasource.primary.hikari.jdbc-url", () -> {
            if (!TestcontainersConfig.POSTGRESQL.isRunning()) {
                TestcontainersConfig.POSTGRESQL.start();
            }
            return TestcontainersConfig.POSTGRESQL.getJdbcUrl();
        });
        registry.add("spring.datasource.primary.hikari.username", TestcontainersConfig.POSTGRESQL::getUsername);
        registry.add("spring.datasource.primary.hikari.password", TestcontainersConfig.POSTGRESQL::getPassword);
        registry.add("spring.datasource.primary.hikari.driver-class-name", () -> "org.postgresql.Driver");
    }

    private static final UUID ACCOUNT_A = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID ACCOUNT_C = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");

    private static final Instant T1 = Instant.parse("2026-01-10T00:00:00Z");
    private static final Instant T2 = Instant.parse("2026-01-20T00:00:00Z");
    private static final Instant T3 = Instant.parse("2026-02-10T00:00:00Z");
    private static final Instant T4 = Instant.parse("2026-02-20T00:00:00Z");

    @Autowired
    private TransactionJpaRepository repository;

    @Autowired
    private TransactionPersistencePort persistencePort;

    @BeforeEach
    void seed() {
        repository.deleteAll();
        repository.save(tx("REF-T1", ACCOUNT_A, null, TransactionStatus.COMPLETED, TransactionType.INTERNAL_TRANSFER, T1));
        repository.save(tx("REF-T2", ACCOUNT_A, null, TransactionStatus.PENDING, TransactionType.INTERNAL_TRANSFER, T2));
        repository.save(tx("REF-T3", null, ACCOUNT_A, TransactionStatus.COMPLETED, TransactionType.BIFAST_TRANSFER, T3));
        repository.save(tx("REF-T4", ACCOUNT_A, null, TransactionStatus.FAILED, TransactionType.QRIS_PAYMENT, T4));
        repository.save(tx("REF-T5", ACCOUNT_C, null, TransactionStatus.COMPLETED, TransactionType.INTERNAL_TRANSFER,
                Instant.parse("2026-01-15T00:00:00Z")));
    }

    private TransactionEntity tx(String ref, UUID sender, UUID recipient,
                                 TransactionStatus status, TransactionType type, Instant createdAt) {
        return TransactionEntity.builder()
                .referenceNumber(ref + "-" + UUID.randomUUID().toString().substring(0, 8))
                .senderAccountId(sender != null ? sender : ACCOUNT_C)
                .recipientAccountId(recipient)
                .status(status)
                .type(type)
                .amountValue(new BigDecimal("100.00"))
                .currencyCode("IDR")
                .createdAt(createdAt)
                .updatedAt(createdAt)
                .build();
    }

    private Set<String> refs(java.util.List<TransactionEntity> rows) {
        return rows.stream()
                .map(e -> e.getReferenceNumber().substring(0, 6))
                .collect(Collectors.toSet());
    }

    private void assertParity(Set<String> expected, TransactionStatus status, TransactionType type,
                              Instant start, Instant end) {
        var rows = persistencePort.findByAccountIdFiltered(
                ACCOUNT_A, status, type, start, end, 0, 100, "createdAt", false);
        long count = persistencePort.countByAccountIdFiltered(ACCOUNT_A, status, type, start, end);
        assertThat(refs(rows)).isEqualTo(expected);
        assertThat(count).isEqualTo(expected.size());
    }

    @Test
    @DisplayName("all-null params (dominant caller) return both legs, exclude other accounts")
    void allNullParams() {
        assertParity(Set.of("REF-T1", "REF-T2", "REF-T3", "REF-T4"), null, null, null, null);
    }

    @Test
    @DisplayName("status filter alone")
    void statusFilter() {
        assertParity(Set.of("REF-T1", "REF-T3"), TransactionStatus.COMPLETED, null, null, null);
    }

    @Test
    @DisplayName("type filter alone")
    void typeFilter() {
        assertParity(Set.of("REF-T1", "REF-T2"), null, TransactionType.INTERNAL_TRANSFER, null, null);
    }

    @Test
    @DisplayName("startDate bound is inclusive (>= exact instant)")
    void startDateInclusive() {
        assertParity(Set.of("REF-T2", "REF-T3", "REF-T4"), null, null, T2, null);
    }

    @Test
    @DisplayName("endDate bound is inclusive (<= exact instant)")
    void endDateInclusive() {
        assertParity(Set.of("REF-T1", "REF-T2"), null, null, null, T2);
    }

    @Test
    @DisplayName("combined status+type+range")
    void combined() {
        assertParity(Set.of("REF-T1"), TransactionStatus.COMPLETED, TransactionType.INTERNAL_TRANSFER,
                Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-01-31T00:00:00Z"));
    }

    @Test
    @DisplayName("status with no matches returns empty and zero count")
    void noMatches() {
        assertParity(Set.of(), TransactionStatus.CANCELLED, null, null, null);
    }
}
