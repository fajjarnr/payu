package id.payu.wallet.adapter.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import id.payu.cache.service.CacheService;
import id.payu.security.multitenancy.TenantContext;
import id.payu.wallet.adapter.persistence.WalletPersistenceAdapter;
import id.payu.wallet.adapter.persistence.repository.RefundReversalExecutionRepository;
import id.payu.wallet.config.TestcontainersConfig;
import id.payu.wallet.adapter.persistence.JournalPersistenceAdapter;
import id.payu.wallet.domain.model.EntryType;
import id.payu.wallet.domain.model.JournalEntry;
import id.payu.wallet.domain.model.JournalStatus;
import id.payu.wallet.domain.model.LedgerEntry;
import id.payu.wallet.domain.port.in.WalletUseCase;
import id.payu.wallet.interfaces.dto.RefundRequestedEvent;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Map;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Wallet Kafka-path tenant fixes (fleet listener audit):
 * <ul>
 *   <li>RefundReversalExecutor: listener/sweep threads carry no tenant,
 *       so reverseTransfer bound 'default' and partner wallets stayed
 *       invisible — reversals never executed (redelivery loop). Now the
 *       tenant is derived at entity level under SYSTEM scope and the
 *       reversal runs in a template tx under the owning tenant; ledger
 *       entries are stamped with that tenant (FORCE RLS WITH CHECK).</li>
 *   <li>WalletEventConsumer: createWallet bound 'default' for every
 *       user-created event — partner wallets were mis-stamped 'default'
 *       and invisible to their owners. The publisher now stamps tenantId
 *       into the payload and the consumer binds it.</li>
 * </ul>
 * Non-superuser app role, production FORCE RLS, manual construction over
 * real adapters/services (SplitPaymentDeclaredQueryRlsTest harness).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect",
                "spring.datasource.primary.hikari.driver-class-name=org.postgresql.Driver",
                "spring.task.scheduling.enabled=false"
        })
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
@Testcontainers(disabledWithoutDocker = true)
@Tag("integration")
@DisplayName("Wallet Kafka-path listeners — tenant-scoped refund reversal and wallet creation")
class WalletKafkaTenantRlsTest {

    private static final String APP_USER = "payu_app";
    private static final String APP_PASSWORD = "app";

    private static final UUID REFUND_PARTNER = UUID.fromString("550e8400-e29b-41d4-a716-446655440011");
    private static final UUID REFUND_DEFAULT = UUID.fromString("550e8400-e29b-41d4-a716-446655440012");
    private static final UUID REFUND_POISON = UUID.fromString("550e8400-e29b-41d4-a716-446655440013");
    private static final UUID TXN_ID = UUID.fromString("550e8400-e29b-41d4-a716-446655440099");

    @Container
    static final PostgreSQLContainer PG = new PostgreSQLContainer("postgres:16-alpine")
            .withDatabaseName("payu_wallet_test");

    @DynamicPropertySource
    static void datasourceProps(DynamicPropertyRegistry registry) throws Exception {
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement()) {
            st.execute("DO $$ BEGIN "
                    + "IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '" + APP_USER + "') THEN "
                    + "CREATE ROLE " + APP_USER + " LOGIN PASSWORD '" + APP_PASSWORD + "'; "
                    + "END IF; END $$");
            st.execute("GRANT CREATE, USAGE ON SCHEMA public TO " + APP_USER);
        }
        registry.add("spring.datasource.primary.hikari.jdbc-url", PG::getJdbcUrl);
        registry.add("spring.datasource.primary.hikari.username", () -> APP_USER);
        registry.add("spring.datasource.primary.hikari.password", () -> APP_PASSWORD);
    }

    @MockitoBean
    private CacheService cacheService;

    @MockitoBean(name = "taskScheduler")
    private org.springframework.scheduling.TaskScheduler taskScheduler;

    @MockitoBean
    private RefundEventSignatureVerifier signatureVerifier;

    @Autowired
    private WalletPersistenceAdapter walletPersistenceAdapter;

    @Autowired
    private RefundReversalExecutionRepository executionRepository;

    @Autowired
    private WalletUseCase walletUseCase;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    @Autowired
    private JournalPersistenceAdapter journalPersistenceAdapter;

    @BeforeEach
    void seedAsOwner() throws Exception {
        TenantContext.clear();
        Mockito.lenient().when(signatureVerifier.isAuthentic(Mockito.any())).thenReturn(true);
        Mockito.lenient().when(cacheService.get(Mockito.anyString(), Mockito.any())).thenReturn(java.util.Optional.empty());
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement()) {
            st.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO " + APP_USER);
            st.execute("GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO " + APP_USER);
            // Production FORCE RLS (V121) on the tenant-scoped tables.
            // Schema comes from Hibernate create-drop (test profile), so
            // enable the policies here exactly like SplitPayment harness.
            for (String table : new String[] {"wallets", "ledger_entries"}) {
                st.execute("ALTER TABLE " + table + " ENABLE ROW LEVEL SECURITY");
                st.execute("ALTER TABLE " + table + " FORCE ROW LEVEL SECURITY");
                st.execute("DROP POLICY IF EXISTS tenant_isolation_" + table + " ON " + table);
                st.execute("CREATE POLICY tenant_isolation_" + table + " ON " + table
                        + " USING (current_setting('app.tenant_id', true) = 'SYSTEM' "
                        + "OR tenant_id = current_setting('app.tenant_id', true)) "
                        + "WITH CHECK (current_setting('app.tenant_id', true) = 'SYSTEM' "
                        + "OR tenant_id = current_setting('app.tenant_id', true))");
            }
            st.execute("DELETE FROM ledger_entries");
            st.execute("DELETE FROM refund_reversal_executions");
            st.execute("DELETE FROM wallets");
            // Reversal debits the original recipient and credits the sender,
            // so the recipient wallet holds the funds being clawed back.
            insertWallet(st, "acc-sender-par", "partner-x", "0");
            insertWallet(st, "acc-recipient-par", "partner-x", "100000");
            insertWallet(st, "acc-sender-def", "default", "0");
            insertWallet(st, "acc-recipient-def", "default", "100000");
            insertExecution(st, REFUND_DEFAULT, "acc-sender-def", "acc-recipient-def", "RECONCILIATION_REQUIRED");
            insertExecution(st, REFUND_POISON, "acc-missing-sender", "acc-missing-recipient", "RECONCILIATION_REQUIRED");
        }
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    private static void insertWallet(Statement st, String accountId, String tenant, String balance) throws Exception {
        st.execute("INSERT INTO wallets (id, account_id, balance, reserved_balance, currency, status,"
                + " tenant_id, version, created_at, updated_at) VALUES (gen_random_uuid(), '" + accountId + "', "
                + balance + ", 0, 'IDR', 'ACTIVE', '" + tenant + "', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
    }

    private static void insertExecution(Statement st, UUID refundId, String sender, String recipient, String status)
            throws Exception {
        st.execute("INSERT INTO refund_reversal_executions (refund_id, transaction_id, sender_account_id,"
                + " recipient_account_id, amount, currency, reason, signature, status, attempts, created_at,"
                + " updated_at) VALUES ('" + refundId + "', '" + TXN_ID + "', '" + sender + "', '" + recipient
                + "', 25000, 'IDR', 'seeded', 'sig', '" + status + "', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
    }

    private RefundReversalExecutor executor() {
        return new RefundReversalExecutor(executionRepository, walletUseCase, signatureVerifier,
                walletPersistenceAdapter, transactionManager);
    }

    private String queryOne(String sql) throws Exception {
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    private long countRows(String sql) throws Exception {
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            assertThat(rs.next()).isTrue();
            return rs.getLong(1);
        }
    }

    @Test
    void partnerRefundReversalExecutesAndStampsLedgerTenant() throws Exception {
        var event = new RefundRequestedEvent(REFUND_PARTNER, TXN_ID, new BigDecimal("25000"), "IDR",
                "customer refund", "acc-sender-par", "acc-recipient-par", "sig");

        executor().execute(event);

        // Balances moved under the partner tenant (pre-fix: WalletNotFound -> loop).
        assertThat(queryOne("SELECT balance FROM wallets WHERE account_id = 'acc-recipient-par'"))
                .isEqualTo("75000.0000");
        assertThat(queryOne("SELECT balance FROM wallets WHERE account_id = 'acc-sender-par'"))
                .isEqualTo("25000.0000");
        // Ledger rows carry the partner tenant (WITH CHECK would reject 'default').
        assertThat(countRows("SELECT COUNT(*) FROM ledger_entries WHERE reference_id = '" + REFUND_PARTNER
                + "' AND tenant_id = 'partner-x'")).isEqualTo(2);
        assertThat(queryOne("SELECT status FROM refund_reversal_executions WHERE refund_id = '" + REFUND_PARTNER + "'"))
                .isEqualTo("COMPLETED");
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }

    @Test
    void reconcileCompletesPartnerAndDefaultRowsDespitePoisonRow() throws Exception {
        // Partner execution in PROCESSING (claimed during the bug era) +
        // default row + poison row (wallets absent -> derivation falls through
        // to 'default', reverse fails, row marked and skipped per-item).
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement()) {
            insertExecution(st, REFUND_PARTNER, "acc-sender-par", "acc-recipient-par", "PROCESSING");
        }

        executor().reconcile();

        assertThat(queryOne("SELECT status FROM refund_reversal_executions WHERE refund_id = '" + REFUND_PARTNER + "'"))
                .isEqualTo("COMPLETED");
        assertThat(queryOne("SELECT status FROM refund_reversal_executions WHERE refund_id = '" + REFUND_DEFAULT + "'"))
                .isEqualTo("COMPLETED");
        assertThat(queryOne("SELECT status FROM refund_reversal_executions WHERE refund_id = '" + REFUND_POISON + "'"))
                .isEqualTo("RECONCILIATION_REQUIRED");
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }

    @Test
    void userCreatedEventCreatesWalletUnderPayloadTenant() throws Exception {
        WalletEventConsumer consumer = new WalletEventConsumer(walletUseCase, objectMapper, transactionManager);
        String json = objectMapper.writeValueAsString(Map.of(
                "userId", "11111111-1111-1111-1111-111111111111",
                "externalId", "ext-partner-user",
                "createdAt", "2026-01-01T00:00:00",
                "tenantId", "partner-x"));
        ConsumerRecord<String, String> record =
                new ConsumerRecord<>("payu.account.user-created.v1", 0, 0L, "ext-partner-user", json);

        consumer.consumeUserCreatedEvent(record);

        assertThat(queryOne("SELECT tenant_id FROM wallets WHERE account_id = 'ext-partner-user'"))
                .isEqualTo("partner-x");
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }

    @Test
    void legacyUserCreatedEventWithoutTenantFallsBackToDefault() throws Exception {
        WalletEventConsumer consumer = new WalletEventConsumer(walletUseCase, objectMapper, transactionManager);
        String json = objectMapper.writeValueAsString(Map.of(
                "userId", "22222222-2222-2222-2222-222222222222",
                "externalId", "ext-legacy-user",
                "createdAt", "2026-01-01T00:00:00"));
        ConsumerRecord<String, String> record =
                new ConsumerRecord<>("payu.account.user-created.v1", 0, 0L, "ext-legacy-user", json);

        consumer.consumeUserCreatedEvent(record);

        assertThat(queryOne("SELECT tenant_id FROM wallets WHERE account_id = 'ext-legacy-user'"))
                .isEqualTo("default");
    }

    @Test
    void crossTenantPairMarksReconciliationWithoutMovingMoney() throws Exception {
        // Sender partner-x, recipient default: one tenant scope can never
        // hold both wallets, so the disposition is permanent.
        var event = new RefundRequestedEvent(REFUND_POISON, TXN_ID, new BigDecimal("25000"), "IDR",
                "customer refund", "acc-sender-par", "acc-recipient-def", "sig");

        executor().execute(event);

        assertThat(queryOne("SELECT status FROM refund_reversal_executions WHERE refund_id = '" + REFUND_POISON + "'"))
                .isEqualTo("RECONCILIATION_REQUIRED");
        assertThat(queryOne("SELECT last_error FROM refund_reversal_executions WHERE refund_id = '" + REFUND_POISON + "'"))
                .isEqualTo(RefundReversalExecutor.CROSS_TENANT_MESSAGE);
        assertThat(queryOne("SELECT balance FROM wallets WHERE account_id = 'acc-sender-par'"))
                .isEqualTo("0.0000");
        assertThat(queryOne("SELECT balance FROM wallets WHERE account_id = 'acc-recipient-def'"))
                .isEqualTo("100000.0000");
        assertThat(countRows("SELECT COUNT(*) FROM ledger_entries WHERE reference_id = '" + REFUND_POISON + "'"))
                .isEqualTo(0);
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }

    @Test
    void executeUnderPresetTenantRestoresItAfterwards() throws Exception {
        TenantContext.setTenantId("default");
        try {
            var event = new RefundRequestedEvent(REFUND_PARTNER, TXN_ID, new BigDecimal("25000"), "IDR",
                    "customer refund", "acc-sender-par", "acc-recipient-par", "sig");

            executor().execute(event);

            assertThat(TenantContext.isExplicitlySet()).isTrue();
            assertThat(TenantContext.getTenantId()).isEqualTo("default");
            assertThat(queryOne("SELECT status FROM refund_reversal_executions WHERE refund_id = '" + REFUND_PARTNER + "'"))
                    .isEqualTo("COMPLETED");
        } finally {
            TenantContext.clear();
        }
    }

    @Test
    void systemTenantPayloadFallsBackToDefaultWallet() throws Exception {
        WalletEventConsumer consumer = new WalletEventConsumer(walletUseCase, objectMapper, transactionManager);
        String json = objectMapper.writeValueAsString(Map.of(
                "userId", "33333333-3333-3333-3333-333333333333",
                "externalId", "ext-system-user",
                "createdAt", "2026-01-01T00:00:00",
                "tenantId", "SYSTEM"));
        ConsumerRecord<String, String> record =
                new ConsumerRecord<>("payu.account.user-created.v1", 0, 0L, "ext-system-user", json);

        consumer.consumeUserCreatedEvent(record);

        assertThat(queryOne("SELECT tenant_id FROM wallets WHERE account_id = 'ext-system-user'"))
                .isEqualTo("default");
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }

    @Test
    void journalPostingStampsLedgerTenantInsteadOfViolatingNotNull() throws Exception {
        // JournalPersistenceAdapter persists ledger rows without the wallet
        // adapter's stamp; @PrePersist must backstop tenant_id.
        UUID journalId = UUID.randomUUID();
        var now = java.time.LocalDateTime.now();
        // No manual journal id: production JournalService lets Hibernate
        // generate it (a preset id reads as a detached entity).
        JournalEntry journal = JournalEntry.builder()
                .journalNumber("JRN-TENANT-001")
                .description("tenant stamp probe")
                .referenceType("TEST")
                .referenceId(journalId.toString())
                .status(JournalStatus.POSTED)
                .postedAt(now)
                .createdAt(now)
                .createdBy("wallet-kafka-tenant-rls-test")
                .entries(java.util.List.of(LedgerEntry.builder()
                        .transactionId(journalId)
                        .accountId("acc-recipient-def")
                        .entryType(EntryType.DEBIT)
                        .amount(new BigDecimal("1000"))
                        .currency("IDR")
                        .balanceAfter(new BigDecimal("99000"))
                        .referenceType("JOURNAL")
                        .referenceId(journalId.toString())
                        .createdAt(now)
                        .build()))
                .build();

        journalPersistenceAdapter.saveJournal(journal);

        assertThat(queryOne("SELECT tenant_id FROM ledger_entries WHERE reference_id = '" + journalId + "'"))
                .isEqualTo("default");
    }
}
