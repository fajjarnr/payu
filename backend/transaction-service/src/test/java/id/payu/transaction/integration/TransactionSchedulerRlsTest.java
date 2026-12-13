package id.payu.transaction.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.security.multitenancy.TenantContext;
import id.payu.transaction.adapter.persistence.ScheduledTransferPersistenceAdapter;
import id.payu.transaction.adapter.persistence.TransactionPersistenceAdapter;
import id.payu.transaction.application.scheduler.ReconciliationScheduler;
import id.payu.transaction.application.scheduler.ScheduledTransferScheduler;
import id.payu.transaction.application.service.ScheduledTransferService;
import id.payu.transaction.config.TestcontainersConfig;
import id.payu.transaction.domain.port.out.TransferStatusPort;
import id.payu.transaction.domain.port.out.WalletServicePort;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * RLS-DECLARED-QUERY-TX-001 (transaction-service schedulers): the
 * scheduled-transfer sweep and the reconciliation sweep read through
 * declared queries from non-transactional scheduler threads. Without
 * an explicit transaction the reads ran in autocommit (GUC never
 * bound → empty under FORCE RLS), and even with a transaction the
 * binder would fall back to tenant 'default', hiding partner-tenant
 * rows. Production shape: SYSTEM-scoped sweep read, then the owning
 * tenant restored per row before processing/writes (TenantEntityListener
 * validates entity tenant against an explicitly-set context).
 *
 * <p>Schedulers are constructed manually over the real proxied
 * adapters so no ShedLock proxy machinery participates; downstream
 * processing is mocked and verified per seeded tenant.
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
@DisplayName("RLS-DECLARED-QUERY-TX-001 transaction schedulers — SYSTEM sweep reads under FORCE RLS")
class TransactionSchedulerRlsTest {

    private static final String APP_USER = "payu_app";
    private static final String APP_PASSWORD = "app";

    private static final UUID ACCOUNT = UUID.fromString("750e8400-e29b-41d4-a716-446655440001");
    private static final UUID SCHED_DEFAULT = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID SCHED_PARTNER = UUID.fromString("66666666-7777-8888-9999-000000000000");
    private static final UUID TX_PENDING_PARTNER = UUID.fromString("12121212-3434-5656-7878-909090909090");
    private static final String PENDING_REF = "REF-PENDING-PARTNER";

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

    // spring.task.scheduling.enabled=false does NOT stop @EnableScheduling:
    // keep background sweeps off the seeded rows (wallet IT precedent).
    @MockitoBean(name = "taskScheduler")
    private org.springframework.scheduling.TaskScheduler taskScheduler;

    @Autowired
    private ScheduledTransferPersistenceAdapter scheduledAdapter;

    @Autowired
    private TransactionPersistenceAdapter transactionAdapter;

    @BeforeEach
    void seedAsOwner() throws Exception {
        TenantContext.clear();
        try (Connection c = DriverManager.getConnection(TestcontainersConfig.POSTGRESQL.getJdbcUrl(),
                TestcontainersConfig.POSTGRESQL.getUsername(), TestcontainersConfig.POSTGRESQL.getPassword());
             Statement st = c.createStatement()) {
            st.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO " + APP_USER);
            st.execute("GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO " + APP_USER);
            st.execute("DELETE FROM scheduled_transfers");
            st.execute("DELETE FROM transactions");
            insertScheduled(st, SCHED_DEFAULT, "SCHED-HARNESS-DEF", "default");
            insertScheduled(st, SCHED_PARTNER, "SCHED-HARNESS-PAR", "partner-tx");
            st.execute("INSERT INTO transactions (id, reference_number, sender_account_id, type, amount,"
                    + " currency, status, tenant_id, version, created_at, updated_at) VALUES ("
                    + "'" + TX_PENDING_PARTNER + "', '" + PENDING_REF + "', '" + ACCOUNT
                    + "', 'INTERNAL_TRANSFER', 75000, 'IDR', 'PENDING', 'partner-tx', 0,"
                    + " NOW() - INTERVAL '1 hour', NOW())");
        }
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    private static void insertScheduled(Statement st, UUID id, String ref, String tenant) throws Exception {
        st.execute("INSERT INTO scheduled_transfers (id, reference_number, sender_account_id,"
                + " recipient_account_number, transfer_type, amount, currency, schedule_type, start_date,"
                + " next_execution_date, status, tenant_id, version, created_at, updated_at) VALUES ("
                + "'" + id + "', '" + ref + "', '" + ACCOUNT + "', '1234567890',"
                + " 'INTERNAL_TRANSFER', 50000, 'IDR', 'ONE_TIME', '2026-01-01T00:00:00Z',"
                + " '2026-01-02T00:00:00Z', 'ACTIVE', '" + tenant + "', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
    }

    @Test
    void scheduledSweepProcessesDefaultAndPartnerDueRows() {
        ScheduledTransferService processing = Mockito.mock(ScheduledTransferService.class);
        // Capture the tenant in force DURING processing: each row must be
        // processed under its owning tenant, not SYSTEM.
        java.util.List<String> seenTenants = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        Mockito.doAnswer(inv -> {
            seenTenants.add(TenantContext.getTenantId());
            return null;
        }).when(processing).processDueScheduledTransfer(any());
        var scheduler = new ScheduledTransferScheduler(scheduledAdapter, processing, Clock.systemUTC());

        scheduler.processDueScheduledTransfers();

        verify(processing, times(1)).processDueScheduledTransfer(
                argThatTransfer(SCHED_DEFAULT));
        verify(processing, times(1)).processDueScheduledTransfer(
                argThatTransfer(SCHED_PARTNER));
        assertThat(seenTenants).containsExactlyInAnyOrder("default", "partner-tx");
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }

    @Test
    void reconciliationSweepSeesPartnerPendingRow() {
        TransferStatusPort statusPort = Mockito.mock(TransferStatusPort.class);
        WalletServicePort walletPort = Mockito.mock(WalletServicePort.class);
        when(statusPort.getLatestTransactionStatus(eq(PENDING_REF))).thenReturn("01");
        var scheduler = new ReconciliationScheduler(transactionAdapter, statusPort, walletPort);

        scheduler.reconcilePendingTransfers();

        verify(statusPort, times(1)).getLatestTransactionStatus(eq(PENDING_REF));
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }

    private static id.payu.transaction.adapter.persistence.entity.ScheduledTransferEntity argThatTransfer(UUID id) {
        return org.mockito.ArgumentMatchers.argThat(t -> t != null && id.equals(t.getId()));
    }

}
