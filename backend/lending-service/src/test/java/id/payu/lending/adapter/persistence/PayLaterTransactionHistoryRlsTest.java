package id.payu.lending.adapter.persistence;

import id.payu.lending.adapter.client.AccountGrpcClient;
import id.payu.lending.adapter.external.TransactionClient;
import id.payu.lending.application.service.PayLaterTransactionService;
import id.payu.lending.domain.model.PayLaterTransaction;
import id.payu.lending.domain.port.out.WalletPaymentPort;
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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * LENDING-PAYLATER-IDENTITY-001 (history half) regression: getTransactionHistory
 * ran without a transaction, so its declared queries executed in autocommit,
 * TenantDataSource skipped the SET LOCAL app.tenant_id binding, and FORCE RLS
 * hid the ACTIVE paylater account (400 "PayLater account not found" despite
 * the row existing). Same mechanism as LENDING-ACTIVE-PREAPPROVAL-EMPTY-001.
 *
 * <p>Faithful conditions: non-superuser app role, FORCE RLS production policy
 * expression on both paylater tables, no wrapping test transaction.
 * Requires Docker/Testcontainers (rootful Podman TCP works — see
 * LoanPreApprovalActiveQueryRlsTest javadoc for the run command).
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
@DisplayName("LENDING-PAYLATER-IDENTITY-001 — transaction history under FORCE RLS")
class PayLaterTransactionHistoryRlsTest {

    private static final String APP_USER = "payu_app";
    private static final String APP_PASSWORD = "app";
    private static final UUID USER = UUID.fromString("8d177115-af87-47d5-8b94-a09e7cfa55bc");
    private static final UUID ACCOUNT_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID TXN_ID = UUID.fromString("66666666-7777-8888-9999-000000000000");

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

    @Autowired
    private PayLaterTransactionService payLaterTransactionService;

    @BeforeEach
    void seedAsOwner() throws Exception {
        TenantContext.clear();
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement()) {
            for (String table : new String[]{"paylater_accounts", "paylater_transactions"}) {
                st.execute("ALTER TABLE " + table + " ENABLE ROW LEVEL SECURITY");
                st.execute("ALTER TABLE " + table + " FORCE ROW LEVEL SECURITY");
                st.execute("DROP POLICY IF EXISTS tenant_isolation_" + table + " ON " + table);
                st.execute("CREATE POLICY tenant_isolation_" + table + " ON " + table + " "
                        + "USING (current_setting('app.tenant_id', true) = 'SYSTEM' "
                        + "OR tenant_id = current_setting('app.tenant_id', true)) "
                        + "WITH CHECK (current_setting('app.tenant_id', true) = 'SYSTEM' "
                        + "OR tenant_id = current_setting('app.tenant_id', true))");
            }
            st.execute("DELETE FROM paylater_transactions");
            st.execute("DELETE FROM paylater_accounts");
            st.execute("INSERT INTO paylater_accounts "
                    + "(id, user_id, credit_limit, used_credit, available_credit, status, "
                    + " created_at, updated_at, tenant_id, version) VALUES ("
                    + "'" + ACCOUNT_ID + "', '" + USER + "', 5000000, 0, 5000000, 'ACTIVE', "
                    + "CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 'default', 0)");
            st.execute("INSERT INTO paylater_transactions "
                    + "(id, external_id, paylater_account_id, type, amount, merchant_name, status, "
                    + " transaction_date, created_at, updated_at, tenant_id, version) VALUES ("
                    + "'" + TXN_ID + "', 'PYLT-TEST1', '" + ACCOUNT_ID + "', 'PURCHASE', 10000, "
                    + "'Probe Merchant', 'COMPLETED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, "
                    + "CURRENT_TIMESTAMP, 'default', 0)");
        }
    }

    @Test
    void transactionHistoryReturnsSeededRows() {
        List<PayLaterTransaction> history = payLaterTransactionService.getTransactionHistory(USER);

        assertThat(history).hasSize(1);
        assertThat(history.get(0).getId()).isEqualTo(TXN_ID);
    }

    @Test
    void unknownUserHistoryStillNotFound() {
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> payLaterTransactionService.getTransactionHistory(UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("PayLater account not found");
    }
}
