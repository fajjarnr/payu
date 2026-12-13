package id.payu.transaction.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import id.payu.outbox.service.OutboxService;
import id.payu.security.multitenancy.TenantContext;
import id.payu.transaction.adapter.persistence.TransactionPersistenceAdapter;
import id.payu.transaction.adapter.persistence.VirtualAccountPersistenceAdapter;
import id.payu.transaction.application.scheduler.PaymentExpiryScheduler;
import id.payu.transaction.config.TestcontainersConfig;
import id.payu.transaction.domain.port.out.WalletServicePort;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Clock;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * PaymentExpiryScheduler tx-boundary redesign (former documented
 * limitation of the transaction RLS slice): both scheduled methods
 * carried whole-method {@code @Transactional}, so the binder settled on
 * tenant {@code 'default'} and partner-tenant expired transactions /
 * virtual accounts were NEVER auto-cancelled (reserved balances never
 * released). A SYSTEM span inside the old txs is unsafe (GUC binds once
 * per connection; the tenant listener rejects non-SYSTEM entities under
 * an explicit SYSTEM context at flush).
 *
 * <p>Faithful conditions mirror TransactionSchedulerRlsTest:
 * non-superuser app role, production FORCE RLS, manual scheduler
 * construction over real proxied adapters, superuser seeding.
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
@DisplayName("PaymentExpiryScheduler — per-row tx expiry sweeps under FORCE RLS")
class PaymentExpiryRlsTest {

    private static final String APP_USER = "payu_app";
    private static final String APP_PASSWORD = "app";

    private static final UUID ACCOUNT = UUID.fromString("750e8400-e29b-41d4-a716-446655440001");
    private static final UUID TX_DEF = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID TX_PAR = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID TX_PAR_FUTURE = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID VA_DEF = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID VA_PAR = UUID.fromString("55555555-5555-5555-5555-555555555555");
    private static final UUID VA_PAR_FUTURE = UUID.fromString("66666666-6666-6666-6666-666666666666");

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
    // keep the real PaymentExpiry sweeps off the seeded rows (wallet precedent).
    @MockitoBean(name = "taskScheduler")
    private org.springframework.scheduling.TaskScheduler taskScheduler;

    @Autowired
    private TransactionPersistenceAdapter transactionAdapter;

    @Autowired
    private VirtualAccountPersistenceAdapter virtualAccountAdapter;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void seedAsOwner() throws Exception {
        TenantContext.clear();
        try (Connection c = DriverManager.getConnection(TestcontainersConfig.POSTGRESQL.getJdbcUrl(),
                TestcontainersConfig.POSTGRESQL.getUsername(), TestcontainersConfig.POSTGRESQL.getPassword());
             Statement st = c.createStatement()) {
            st.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO " + APP_USER);
            st.execute("GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO " + APP_USER);
            st.execute("DELETE FROM virtual_accounts");
            st.execute("DELETE FROM transactions");
            insertTx(st, TX_DEF, "TXN-EXP-DEF", "default", "2020-01-01T00:00:00Z", "res-def");
            insertTx(st, TX_PAR, "TXN-EXP-PAR", "partner-tx", "2020-01-01T00:00:00Z", "res-par");
            insertTx(st, TX_PAR_FUTURE, "TXN-FUT-PAR", "partner-tx", "2999-01-01T00:00:00Z", "res-fut");
            insertVa(st, VA_DEF, "VA-DEF-001", "default", "2020-01-01T00:00:00Z");
            insertVa(st, VA_PAR, "VA-PAR-001", "partner-tx", "2020-01-01T00:00:00Z");
            insertVa(st, VA_PAR_FUTURE, "VA-FUT-001", "partner-tx", "2999-01-01T00:00:00Z");
        }
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    private static void insertTx(Statement st, UUID id, String ref, String tenant, String expiresAt,
                                 String reservationId) throws Exception {
        st.execute("INSERT INTO transactions (id, reference_number, sender_account_id, type, amount,"
                + " currency, status, reservation_id, expires_at, tenant_id, version, created_at, updated_at)"
                + " VALUES ('" + id + "', '" + ref + "', '" + ACCOUNT + "', 'INTERNAL_TRANSFER', 75000,"
                + " 'IDR', 'PENDING', '" + reservationId + "', '" + expiresAt + "', '" + tenant + "', 0,"
                + " NOW() - INTERVAL '2 hours', NOW())");
    }

    private static void insertVa(Statement st, UUID id, String vaNumber, String tenant, String expiresAt)
            throws Exception {
        st.execute("INSERT INTO virtual_accounts (id, va_number, bank_code, partner_id, amount, currency,"
                + " status, expires_at, tenant_id, version, created_at, updated_at) VALUES ('" + id + "', '"
                + vaNumber + "', 'BCA', '" + ACCOUNT + "', 50000, 'IDR', 'PENDING', '" + expiresAt + "', '"
                + tenant + "', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
    }

    private String txStatus(UUID id) throws Exception {
        return queryOne("SELECT status FROM transactions WHERE id = '" + id + "'");
    }

    private String vaStatus(UUID id) throws Exception {
        return queryOne("SELECT status FROM virtual_accounts WHERE id = '" + id + "'");
    }

    private String queryOne(String sql) throws Exception {
        try (Connection c = DriverManager.getConnection(TestcontainersConfig.POSTGRESQL.getJdbcUrl(),
                TestcontainersConfig.POSTGRESQL.getUsername(), TestcontainersConfig.POSTGRESQL.getPassword());
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    private PaymentExpiryScheduler scheduler(WalletServicePort walletPort, OutboxService outbox) {
        return new PaymentExpiryScheduler(transactionAdapter, virtualAccountAdapter, outbox, walletPort,
                Clock.systemUTC(), transactionManager);
    }

    @Test
    void expirePendingTransactionsCancelsDefaultAndPartnerRows() throws Exception {
        WalletServicePort walletPort = Mockito.mock(WalletServicePort.class);
        OutboxService outbox = Mockito.mock(OutboxService.class);

        scheduler(walletPort, outbox).expirePendingTransactions();

        assertThat(txStatus(TX_DEF)).isEqualTo("CANCELLED");
        assertThat(txStatus(TX_PAR)).isEqualTo("CANCELLED");
        assertThat(txStatus(TX_PAR_FUTURE)).isEqualTo("PENDING");
        verify(walletPort, times(1)).releaseBalance(eq(ACCOUNT), eq(TX_PAR.toString()), eq("res-par"),
                any(BigDecimal.class));
        verify(outbox, times(2)).createEvent(anyString(), anyString(), anyString(), any(), any(), anyString());
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }

    @Test
    void expireVirtualAccountsExpiresDefaultAndPartnerVAs() throws Exception {
        WalletServicePort walletPort = Mockito.mock(WalletServicePort.class);
        OutboxService outbox = Mockito.mock(OutboxService.class);

        scheduler(walletPort, outbox).expireVirtualAccounts();

        assertThat(vaStatus(VA_DEF)).isEqualTo("EXPIRED");
        assertThat(vaStatus(VA_PAR)).isEqualTo("EXPIRED");
        assertThat(vaStatus(VA_PAR_FUTURE)).isEqualTo("PENDING");
        verify(outbox, times(2)).createEvent(anyString(), anyString(), anyString(), any(), any(), anyString());
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }
}
