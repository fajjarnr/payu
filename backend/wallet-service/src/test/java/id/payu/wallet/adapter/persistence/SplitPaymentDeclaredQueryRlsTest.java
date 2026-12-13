package id.payu.wallet.adapter.persistence;

import id.payu.cache.service.CacheService;
import id.payu.wallet.application.service.SplitPaymentService;
import id.payu.wallet.application.service.WalletService;
import id.payu.wallet.config.TestcontainersConfig;
import id.payu.security.multitenancy.TenantContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * RLS-DECLARED-QUERY-TX-001 (wallet slice): split-payment declared reads
 * (findExecutionByIdempotencyKey, findExecutionsByStatusIn) ran in
 * autocommit from non-transactional callers, so TenantDataSource skipped
 * SET LOCAL app.tenant_id and FORCE RLS returned empty — idempotency
 * pre-check always missed (duplicate executions on replay, stopped only
 * by the uq_split_exec_idempotency backstop at insert) and the scheduled
 * reconcile() sweep silently never saw any PROCESSING rows.
 *
 * <p>Faithful conditions mirror LendingDeclaredQueryRlsTest: non-superuser
 * app role, production policy expression, no wrapping test transaction.
 * The reconcile path additionally runs under TenantContext SYSTEM
 * (scheduler threads have no request tenant; partner-tenant rows must be
 * visible to the sweep).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect",
                "spring.datasource.primary.hikari.driver-class-name=org.postgresql.Driver",
                // Manual reconcile() invocation only — the @Scheduled sweep
                // firing mid-test would double-transfer the seeded leg.
                "spring.task.scheduling.enabled=false"
        })
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
@Testcontainers(disabledWithoutDocker = true)
@Tag("integration")
@DisplayName("RLS-DECLARED-QUERY-TX-001 wallet slice — split-payment declared reads under FORCE RLS")
class SplitPaymentDeclaredQueryRlsTest {

    private static final String APP_USER = "payu_app";
    private static final String APP_PASSWORD = "app";
    private static final UUID DEFAULT_EXECUTION = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID PARTNER_EXECUTION = UUID.fromString("66666666-7777-8888-9999-000000000000");
    private static final String IDEMPOTENCY_KEY = "split-idem-1";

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

    // Mock the concrete WalletService (implements WalletUseCase) so
    // WalletGrpcService's concrete-type constructor stays satisfied.
    @MockitoBean
    private WalletService walletUseCase;

    // Keep @Scheduled sweeps (incl. reconcile) from firing mid-test; the
    // sweep under test is invoked manually and deterministically.
    @MockitoBean(name = "taskScheduler")
    private org.springframework.scheduling.TaskScheduler taskScheduler;

    @Autowired
    private SplitPaymentPersistenceAdapter adapter;

    @Autowired
    private SplitPaymentService splitPaymentService;

    @BeforeEach
    void seedAsOwner() throws Exception {
        TenantContext.clear();
        lenient().when(walletUseCase.transfer(anyString(), anyString(), any(), anyString(), anyString(), anyString()))
                .thenReturn("wallet-tx-1");
        // Journal entries require NOT NULL balance_after (post-transfer balances).
        lenient().when(walletUseCase.getBalance(anyString())).thenReturn(java.math.BigDecimal.ZERO);
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement()) {
            st.execute("ALTER TABLE split_payment_executions ENABLE ROW LEVEL SECURITY");
            st.execute("ALTER TABLE split_payment_executions FORCE ROW LEVEL SECURITY");
            st.execute("DROP POLICY IF EXISTS tenant_isolation_split_payment_executions "
                    + "ON split_payment_executions");
            st.execute("CREATE POLICY tenant_isolation_split_payment_executions "
                    + "ON split_payment_executions "
                    + "USING (current_setting('app.tenant_id', true) = 'SYSTEM' "
                    + "OR tenant_id = current_setting('app.tenant_id', true)) "
                    + "WITH CHECK (current_setting('app.tenant_id', true) = 'SYSTEM' "
                    + "OR tenant_id = current_setting('app.tenant_id', true))");
            st.execute("DELETE FROM split_payment_legs");
            st.execute("DELETE FROM split_payment_executions");
            // Default-tenant row for the idempotency read (adapter binds DEFAULT when unset).
            st.execute("INSERT INTO split_payment_executions "
                    + "(id, payer_account_id, partner_id, total_amount, currency, idempotency_key, status, "
                    + " tenant_id, version, created_at) VALUES ("
                    + "'" + DEFAULT_EXECUTION + "', 'payer-1', 'partner-1', 100000, 'IDR', '" + IDEMPOTENCY_KEY + "', "
                    + "'COMPLETED', 'default', 0, CURRENT_TIMESTAMP)");
            // Partner-tenant PROCESSING row: only visible to the sweep under SYSTEM scoping.
            st.execute("INSERT INTO split_payment_executions "
                    + "(id, payer_account_id, partner_id, total_amount, currency, idempotency_key, status, "
                    + " tenant_id, version, created_at) VALUES ("
                    + "'" + PARTNER_EXECUTION + "', 'payer-2', 'partner-2', 50000, 'IDR', 'split-idem-2', "
                    + "'PROCESSING', 'partner-x', 0, CURRENT_TIMESTAMP)");
            st.execute("INSERT INTO split_payment_legs "
                    + "(id, execution_id, recipient_account_id, recipient_label, amount, status, version, created_at) VALUES ("
                    + "'33333333-4444-5555-6666-777777777777', '" + PARTNER_EXECUTION + "', 'recipient-2', "
                    + "'Partner Two', 50000, 'PENDING', 0, CURRENT_TIMESTAMP)");
        }
    }

    @Test
    void findExecutionByIdempotencyKeyReturnsSeededRow() {
        var found = adapter.findExecutionByIdempotencyKey(IDEMPOTENCY_KEY);
        assertThat(found).isPresent();
        assertThat(found.get().getId()).isEqualTo(DEFAULT_EXECUTION);
    }

    @Test
    void reconcileSweepFindsPartnerTenantProcessingRow() {
        TenantContext.clear();

        splitPaymentService.reconcile();

        // The sweep must see the partner-tenant PROCESSING row (SYSTEM scoping),
        // transfer its leg, and persist completion visible afterwards.
        verify(walletUseCase, times(1)).transfer(anyString(), anyString(), any(), anyString(), anyString(), anyString());
        TenantContext.setTenantId("SYSTEM");
        try {
            var after = adapter.findExecutionById(PARTNER_EXECUTION);
            assertThat(after).isPresent();
            assertThat(after.get().getStatus().name())
                    .as("execution failureReason=%s", after.get().getFailureReason())
                    .isEqualTo("COMPLETED");
        } finally {
            TenantContext.clear();
        }
        // Tenant preservation: the swept row must remain visible to its
        // owning tenant (merge must not null tenant_id).
        TenantContext.setTenantId("partner-x");
        try {
            assertThat(adapter.findExecutionById(PARTNER_EXECUTION)).isPresent();
        } finally {
            TenantContext.clear();
        }
    }
}
