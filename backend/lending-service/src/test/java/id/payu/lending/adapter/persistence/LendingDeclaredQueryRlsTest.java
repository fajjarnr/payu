package id.payu.lending.adapter.persistence;

import id.payu.lending.adapter.client.AccountGrpcClient;
import id.payu.lending.adapter.external.TransactionClient;
import id.payu.lending.application.service.EnhancedCreditScoringService;
import id.payu.lending.application.service.LendingApplicationService;
import id.payu.lending.application.service.LoanManagementService;
import id.payu.lending.application.service.LoanPreApprovalService;
import id.payu.lending.domain.port.out.WalletPaymentPort;
import id.payu.lending.integration.TestContainersConfig;
import id.payu.lending.interfaces.dto.LoanPreApprovalRequest;
import id.payu.lending.interfaces.dto.LoanPreApprovalResponse;
import id.payu.outbox.service.OutboxService;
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

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;

/**
 * Lending slice of RLS-DECLARED-QUERY-TX-001: remaining non-transactional
 * declared-query read paths (getPayLaterByUserId, getCreditScoreByUserId,
 * getRepaymentScheduleByLoanId, and the credit-score read inside
 * checkPreApproval) ran in autocommit on Boot 4/Spring Data 4, so
 * TenantDataSource skipped SET LOCAL app.tenant_id and FORCE RLS returned
 * empty (live: GET /paylater/{sub} 404 despite ACTIVE row). Same mechanism
 * as LENDING-ACTIVE-PREAPPROVAL-EMPTY-001 / LENDING-PAYLATER-IDENTITY-001.
 *
 * <p>Faithful conditions mirror LoanPreApprovalActiveQueryRlsTest:
 * non-superuser app role, production policy expression with FORCE RLS,
 * no wrapping test transaction. Requires Docker/Testcontainers.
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
@DisplayName("RLS-DECLARED-QUERY-TX-001 lending slice — declared reads under FORCE RLS")
class LendingDeclaredQueryRlsTest {

    private static final String APP_USER = "payu_app";
    private static final String APP_PASSWORD = "app";
    private static final UUID USER = UUID.fromString("8d177115-af87-47d5-8b94-a09e7cfa55bc");
    private static final UUID LOAN_ID = UUID.fromString("233e746a-57f3-4079-a881-4065e662cfb4");
    private static final UUID SCHEDULE_ID = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");

    private static final String[] RLS_TABLES = {
            "paylater_accounts", "credit_scores", "loans", "repayment_schedules", "loan_pre_approvals"
    };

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
    private TransactionClient transactionClient;

    @MockitoBean
    private WalletPaymentPort walletPaymentPort;

    @MockitoBean
    private EnhancedCreditScoringService enhancedCreditScoringService;

    @Autowired
    private LendingApplicationService lendingApplicationService;

    @Autowired
    private LoanManagementService loanManagementService;

    @Autowired
    private LoanPreApprovalService loanPreApprovalService;

    @BeforeEach
    void seedAsOwner() throws Exception {
        TenantContext.clear();
        // Identity stub: seeded score (650, != base 700) must survive enhanced scoring.
        lenient().when(enhancedCreditScoringService.calculateEnhancedCreditScore(any(), any()))
                .thenAnswer(inv -> inv.getArgument(1));
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement()) {
            for (String table : RLS_TABLES) {
                st.execute("ALTER TABLE " + table + " ENABLE ROW LEVEL SECURITY");
                st.execute("ALTER TABLE " + table + " FORCE ROW LEVEL SECURITY");
                st.execute("DROP POLICY IF EXISTS tenant_isolation_" + table + " ON " + table);
                st.execute("CREATE POLICY tenant_isolation_" + table + " ON " + table + " "
                        + "USING (current_setting('app.tenant_id', true) = 'SYSTEM' "
                        + "OR tenant_id = current_setting('app.tenant_id', true)) "
                        + "WITH CHECK (current_setting('app.tenant_id', true) = 'SYSTEM' "
                        + "OR tenant_id = current_setting('app.tenant_id', true))");
            }
            st.execute("DELETE FROM repayment_schedules");
            st.execute("DELETE FROM loan_pre_approvals");
            st.execute("DELETE FROM credit_scores");
            st.execute("DELETE FROM paylater_accounts");
            st.execute("DELETE FROM loans");
            st.execute("INSERT INTO paylater_accounts "
                    + "(id, user_id, credit_limit, used_credit, available_credit, status, "
                    + " created_at, updated_at, tenant_id, version) VALUES ("
                    + "'11111111-2222-3333-4444-555555555555', '" + USER + "', 5000000, 0, 5000000, 'ACTIVE', "
                    + "CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 'default', 0)");
            st.execute("INSERT INTO credit_scores "
                    + "(id, user_id, score, risk_category, last_calculated_at, created_at, updated_at, tenant_id, version) VALUES ("
                    + "'22222222-3333-4444-5555-666666666666', '" + USER + "', 650, 'GOOD', "
                    + "CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 'default', 0)");
            st.execute("INSERT INTO loans "
                    + "(id, external_id, user_id, type, principal_amount, interest_rate, tenure_months, "
                    + " monthly_installment, outstanding_balance, status, purpose, created_at, updated_at, "
                    + " tenant_id, version) VALUES ("
                    + "'" + LOAN_ID + "', 'EXT-RLS-1', '" + USER + "', 'PERSONAL_LOAN', 12000000, 0.14, 12, "
                    + "1078000, 12000000, 'APPROVED', 'seed', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 'default', 0)");
            st.execute("INSERT INTO repayment_schedules "
                    + "(id, loan_id, installment_number, installment_amount, principal_amount, interest_amount, "
                    + " outstanding_principal, due_date, status, paid_amount, created_at, updated_at, tenant_id, version) VALUES ("
                    + "'" + SCHEDULE_ID + "', '" + LOAN_ID + "', 1, 1078000, 1000000, 78000, "
                    + "12000000, CURRENT_DATE + 30, 'PENDING', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 'default', 0)");
        }
    }

    @Test
    void payLaterByUserIdReturnsSeededAccount() {
        assertThat(lendingApplicationService.getPayLaterByUserId(USER)).isPresent();
    }

    @Test
    void creditScoreByUserIdReturnsSeededScore() {
        var score = lendingApplicationService.getCreditScoreByUserId(USER);
        assertThat(score).isPresent();
        assertThat(score.get().getScore()).isEqualByComparingTo(new BigDecimal("650"));
    }

    @Test
    void repaymentSchedulesByLoanIdReturnsSeededRows() {
        var schedules = loanManagementService.getRepaymentScheduleByLoanId(LOAN_ID);
        assertThat(schedules).hasSize(1);
        assertThat(schedules.get(0).getId()).isEqualTo(SCHEDULE_ID);
    }

    @Test
    void checkPreApprovalUsesSeededScoreAndPersists() {
        LoanPreApprovalResponse response = loanPreApprovalService.checkPreApproval(
                new LoanPreApprovalRequest(USER,
                        id.payu.lending.domain.model.LoanType.PERSONAL_LOAN,
                        new BigDecimal("5000000"), 12, "rls-test"));

        assertThat(response.creditScore()).isEqualByComparingTo(new BigDecimal("650"));
        // Save must really persist (guards against a readOnly-tx mistake on the write path).
        assertThat(loanPreApprovalService.getPreApprovalById(response.preApprovalId())).isPresent();
    }

    @Test
    void unknownUserReadsAreEmpty() {
        UUID unknown = UUID.randomUUID();
        assertThat(lendingApplicationService.getPayLaterByUserId(unknown)).isEmpty();
        assertThat(lendingApplicationService.getCreditScoreByUserId(unknown)).isEmpty();
        assertThat(loanManagementService.getRepaymentScheduleByLoanId(unknown)).isEmpty();
    }
}
