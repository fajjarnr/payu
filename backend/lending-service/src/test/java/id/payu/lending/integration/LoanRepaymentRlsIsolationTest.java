package id.payu.lending.integration;

import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ADR-0033 / V13: loan_repayment_payments tenant isolation.
 * Requires Docker (Testcontainers) — on hosts without Docker this class is
 * skipped via disabledWithoutDocker (the fleet-standard gate used by the
 * sibling RLS ITs; the previous PAYU_DOCKER_AVAILABLE env gate was set
 * nowhere in CI, so this test silently never ran there).
 */
@Testcontainers(disabledWithoutDocker = true)
class LoanRepaymentRlsIsolationTest {

    @Container
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("payu_lending_test")
            .withUsername("owner")
            .withPassword("test");

    @Test
    void tenantSeesOnlyOwnRepayments() throws Exception {
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement()) {
            st.execute("CREATE TABLE loan_repayment_payments (id bigint primary key, tenant_id varchar(255) not null default 'default')");
            st.execute("INSERT INTO loan_repayment_payments VALUES (1,'tenant-a'),(2,'tenant-b'),(3,'default')");
            st.execute("ALTER TABLE loan_repayment_payments ENABLE ROW LEVEL SECURITY");
            st.execute("ALTER TABLE loan_repayment_payments FORCE ROW LEVEL SECURITY");
            st.execute("CREATE POLICY tenant_isolation_loan_repayment_payments ON loan_repayment_payments "
                    + "USING (current_setting('app.tenant_id', true) = 'SYSTEM' OR tenant_id = current_setting('app.tenant_id', true)) "
                    + "WITH CHECK (current_setting('app.tenant_id', true) = 'SYSTEM' OR tenant_id = current_setting('app.tenant_id', true))");
            st.execute("CREATE ROLE app LOGIN PASSWORD 'app'");
            st.execute("GRANT SELECT ON loan_repayment_payments TO app");
            try (Connection app = DriverManager.getConnection(PG.getJdbcUrl().replace("/payu_lending_test", "/payu_lending_test"), "app", "app")) {
                app.setAutoCommit(false);
                try (Statement s2 = app.createStatement()) {
                    ResultSet rs = s2.executeQuery("SELECT count(*) FROM loan_repayment_payments");
                    rs.next();
                    assertThat(rs.getInt(1)).isZero();
                    s2.execute("SET LOCAL app.tenant_id = 'tenant-a'");
                    rs = s2.executeQuery("SELECT count(*) FROM loan_repayment_payments");
                    rs.next();
                    assertThat(rs.getInt(1)).isEqualTo(1);
                }
                app.rollback();
            }
        }
    }
}
