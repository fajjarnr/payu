package id.payu.transaction.integration;

import static org.assertj.core.api.Assertions.assertThat;

import id.payu.security.multitenancy.TenantContext;
import id.payu.transaction.adapter.persistence.TransactionPersistenceAdapter;
import id.payu.transaction.application.service.ScheduledTransferService;
import id.payu.transaction.application.service.SplitBillService;
import id.payu.transaction.application.service.TransactionArchivalService;
import id.payu.transaction.config.TestcontainersConfig;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * RLS-DECLARED-QUERY-TX-001 (transaction-service slice): declared reads
 * whose only production callers are non-transactional ran in autocommit,
 * so TenantDataSource skipped SET LOCAL and FORCE RLS returned empty:
 * gRPC GetByReference/ExistsByReference always missed (idempotency
 * existence checks in callers saw nothing), split-bill reads always
 * returned zero participants/bills, scheduled-transfer lists were
 * empty, and the nightly archival scan counted zero eligible rows.
 *
 * <p>Faithful conditions mirror the lending/wallet slices: non-superuser
 * app role as the datasource user, production policy expression from
 * the Flyway schema (V30 FORCE RLS), no wrapping test transaction,
 * superuser seeding. The archival path additionally runs under
 * TenantContext SYSTEM in production (scheduler thread; see
 * TransactionArchivalService) so partner-tenant rows archive with
 * their source tenant preserved on the archive rows.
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
@DisplayName("RLS-DECLARED-QUERY-TX-001 transaction slice — declared reads under FORCE RLS")
class TransactionDeclaredReadRlsTest {

    private static final String APP_USER = "payu_app";
    private static final String APP_PASSWORD = "app";

    private static final UUID ACCOUNT = UUID.fromString("750e8400-e29b-41d4-a716-446655440001");
    private static final UUID TX_DEFAULT = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID TX_PARTNER = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID TX_OLD_DEFAULT = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID TX_OLD_PARTNER = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID SPLIT_BILL = UUID.fromString("55555555-5555-5555-5555-555555555555");
    private static final UUID SCHEDULED = UUID.fromString("66666666-6666-6666-6666-666666666666");

    private static final String REF_DEFAULT = "REF-TX-DEFAULT-001";
    private static final String REF_PARTNER = "REF-TX-PARTNER-001";
    private static final String OLD_REF_DEFAULT = "REF-OLD-DEFAULT-01";
    private static final String OLD_REF_PARTNER = "REF-OLD-PARTNER-01";
    private static final String IDEMPOTENCY_KEY = "idem-txn-rls-1";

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
    private TransactionPersistenceAdapter transactionAdapter;

    @Autowired
    private SplitBillService splitBillService;

    @Autowired
    private ScheduledTransferService scheduledTransferService;

    @Autowired
    private TransactionArchivalService archivalService;

    @BeforeEach
    void seedAsOwner() throws Exception {
        TenantContext.clear();
        try (Connection c = DriverManager.getConnection(TestcontainersConfig.POSTGRESQL.getJdbcUrl(),
                TestcontainersConfig.POSTGRESQL.getUsername(), TestcontainersConfig.POSTGRESQL.getPassword());
             Statement st = c.createStatement()) {
             st.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO " + APP_USER);
            st.execute("GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO " + APP_USER);
            st.execute("DELETE FROM split_bill_participants");
            st.execute("DELETE FROM split_bills");
            st.execute("DELETE FROM scheduled_transfers");
            st.execute("DELETE FROM transaction_archives");
            st.execute("DELETE FROM transactions");
            insertTx(st, TX_DEFAULT, REF_DEFAULT, "COMPLETED", "default", IDEMPOTENCY_KEY,
                    "2026-01-01T00:00:00Z", "2026-01-01T00:00:00Z");
            insertTx(st, TX_PARTNER, REF_PARTNER, "COMPLETED", "partner-tx", "idem-txn-partner",
                    "2026-01-01T00:00:00Z", "2026-01-01T00:00:00Z");
            // Retention-eligible rows (archival cutoff = now − 12 months).
            insertTx(st, TX_OLD_DEFAULT, OLD_REF_DEFAULT, "COMPLETED", "default", "idem-old-default",
                    "2024-06-01T00:00:00Z", "2024-06-01T00:00:00Z");
            insertTx(st, TX_OLD_PARTNER, OLD_REF_PARTNER, "COMPLETED", "partner-tx", "idem-old-partner",
                    "2024-06-01T00:00:00Z", "2024-06-01T00:00:00Z");
            // Non-null JSON metadata on one archived source (prod shape).
            st.execute("UPDATE transactions SET metadata = '{\"recipientAccountNumber\":\"1234567890\"}'::jsonb"
                    + " WHERE id = '" + TX_OLD_DEFAULT + "'");
            st.execute("INSERT INTO split_bills (id, reference_number, creator_account_id, total_amount,"
                    + " currency, title, split_type, status, tenant_id, version, created_at, updated_at) VALUES ("
                    + "'" + SPLIT_BILL + "', 'BILL-RLS-001', '" + ACCOUNT + "', 100000, 'IDR', 'Dinner',"
                    + " 'EQUAL', 'ACTIVE', 'default', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
            st.execute("INSERT INTO split_bill_participants (id, split_bill_id, account_id, account_number,"
                    + " account_name, amount_owed, amount_paid, status, tenant_id, version, created_at, updated_at)"
                    + " VALUES ('77777777-7777-7777-7777-777777777777', '" + SPLIT_BILL + "', '" + ACCOUNT
                    + "', '1234567890', 'Customer One', 50000, 0, 'PENDING', 'default', 0,"
                    + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
            st.execute("INSERT INTO scheduled_transfers (id, reference_number, sender_account_id,"
                    + " recipient_account_number, transfer_type, amount, currency, schedule_type, start_date,"
                    + " next_execution_date, status, tenant_id, version, created_at, updated_at) VALUES ("
                    + "'" + SCHEDULED + "', 'SCHED-RLS-001', '" + ACCOUNT + "', '1234567890',"
                    + " 'INTERNAL_TRANSFER', 50000, 'IDR', 'ONE_TIME', '2026-01-01T00:00:00Z',"
                    + " '2026-01-02T00:00:00Z', 'ACTIVE', 'default', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
        }
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    private static void insertTx(Statement st, UUID id, String ref, String status, String tenant,
                                 String idempotencyKey, String createdAt, String completedAt) throws Exception {
        st.execute("INSERT INTO transactions (id, reference_number, sender_account_id, type, amount,"
                + " currency, status, idempotency_key, tenant_id, version, created_at, updated_at, completed_at)"
                + " VALUES ('" + id + "', '" + ref + "', '" + ACCOUNT + "', 'INTERNAL_TRANSFER', 100000,"
                + " 'IDR', '" + status + "', '" + idempotencyKey + "', '" + tenant + "', 0,"
                + " '" + createdAt + "', '" + createdAt + "', '" + completedAt + "')");
    }

    @Test
    void findByReferenceNumberReturnsSeededRow() {
        var found = transactionAdapter.findByReferenceNumber(REF_DEFAULT);
        assertThat(found).hasSize(1);
        assertThat(found.get(0).getId()).isEqualTo(TX_DEFAULT);
    }

    @Test
    void findByIdempotencyKeyReturnsSeededRow() {
        var found = transactionAdapter.findByIdempotencyKey(IDEMPOTENCY_KEY);
        assertThat(found).isPresent();
        assertThat(found.get().getId()).isEqualTo(TX_DEFAULT);
    }

    @Test
    void partnerRowVisibleToPartnerTenantRead() {
        TenantContext.setTenantId("partner-tx");
        try {
            var found = transactionAdapter.findByReferenceNumber(REF_PARTNER);
            assertThat(found).hasSize(1);
            assertThat(found.get(0).getId()).isEqualTo(TX_PARTNER);
        } finally {
            TenantContext.clear();
        }
    }

    @Test
    void partnerRowInvisibleToDefaultTenantRead() {
        // Negative control: FORCE RLS is active in this harness — a
        // default-tenant read must NOT see the partner-tenant row.
        assertThat(transactionAdapter.findByReferenceNumber(REF_PARTNER)).isEmpty();
    }

    @Test
    void getSplitBillIncludesParticipants() {
        var response = splitBillService.getSplitBill(SPLIT_BILL);
        assertThat(response.getParticipants()).hasSize(1);
    }

    @Test
    void getAccountSplitBillsReturnsSeededBillWithParticipants() {
        var bills = splitBillService.getAccountSplitBills(ACCOUNT, 0, 10);
        assertThat(bills).hasSize(1);
        assertThat(bills.get(0).getParticipants()).hasSize(1);
    }

    @Test
    void getAccountScheduledTransfersReturnsSeededRow() {
        var rows = scheduledTransferService.getAccountScheduledTransfers(ACCOUNT);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getId()).isEqualTo(SCHEDULED);
    }

    @Test
    void archivalSweepArchivesDefaultAndPartnerRowsPreservingTenant() throws Exception {
        var result = archivalService.archiveOldTransactions();
        assertThat(result.getStatus()).isEqualTo("COMPLETED");
        assertThat(result.getArchivedCount()).isEqualTo(2);

        List<String> archiveTenants = new ArrayList<>();
        try (Connection c = DriverManager.getConnection(TestcontainersConfig.POSTGRESQL.getJdbcUrl(),
                TestcontainersConfig.POSTGRESQL.getUsername(), TestcontainersConfig.POSTGRESQL.getPassword());
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT tenant_id FROM transaction_archives"
                     + " WHERE id IN ('" + TX_OLD_DEFAULT + "', '" + TX_OLD_PARTNER + "') ORDER BY tenant_id")) {
            while (rs.next()) {
                archiveTenants.add(rs.getString(1));
            }
        }
        // Archive rows must carry the SOURCE tenant (not SYSTEM/default):
        // partner archives stay visible to the partner tenant afterwards.
        assertThat(archiveTenants).containsExactly("default", "partner-tx");

        String archivedMetadata;
        try (Connection c = DriverManager.getConnection(TestcontainersConfig.POSTGRESQL.getJdbcUrl(),
                TestcontainersConfig.POSTGRESQL.getUsername(), TestcontainersConfig.POSTGRESQL.getPassword());
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT metadata::text FROM transaction_archives"
                     + " WHERE id = '" + TX_OLD_DEFAULT + "'")) {
            assertThat(rs.next()).isTrue();
            archivedMetadata = rs.getString(1);
        }
        assertThat(archivedMetadata).contains("recipientAccountNumber");
    }

    @Test
    void archivalRetrySkipsAlreadyArchivedIds() throws Exception {
        // Simulate a prior partial run: archive committed, source delete
        // failed. The retry must skip the existing archive id instead of
        // poisoning every subsequent nightly batch on the PK.
        try (Connection c = DriverManager.getConnection(TestcontainersConfig.POSTGRESQL.getJdbcUrl(),
                TestcontainersConfig.POSTGRESQL.getUsername(), TestcontainersConfig.POSTGRESQL.getPassword());
             Statement st = c.createStatement()) {
            st.execute("INSERT INTO transaction_archives (id, reference_number, sender_account_id, type,"
                    + " amount, currency, status, tenant_id, version, created_at, updated_at, completed_at,"
                    + " archival_reason, archived_batch_id) VALUES ('" + TX_OLD_DEFAULT + "', '" + OLD_REF_DEFAULT
                    + "', '" + ACCOUNT + "', 'INTERNAL_TRANSFER', 100000, 'IDR', 'COMPLETED', 'default', 0,"
                    + " '2024-06-01T00:00:00Z', '2024-06-01T00:00:00Z', '2024-06-01T00:00:00Z',"
                    + " 'RETENTION_EXPIRED', 999)");
        }

        var result = archivalService.archiveOldTransactions();

        assertThat(result.getStatus()).isEqualTo("COMPLETED");
        assertThat(result.getArchivedCount()).isEqualTo(2);
        try (Connection c = DriverManager.getConnection(TestcontainersConfig.POSTGRESQL.getJdbcUrl(),
                TestcontainersConfig.POSTGRESQL.getUsername(), TestcontainersConfig.POSTGRESQL.getPassword());
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM transactions WHERE id IN ('"
                     + TX_OLD_DEFAULT + "', '" + TX_OLD_PARTNER + "')")) {
            assertThat(rs.next()).isTrue();
            assertThat(rs.getLong(1)).isZero();
        }
    }
}
