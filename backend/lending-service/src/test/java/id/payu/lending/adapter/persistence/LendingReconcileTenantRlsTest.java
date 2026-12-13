package id.payu.lending.adapter.persistence;

import id.payu.lending.adapter.client.AccountGrpcClient;
import id.payu.lending.application.service.LoanManagementService;
import id.payu.lending.domain.port.out.WalletPaymentPort;
import id.payu.lending.integration.TestContainersConfig;
import id.payu.outbox.service.OutboxService;
import id.payu.security.multitenancy.TenantContext;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;

/**
 * LENDING-RECONCILE-TENANT-001: {@code reconcileRepayments()} ran as one
 * whole-method transaction on the scheduler thread, binding tenant
 * 'default' — partner-tenant RECONCILIATION_REQUIRED rows were invisible
 * to the sweep under FORCE RLS and never retried. The sweep now snapshots
 * pending rows under SYSTEM scope and processes each in its own template
 * transaction under the owning tenant (billing Option B shape), with
 * per-row isolation. PROCESSING orphans are included; the after-lock
 * idempotency recheck in processRepayment prevents double-apply against
 * a concurrent interactive completion.
 *
 * <p>Faithful conditions mirror LendingAccountSnapshotRlsTest:
 * non-superuser app role, Flyway FORCE RLS schema, no wrapping test tx,
 * scheduler invoked through the real proxied bean with contexts cleared.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect",
                "spring.datasource.primary.hikari.driver-class-name=org.postgresql.Driver"
        })
@ActiveProfiles("test")
@Import(TestContainersConfig.class)
@Testcontainers(disabledWithoutDocker = true)
@Tag("integration")
@DisplayName("LENDING-RECONCILE-TENANT-001 — mixed-tenant scheduler sweep under FORCE RLS")
class LendingReconcileTenantRlsTest {

    private static final String APP_USER = "payu_app";
    private static final String APP_PASSWORD = "app";

    private static final UUID USER_ID = UUID.fromString("8d177115-af87-47d5-8b94-a09e7cfa55bc");

    private static final UUID PARTNER_PROCESSING_LOAN = UUID.fromString("21111111-2222-3333-4444-555555555551");
    private static final UUID PARTNER_PROCESSING_SCHEDULE = UUID.fromString("21111111-2222-3333-4444-555555555552");
    private static final UUID PARTNER_PROCESSING_PAYMENT = UUID.fromString("21111111-2222-3333-4444-555555555553");
    private static final UUID PARTNER_PROCESSING_ACCOUNT = UUID.fromString("91111111-8888-7777-6666-555555555551");

    private static final UUID PARTNER_POISON_LOAN = UUID.fromString("31111111-2222-3333-4444-555555555551");
    private static final UUID PARTNER_POISON_SCHEDULE = UUID.fromString("31111111-2222-3333-4444-555555555552");
    private static final UUID PARTNER_POISON_PAYMENT = UUID.fromString("31111111-2222-3333-4444-555555555553");
    private static final UUID PARTNER_POISON_ACCOUNT = UUID.fromString("91111111-8888-7777-6666-555555555552");

    private static final UUID DEFAULT_LOAN = UUID.fromString("41111111-2222-3333-4444-555555555551");
    private static final UUID DEFAULT_SCHEDULE = UUID.fromString("41111111-2222-3333-4444-555555555552");
    private static final UUID DEFAULT_PAYMENT = UUID.fromString("41111111-2222-3333-4444-555555555553");
    private static final UUID DEFAULT_ACCOUNT = UUID.fromString("91111111-8888-7777-6666-555555555553");

    @Container
    static final PostgreSQLContainer PG = new PostgreSQLContainer("postgres:16-alpine")
            .withDatabaseName("payu_lending_test");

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
    private OutboxService outboxService;

    @MockitoBean
    private AccountGrpcClient accountGrpcClient;

    @MockitoBean
    private WalletPaymentPort walletPaymentPort;

    // ShedLockConfig is @Profile("!test"): grant the lock unconditionally.
    @MockitoBean
    private net.javacrumbs.shedlock.core.LockProvider lockProvider;

    @Autowired
    private LoanManagementService loanManagementService;

    private final Map<UUID, String> walletTenantByLoan = new ConcurrentHashMap<>();

    @BeforeEach
    void seedAsOwner() throws Exception {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
        walletTenantByLoan.clear();
        Mockito.lenient().when(lockProvider.lock(any()))
                .thenReturn(java.util.Optional.of(Mockito.mock(net.javacrumbs.shedlock.core.SimpleLock.class)));
        Mockito.lenient().when(accountGrpcClient.resolveAccountId(any()))
                .thenThrow(new IllegalStateException("no SecurityContext token"));
        Mockito.lenient().when(walletPaymentPort.collectRepayment(any(), any(), any(), any(), any(), any()))
                .thenAnswer(inv -> {
                    UUID loanId = inv.getArgument(0);
                    walletTenantByLoan.put(loanId, TenantContext.getTenantId());
                    if (PARTNER_POISON_LOAN.equals(loanId)) {
                        throw new IllegalStateException("wallet down for poison loan");
                    }
                    return "wallet-tx-" + loanId;
                });
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement()) {
            st.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO " + APP_USER);
            st.execute("GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO " + APP_USER);
            st.execute("DELETE FROM loan_repayment_payments");
            st.execute("DELETE FROM repayment_schedules");
            st.execute("DELETE FROM loans");
            seedLoanSet(st, PARTNER_PROCESSING_LOAN, PARTNER_PROCESSING_SCHEDULE, PARTNER_PROCESSING_PAYMENT,
                    PARTNER_PROCESSING_ACCOUNT, "partner-x", "PROCESSING", "partner-processing-key");
            seedLoanSet(st, PARTNER_POISON_LOAN, PARTNER_POISON_SCHEDULE, PARTNER_POISON_PAYMENT,
                    PARTNER_POISON_ACCOUNT, "partner-x", "RECONCILIATION_REQUIRED", "partner-poison-key");
            seedLoanSet(st, DEFAULT_LOAN, DEFAULT_SCHEDULE, DEFAULT_PAYMENT,
                    DEFAULT_ACCOUNT, "default", "RECONCILIATION_REQUIRED", "default-recon-key");
        }
    }

    private static void seedLoanSet(Statement st, UUID loanId, UUID scheduleId, UUID paymentId, UUID accountId,
                                    String tenant, String paymentStatus, String idempotencyKey) throws Exception {
        st.execute("INSERT INTO loans (id, external_id, user_id, account_id, type, principal_amount,"
                + " interest_rate, tenure_months, monthly_installment, outstanding_balance, status,"
                + " purpose, disbursement_date, maturity_date, created_at, updated_at, tenant_id, version)"
                + " VALUES ('" + loanId + "', 'EXT-" + idempotencyKey + "', '" + USER_ID + "', '" + accountId
                + "', 'PERSONAL_LOAN', 12000000, 0.1400, 12, 1078000, 12000000, 'APPROVED', 'sweep probe',"
                + " CURRENT_DATE, CURRENT_DATE + INTERVAL '12 months', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP,"
                + " '" + tenant + "', 0)");
        st.execute("INSERT INTO repayment_schedules (id, loan_id, installment_number, installment_amount,"
                + " principal_amount, interest_amount, outstanding_principal, due_date, status, paid_amount,"
                + " created_at, updated_at, tenant_id, version) VALUES ('" + scheduleId + "', '" + loanId
                + "', 1, 1078000, 1000000, 78000, 12000000, CURRENT_DATE + INTERVAL '1 month', 'PENDING', 0,"
                + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, '" + tenant + "', 0)");
        st.execute("INSERT INTO loan_repayment_payments (id, repayment_schedule_id, loan_id, user_id, amount,"
                + " currency, idempotency_key, status, failure_reason, created_at, updated_at, tenant_id,"
                + " version) VALUES ('" + paymentId + "', '" + scheduleId + "', '" + loanId + "', '"
                + USER_ID + "', 1078000, 'IDR', '" + idempotencyKey + "', '" + paymentStatus
                + "', 'seeded pending', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, '" + tenant + "', 0)");
    }

    @AfterEach
    void clearContexts() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    private String queryOne(String sql) throws Exception {
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    @Test
    void mixedTenantSweepCompletesVisibleRowsAndIsolatesPoisonRow() throws Exception {
        SecurityContextHolder.clearContext();
        TenantContext.clear();

        loanManagementService.reconcileRepayments();

        // Partner PROCESSING orphan healed; default row completed.
        assertThat(queryOne("SELECT status FROM loan_repayment_payments WHERE id = '" + PARTNER_PROCESSING_PAYMENT + "'"))
                .isEqualTo("COMPLETED");
        assertThat(queryOne("SELECT status FROM loan_repayment_payments WHERE id = '" + DEFAULT_PAYMENT + "'"))
                .isEqualTo("COMPLETED");
        // Poison row (wallet down) stays pending for the next sweep — and
        // its failure_reason was updated, proving the template commit
        // (noRollbackFor mirror) persisted the RECONCILIATION_REQUIRED save.
        assertThat(queryOne("SELECT status FROM loan_repayment_payments WHERE id = '" + PARTNER_POISON_PAYMENT + "'"))
                .isEqualTo("RECONCILIATION_REQUIRED");
        assertThat(queryOne("SELECT failure_reason FROM loan_repayment_payments WHERE id = '" + PARTNER_POISON_PAYMENT + "'"))
                .isEqualTo("wallet down for poison loan");
        // Each wallet leg ran under its owning tenant with the snapshot account.
        assertThat(walletTenantByLoan.get(PARTNER_PROCESSING_LOAN)).isEqualTo("partner-x");
        assertThat(walletTenantByLoan.get(DEFAULT_LOAN)).isEqualTo("default");
        Mockito.verify(walletPaymentPort).collectRepayment(
                Mockito.eq(PARTNER_PROCESSING_LOAN), Mockito.eq(PARTNER_PROCESSING_ACCOUNT),
                any(), any(), Mockito.eq("partner-processing-key"), any());
        Mockito.verify(accountGrpcClient, Mockito.never()).resolveAccountId(any());
        // No tenant leak onto the scheduler thread.
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }
}
