package id.payu.lending.adapter.persistence;

import id.payu.lending.adapter.client.AccountGrpcClient;
import id.payu.lending.application.service.LoanManagementService;
import id.payu.lending.domain.model.Loan;
import id.payu.lending.domain.port.out.WalletPaymentPort;
import id.payu.lending.integration.TestContainersConfig;
import id.payu.outbox.service.OutboxService;
import id.payu.security.multitenancy.TenantContext;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;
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
import static org.mockito.ArgumentMatchers.eq;

/**
 * LENDING-ACCOUNTID-SNAPSHOT-001: scheduler retries of
 * RECONCILIATION_REQUIRED repayments run without a SecurityContext, so
 * gRPC account resolution (fail-closed tokenless) could never succeed and
 * the payments were stuck forever. The durable fix persists the resolved
 * wallet account UUID on the loan at first (interactive) resolution;
 * retries then move money from the snapshot without consulting
 * account-service.
 *
 * <p>Qualified scope (reviewer C2): the scheduler thread binds the
 * 'default' tenant, so this IT proves the tokenless-auth barrier removal
 * for rows visible under that binding. Partner-tenant visibility of the
 * whole-method-@Transactional sweep is a separate follow-up ticket.
 *
 * <p>Faithful conditions mirror LoanPreApprovalActiveQueryRlsTest:
 * non-superuser app role, production FORCE RLS schema/policy from Flyway,
 * no wrapping test transaction.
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
@DisplayName("LENDING-ACCOUNTID-SNAPSHOT-001 — snapshot round-trip and tokenless scheduler reconciliation")
class LendingAccountSnapshotRlsTest {

    private static final String APP_USER = "payu_app";
    private static final String APP_PASSWORD = "app";

    private static final UUID LOAN_ID = UUID.fromString("11111111-2222-3333-4444-555555555551");
    private static final UUID SCHEDULE_ID = UUID.fromString("11111111-2222-3333-4444-555555555552");
    private static final UUID PAYMENT_ID = UUID.fromString("11111111-2222-3333-4444-555555555553");
    private static final UUID USER_ID = UUID.fromString("8d177115-af87-47d5-8b94-a09e7cfa55bc");
    private static final UUID ACCOUNT_SNAPSHOT = UUID.fromString("99999999-8888-7777-6666-555555555555");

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

    // ShedLockConfig is @Profile("!test"), so no LockProvider bean exists in
    // this context; grant the lock unconditionally (empty Optional would
    // silently skip the task instead of executing it).
    @MockitoBean
    private net.javacrumbs.shedlock.core.LockProvider lockProvider;

    @Autowired
    private LoanPersistenceAdapter loanAdapter;

    @Autowired
    private LoanManagementService loanManagementService;

    @BeforeEach
    void seedAsOwner() throws Exception {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
        Mockito.lenient().when(lockProvider.lock(any()))
                .thenReturn(java.util.Optional.of(Mockito.mock(net.javacrumbs.shedlock.core.SimpleLock.class)));
        Mockito.lenient().when(walletPaymentPort.collectRepayment(any(), any(), any(), any(), any(), any()))
                .thenReturn("wallet-tx-snapshot-it");
        // Tokenless resolution must never be consulted for a snapshot loan.
        Mockito.lenient().when(accountGrpcClient.resolveAccountId(any()))
                .thenThrow(new IllegalStateException("no SecurityContext token"));
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement()) {
            st.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO " + APP_USER);
            st.execute("GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO " + APP_USER);
            st.execute("DELETE FROM loan_repayment_payments");
            st.execute("DELETE FROM repayment_schedules");
            st.execute("DELETE FROM loans");
            st.execute("INSERT INTO loans (id, external_id, user_id, account_id, type, principal_amount,"
                    + " interest_rate, tenure_months, monthly_installment, outstanding_balance, status,"
                    + " purpose, disbursement_date, maturity_date, created_at, updated_at, tenant_id, version)"
                    + " VALUES ('" + LOAN_ID + "', 'EXT-SNAPSHOT-IT-1', '" + USER_ID + "', '" + ACCOUNT_SNAPSHOT
                    + "', 'PERSONAL_LOAN', 12000000, 0.1400, 12, 1078000, 12000000, 'APPROVED', 'snapshot probe',"
                    + " CURRENT_DATE, CURRENT_DATE + INTERVAL '12 months', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP,"
                    + " 'default', 0)");
            st.execute("INSERT INTO repayment_schedules (id, loan_id, installment_number, installment_amount,"
                    + " principal_amount, interest_amount, outstanding_principal, due_date, status, paid_amount,"
                    + " created_at, updated_at, tenant_id, version) VALUES ('" + SCHEDULE_ID + "', '" + LOAN_ID
                    + "', 1, 1078000, 1000000, 78000, 12000000, CURRENT_DATE + INTERVAL '1 month', 'PENDING', 0,"
                    + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 'default', 0)");
            st.execute("INSERT INTO loan_repayment_payments (id, repayment_schedule_id, loan_id, user_id, amount,"
                    + " currency, idempotency_key, status, failure_reason, created_at, updated_at, tenant_id,"
                    + " version) VALUES ('" + PAYMENT_ID + "', '" + SCHEDULE_ID + "', '" + LOAN_ID + "', '"
                    + USER_ID + "', 1078000, 'IDR', 'snapshot-it-key', 'RECONCILIATION_REQUIRED', 'seeded pending',"
                    + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 'default', 0)");
        }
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
    void snapshotSurvivesRoundTripAndStaleDomainCopySave() {
        Loan loaded = loanAdapter.findById(LOAN_ID).orElseThrow();
        assertThat(loaded.getAccountId()).isEqualTo(ACCOUNT_SNAPSHOT);

        // A stale domain copy (loaded snapshot dropped) must not null the column.
        loaded.setAccountId(null);
        loaded.setPurpose("stale copy save");
        loanAdapter.save(loaded);

        Loan reread = loanAdapter.findById(LOAN_ID).orElseThrow();
        assertThat(reread.getAccountId()).isEqualTo(ACCOUNT_SNAPSHOT);
        assertThat(reread.getPurpose()).isEqualTo("stale copy save");
    }

    @Test
    void schedulerReconcileCompletesFromSnapshotWithoutSecurityContext() throws Exception {
        // Scheduler thread conditions: no authentication, no explicit tenant.
        SecurityContextHolder.clearContext();
        TenantContext.clear();

        loanManagementService.reconcileRepayments();

        assertThat(queryOne("SELECT status FROM loan_repayment_payments WHERE id = '" + PAYMENT_ID + "'"))
                .isEqualTo("COMPLETED");
        assertThat(queryOne("SELECT wallet_transaction_id FROM loan_repayment_payments WHERE id = '" + PAYMENT_ID + "'"))
                .isEqualTo("wallet-tx-snapshot-it");
        Mockito.verify(accountGrpcClient, Mockito.never()).resolveAccountId(any());
        Mockito.verify(walletPaymentPort).collectRepayment(
                eq(LOAN_ID), eq(ACCOUNT_SNAPSHOT), any(), any(), eq("snapshot-it-key"), any());
    }
}
