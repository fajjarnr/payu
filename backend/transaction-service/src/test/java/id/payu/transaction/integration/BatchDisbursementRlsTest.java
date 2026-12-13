package id.payu.transaction.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import id.payu.outbox.service.OutboxService;
import id.payu.security.multitenancy.TenantContext;
import id.payu.transaction.adapter.persistence.BatchDisbursementPersistenceAdapter;
import id.payu.transaction.adapter.persistence.DisbursementPersistenceAdapter;
import id.payu.transaction.application.service.BatchDisbursementService;
import id.payu.transaction.application.service.DisbursementService;
import id.payu.transaction.config.TestcontainersConfig;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * RLS-DECLARED-QUERY-TX-001 (Kafka entry): {@code processBatchItems} ran
 * its whole body in one {@code @Transactional} on the listener thread —
 * no tenant context, binder settled on {@code 'default'}, so
 * partner-tenant batches were "not found" (thrown, redelivered forever)
 * and never processed. Same class as billing's processScheduledCharge.
 *
 * <p>Faithful conditions mirror TransactionSchedulerRlsTest: real
 * proxied adapters, non-superuser app role, production FORCE RLS,
 * manual service construction (no listener container), mocked
 * DisbursementService verified per partner item.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "payu.grpc.server.port=0",
                "spring.jpa.hibernate.ddl-auto=none",
                "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect",
                "spring.datasource.primary.hikari.driver-class-name=org.postgresql.Driver",
                "spring.task.scheduling.enabled=false"
        })
@Import(TestcontainersConfig.class)
@Testcontainers(disabledWithoutDocker = true)
@Tag("integration")
@DisplayName("BatchDisbursement listener — tenant-scoped batch processing under FORCE RLS")
class BatchDisbursementRlsTest {

    private static final String APP_USER = "payu_app";
    private static final String APP_PASSWORD = "app";

    private static final UUID ACCOUNT = UUID.fromString("750e8400-e29b-41d4-a716-446655440001");
    private static final UUID BATCH_DEFAULT = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID BATCH_PARTNER = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID ITEM_DEF_1 = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID ITEM_PAR_1 = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID ITEM_PAR_2 = UUID.fromString("55555555-5555-5555-5555-555555555555");

    private static final String TOPIC = "payu.transaction.disbursement-batch.v1";

    @DynamicPropertySource
    static void datasourceProps(DynamicPropertyRegistry registry) throws Exception {
        if (!TestcontainersConfig.POSTGRESQL.isRunning()) {
            TestcontainersConfig.POSTGRESQL.start();
        }
        try (Connection c = DriverManager.getConnection(TestcontainersConfig.POSTGRESQL.getJdbcUrl(),
                TestcontainersConfig.POSTGRESQL.getUsername(), TestcontainersConfig.POSTGRESQL.getPassword());
             Statement st = c.createStatement()) {
            st.execute("DO $$ BEGIN "
                    + "IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '" + APP_USER + "') THEN "
                    + "CREATE ROLE " + APP_USER + " LOGIN PASSWORD '" + APP_PASSWORD + "'; "
                    + "END IF; END $$");
            st.execute("GRANT CREATE, USAGE ON SCHEMA public TO " + APP_USER);
        }
        registry.add("spring.datasource.primary.hikari.jdbc-url", TestcontainersConfig.POSTGRESQL::getJdbcUrl);
        registry.add("spring.datasource.primary.hikari.username", () -> APP_USER);
        registry.add("spring.datasource.primary.hikari.password", () -> APP_PASSWORD);
        registry.add("spring.datasource.primary.hikari.driver-class-name", () -> "org.postgresql.Driver");
    }

    @MockitoBean(name = "taskScheduler")
    private org.springframework.scheduling.TaskScheduler taskScheduler;

    @Autowired
    private BatchDisbursementPersistenceAdapter batchAdapter;

    @Autowired
    private DisbursementPersistenceAdapter disbursementAdapter;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void seedAsOwner() throws Exception {
        TenantContext.clear();
        try (Connection c = DriverManager.getConnection(TestcontainersConfig.POSTGRESQL.getJdbcUrl(),
                TestcontainersConfig.POSTGRESQL.getUsername(), TestcontainersConfig.POSTGRESQL.getPassword());
             Statement st = c.createStatement()) {
            st.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO " + APP_USER);
            st.execute("GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO " + APP_USER);
            st.execute("DELETE FROM disbursements");
            st.execute("DELETE FROM batch_disbursements");
            insertBatch(st, BATCH_DEFAULT, "batch-def-1", "default");
            insertBatch(st, BATCH_PARTNER, "batch-par-1", "partner-tx");
            insertItem(st, ITEM_DEF_1, "idem-def-1", BATCH_DEFAULT, "default");
            insertItem(st, ITEM_PAR_1, "idem-par-1", BATCH_PARTNER, "partner-tx");
            insertItem(st, ITEM_PAR_2, "idem-par-2", BATCH_PARTNER, "partner-tx");
        }
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    private static void insertBatch(Statement st, UUID id, String idempotencyKey, String tenant) throws Exception {
        st.execute("INSERT INTO batch_disbursements (id, idempotency_key, source_account_id, name, status,"
                + " tenant_id, version, created_at) VALUES ('" + id + "', '" + idempotencyKey + "', '" + ACCOUNT
                + "', 'Batch " + idempotencyKey + "', 'PROCESSING', '" + tenant + "', 0, CURRENT_TIMESTAMP)");
    }

    private static void insertItem(Statement st, UUID id, String idempotencyKey, UUID batchId, String tenant)
            throws Exception {
        st.execute("INSERT INTO disbursements (id, idempotency_key, source_account_id, amount, currency,"
                + " bank_code, account_number, account_name, status, batch_id, tenant_id, version, created_at)"
                + " VALUES ('" + id + "', '" + idempotencyKey + "', '" + ACCOUNT + "', 25000, 'IDR', 'BCA',"
                + " '1234567890', 'Recipient', 'PENDING', '" + batchId + "', '" + tenant + "', 0,"
                + " CURRENT_TIMESTAMP)");
    }

    private BatchDisbursementService service(DisbursementService disbursementService) {
        return new BatchDisbursementService(batchAdapter, disbursementAdapter, disbursementService,
                Mockito.mock(OutboxService.class), transactionManager);
    }

    private static ConsumerRecord<String, String> recordFor(UUID batchId) {
        return new ConsumerRecord<>(TOPIC, 0, 0L, batchId.toString(), batchId.toString());
    }

    @Test
    void partnerBatchItemsAreProcessedUnderOwningTenant() {
        DisbursementService disbursementService = Mockito.mock(DisbursementService.class);
        // Capture the tenant in force DURING processing: the mock performs
        // no DB access, so invocation verification alone would stay green
        // if the per-item tenant switch were removed (TransactionSchedulerRlsTest precedent).
        java.util.List<String> seenTenants = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        Mockito.doAnswer(inv -> {
            seenTenants.add(TenantContext.getTenantId());
            return null;
        }).when(disbursementService).processDisbursement(any());

        service(disbursementService).processBatchItems(recordFor(BATCH_PARTNER));

        verify(disbursementService, times(1)).processDisbursement(ITEM_PAR_1);
        verify(disbursementService, times(1)).processDisbursement(ITEM_PAR_2);
        assertThat(seenTenants).containsExactly("partner-tx", "partner-tx");
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }

    @Test
    void defaultBatchStillProcesses() {
        DisbursementService disbursementService = Mockito.mock(DisbursementService.class);
        java.util.List<String> seenTenants = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        Mockito.doAnswer(inv -> {
            seenTenants.add(TenantContext.getTenantId());
            return null;
        }).when(disbursementService).processDisbursement(any());

        service(disbursementService).processBatchItems(recordFor(BATCH_DEFAULT));

        verify(disbursementService, times(1)).processDisbursement(ITEM_DEF_1);
        assertThat(seenTenants).containsExactly("default");
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }

    @Test
    void unknownBatchStillThrowsForRedelivery() {
        DisbursementService disbursementService = Mockito.mock(DisbursementService.class);

        assertThatThrownBy(() -> service(disbursementService).processBatchItems(recordFor(UUID.randomUUID())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Batch not found");
        verify(disbursementService, never()).processDisbursement(any());
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }
}
