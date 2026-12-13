package id.payu.lending.adapter.persistence;

import id.payu.lending.domain.model.LoanPreApproval;
import id.payu.lending.integration.TestContainersConfig;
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

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * LENDING-ACTIVE-PREAPPROVAL-EMPTY-001 regression: the declared-query
 * {@code findActiveByUserId} ran in autocommit, so TenantDataSource skipped
 * its SET LOCAL app.tenant_id binding and FORCE RLS hid every row (404 on
 * GET /pre-approval/user/{id}/active despite an APPROVED row existing).
 *
 * <p>Faithful conditions, mirroring TenantDataSourceRlsTest: the app connects
 * as a dedicated NON-superuser role (superuser bypasses RLS -> vacuous
 * green), the production policy expression with FORCE ROW LEVEL SECURITY,
 * and no wrapping test transaction (@SpringBootTest does not wrap) so the
 * adapter call runs exactly as in production. Requires Docker/Testcontainers;
 * run with e.g. {@code DOCKER_HOST=tcp://127.0.0.1:2375
 * TESTCONTAINERS_RYUK_DISABLED=true mvn -f backend/pom.xml test
 * -pl :lending-service -am -Dtest=LoanPreApprovalActiveQueryRlsTest}.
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
@DisplayName("LENDING-ACTIVE-PREAPPROVAL-EMPTY-001 — active query under FORCE RLS")
class LoanPreApprovalActiveQueryRlsTest {

    private static final String APP_USER = "payu_app";
    private static final String APP_PASSWORD = "app";
    private static final UUID SEEDED_USER = UUID.fromString("8d177115-af87-47d5-8b94-a09e7cfa55bc");
    private static final UUID SEEDED_ID = UUID.fromString("5339c001-7d15-4fda-adb9-d3cf56d95450");

    @Container
    static final PostgreSQLContainer PG = new PostgreSQLContainer("postgres:16-alpine")
            .withDatabaseName("payu_lending_test");

    @DynamicPropertySource
    static void datasourceProps(DynamicPropertyRegistry registry) throws Exception {
        // App connects as a dedicated NON-superuser role (superuser bypasses RLS).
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

    // Same mock set as RepaymentScheduleIntegrationTest: outbox/grpc/wallet
    // collaborators stay out of this persistence-focused context.
    @MockitoBean
    private OutboxService outboxService;

    @MockitoBean
    private id.payu.lending.adapter.client.AccountGrpcClient accountClient;

    @MockitoBean
    private id.payu.lending.adapter.external.TransactionClient transactionClient;

    @MockitoBean
    private id.payu.lending.domain.port.out.WalletPaymentPort walletPaymentPort;

    @Autowired
    private LoanPreApprovalPersistenceAdapter adapter;

    @BeforeEach
    void seedAsOwner() throws Exception {
        TenantContext.clear();
        // Policy + seed as the container superuser (setup bypasses RLS;
        // the app role under test does not).
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement()) {
            st.execute("ALTER TABLE loan_pre_approvals ENABLE ROW LEVEL SECURITY");
            st.execute("ALTER TABLE loan_pre_approvals FORCE ROW LEVEL SECURITY");
            st.execute("DROP POLICY IF EXISTS tenant_isolation_loan_pre_approvals ON loan_pre_approvals");
            st.execute("CREATE POLICY tenant_isolation_loan_pre_approvals ON loan_pre_approvals "
                    + "USING (current_setting('app.tenant_id', true) = 'SYSTEM' "
                    + "OR tenant_id = current_setting('app.tenant_id', true)) "
                    + "WITH CHECK (current_setting('app.tenant_id', true) = 'SYSTEM' "
                    + "OR tenant_id = current_setting('app.tenant_id', true))");
            st.execute("DELETE FROM loan_pre_approvals");
            st.execute("INSERT INTO loan_pre_approvals "
                    + "(id, user_id, loan_type, requested_amount, status, valid_until, "
                    + " created_at, updated_at, tenant_id, version) VALUES ("
                    + "'" + SEEDED_ID + "', '" + SEEDED_USER + "', 'PERSONAL_LOAN', 5000000, "
                    + "'APPROVED', DATE '" + LocalDate.now().plusYears(1) + "', "
                    + "CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 'default', 0)");
        }
    }

    @Test
    void activePreApprovalIsVisibleToAppRole() {
        Optional<LoanPreApproval> found = adapter.findActiveByUserId(SEEDED_USER);

        assertThat(found).isPresent();
        assertThat(found.get().getId()).isEqualTo(SEEDED_ID);
    }

    @Test
    void unknownUserReturnsEmpty() {
        assertThat(adapter.findActiveByUserId(UUID.randomUUID())).isEmpty();
    }
}
