package id.payu.billing.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import id.payu.billing.application.service.PaymentService;
import id.payu.billing.application.service.SubscriptionService;
import id.payu.billing.domain.port.out.BillerPort;
import id.payu.billing.domain.port.out.BillPaymentPersistencePort;
import id.payu.billing.domain.port.out.PaymentEventPort;
import id.payu.billing.domain.port.out.SubscriptionEventPort;
import id.payu.billing.domain.port.out.WalletPort;
import id.payu.security.multitenancy.TenantContext;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * RLS-DECLARED-QUERY-TX-001 (billing slice): declared reads called from
 * non-transactional boundaries ran in autocommit, so TenantDataSource
 * skipped SET LOCAL and FORCE RLS returned empty:
 * <ul>
 *   <li>{@code PaymentService.startOrResume} (NOT_SUPPORTED saga pattern)
 *       idempotency pre-check always missed;</li>
 *   <li>{@code getPaymentByReference} always empty;</li>
 *   <li>{@code reconcilePayments} sweep (NOT_SUPPORTED) never saw rows;</li>
 *   <li>subscription sweeps bound tenant 'default' (scheduler thread has
 *       no context) — partner subscriptions never charged/dunned/trial-activated;</li>
 *   <li>{@code processScheduledCharge} Kafka path bound 'default' — partner
 *       subscription treated as not found and the event acked successfully.</li>
 * </ul>
 *
 * <p>Faithful conditions mirror the lending/wallet/transaction slices:
 * non-superuser app role as datasource user, production FORCE RLS policy
 * from the Flyway schema, no wrapping test transaction, superuser seeding.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.jpa.hibernate.ddl-auto=none",
                "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect",
                "spring.datasource.driver-class-name=org.postgresql.Driver",
                "spring.task.scheduling.enabled=false"
        })
@Testcontainers(disabledWithoutDocker = true)
@Tag("integration")
@DisplayName("RLS-DECLARED-QUERY-TX-001 billing slice — declared reads and sweeps under FORCE RLS")
class BillingDeclaredQueryRlsTest {

    private static final String APP_USER = "payu_app";
    private static final String APP_PASSWORD = "app";

    private static final UUID PAY_DEFAULT = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID PAY_PARTNER = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID PLAN_DEFAULT = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID PLAN_PARTNER = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID SUB_DEFAULT = UUID.fromString("55555555-5555-5555-5555-555555555555");
    private static final UUID SUB_PARTNER = UUID.fromString("66666666-6666-6666-6666-666666666666");
    private static final UUID SUB_TRIAL_PARTNER = UUID.fromString("77777777-7777-7777-7777-777777777777");

    private static final String REF_DEFAULT = "BILL-DEF-001";
    private static final String REF_PARTNER = "BILL-PAR-001";
    private static final String IDEMPOTENCY_KEY = "idem-bill-def-1";
    private static final String PARTNER_TENANT = "partner-bill";

    @Container
    static final PostgreSQLContainer PG = new PostgreSQLContainer("postgres:16-alpine")
            .withDatabaseName("billing_test");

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
        registry.add("spring.datasource.url", PG::getJdbcUrl);
        registry.add("spring.datasource.username", () -> APP_USER);
        registry.add("spring.datasource.password", () -> APP_PASSWORD);
    }

    @MockitoBean
    private WalletPort walletPort;

    @MockitoBean
    private BillerPort billerPort;

    @MockitoBean
    private PaymentEventPort paymentEventPort;

    @MockitoBean
    private SubscriptionEventPort subscriptionEventPort;

    // Keep @Scheduled sweeps (due/trial/reconcile) from firing mid-test on
    // the scheduler thread and racing the seeded rows; the sweeps under
    // test are invoked manually (wallet IT precedent).
    @MockitoBean(name = "taskScheduler")
    private org.springframework.scheduling.TaskScheduler taskScheduler;

    @Autowired
    private BillPaymentPersistencePort billPaymentPort;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private SubscriptionService subscriptionService;

    @BeforeEach
    void seedAsOwner() throws Exception {
        TenantContext.clear();
        lenient().when(walletPort.reserveBalance(anyString(), any(BigDecimal.class), anyString()))
                .thenReturn(new WalletPort.ReserveResult("reservation-1", "RESERVED"));
        lenient().when(billerPort.pay(anyString(), anyString(), any(BigDecimal.class), anyString()))
                .thenReturn(new BillerPort.PaymentResult("00", "OK", "biller-tx-1", "SUCCESS", Instant.now()));
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement()) {
            st.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO " + APP_USER);
            st.execute("GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO " + APP_USER);
            st.execute("DELETE FROM subscription_charges");
            st.execute("DELETE FROM subscriptions");
            st.execute("DELETE FROM subscription_plans");
            st.execute("DELETE FROM bill_payments");
            insertPayment(st, PAY_DEFAULT, REF_DEFAULT, "COMPLETED", "default", IDEMPOTENCY_KEY);
            insertPayment(st, PAY_PARTNER, REF_PARTNER, "PROCESSING", PARTNER_TENANT, "idem-bill-par-1");
            insertPlan(st, PLAN_DEFAULT, "partner-1", "Plan Def", "default");
            insertPlan(st, PLAN_PARTNER, "partner-2", "Plan Par", PARTNER_TENANT);
            insertSubscription(st, SUB_DEFAULT, PLAN_DEFAULT, "acc-def-001", "partner-1", "ACTIVE", "default", null);
            insertSubscription(st, SUB_PARTNER, PLAN_PARTNER, "acc-par-001", "partner-2", "ACTIVE", PARTNER_TENANT, null);
            insertSubscription(st, SUB_TRIAL_PARTNER, PLAN_PARTNER, "acc-tri-001", "partner-2", "TRIAL",
                    PARTNER_TENANT, "2026-01-01T00:00:00");
        }
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    private static void insertPayment(Statement st, UUID id, String ref, String status, String tenant,
                                      String idempotencyKey) throws Exception {
        st.execute("INSERT INTO bill_payments (id, account_id, reference_number, biller_type, customer_id,"
                + " amount, admin_fee, total_amount, status, idempotency_key, tenant_id, version,"
                + " created_at, updated_at) VALUES ('" + id + "', 'acc-001', '" + ref + "', 'PLN', 'CUST-001',"
                + " 10000, 0, 10000, '" + status + "', '" + idempotencyKey + "', '" + tenant + "', 0,"
                + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
    }

    private static void insertPlan(Statement st, UUID id, String partnerId, String name, String tenant)
            throws Exception {
        st.execute("INSERT INTO subscription_plans (id, partner_id, plan_name, billing_interval, price,"
                + " currency, tenant_id, version, created_at, updated_at) VALUES ('" + id + "', '" + partnerId
                + "', '" + name + "', 'MONTHLY', 10000, 'IDR', '" + tenant + "', 0,"
                + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
    }

    private static void insertSubscription(Statement st, UUID id, UUID planId, String accountId, String partnerId,
                                           String status, String tenant, String trialEndAt) throws Exception {
        st.execute("INSERT INTO subscriptions (id, account_id, plan_id, partner_id, status, current_price,"
                + " currency, trial_end_at, current_period_start, current_period_end, next_billing_at,"
                + " dunning_attempts, tenant_id, version, created_at, updated_at) VALUES ('" + id + "', '"
                + accountId + "', '" + planId + "', '" + partnerId + "', '" + status + "', 10000, 'IDR', "
                + (trialEndAt == null ? "NULL" : "'" + trialEndAt + "'")
                + ", '2026-01-01T00:00:00', '2026-02-01T00:00:00', '2026-01-01T00:00:00', 0, '" + tenant
                + "', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
    }

    private long countAsOwner(String sql) throws Exception {
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            assertThat(rs.next()).isTrue();
            return rs.getLong(1);
        }
    }

    @Test
    void findByReferenceNumberReturnsSeededRow() {
        assertThat(billPaymentPort.findByReferenceNumber(REF_DEFAULT)).isPresent();
    }

    @Test
    void findByIdempotencyKeyReturnsSeededRow() {
        assertThat(billPaymentPort.findByIdempotencyKey(IDEMPOTENCY_KEY)).isPresent();
    }

    @Test
    void partnerRowVisibleToPartnerTenantOnly() {
        // Negative control first: default-tenant read must NOT see partner row.
        assertThat(billPaymentPort.findByReferenceNumber(REF_PARTNER)).isEmpty();
        TenantContext.setTenantId(PARTNER_TENANT);
        try {
            assertThat(billPaymentPort.findByReferenceNumber(REF_PARTNER)).isPresent();
        } finally {
            TenantContext.clear();
        }
    }

    @Test
    void getPaymentByReferenceReturnsSeededRow() {
        assertThat(paymentService.getPaymentByReference(REF_DEFAULT)).isPresent();
    }

    @Test
    void reconcileSweepProcessesPartnerRow() throws Exception {
        paymentService.reconcilePayments();

        // Partner PROCESSING row reserved+paid under its owning tenant.
        verify(walletPort, times(1)).reserveBalance(anyString(), any(BigDecimal.class), anyString());
        assertThat(countAsOwner("SELECT COUNT(*) FROM bill_payments WHERE id = '" + PAY_PARTNER
                + "' AND status = 'COMPLETED'")).isEqualTo(1);
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }

    @Test
    void scheduledChargeProcessesPartnerSubscription() throws Exception {
        subscriptionService.processScheduledCharge(SUB_PARTNER);

        assertThat(countAsOwner("SELECT COUNT(*) FROM subscription_charges WHERE subscription_id = '"
                + SUB_PARTNER + "'")).isEqualTo(1);
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }

    @Test
    void dueSweepProcessesDefaultAndPartnerSubscriptions() throws Exception {
        Integer processed = subscriptionService.processDueSubscriptions();

        assertThat(processed).isEqualTo(2);
        assertThat(countAsOwner("SELECT COUNT(*) FROM subscription_charges WHERE subscription_id IN ('"
                + SUB_DEFAULT + "', '" + SUB_PARTNER + "')")).isEqualTo(2);
        // Owning-tenant visibility: each charge row visible to its tenant.
        TenantContext.setTenantId(PARTNER_TENANT);
        try {
            assertThat(countAsOwner("SELECT COUNT(*) FROM subscription_charges WHERE tenant_id = '"
                    + PARTNER_TENANT + "'")).isEqualTo(1);
        } finally {
            TenantContext.clear();
        }
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }

    @Test
    void expiredTrialsSweepActivatesPartnerTrial() throws Exception {
        Integer processed = subscriptionService.processExpiredTrials();

        assertThat(processed).isEqualTo(1);
        assertThat(countAsOwner("SELECT COUNT(*) FROM subscriptions WHERE id = '" + SUB_TRIAL_PARTNER
                + "' AND status = 'ACTIVE'")).isEqualTo(1);
        assertThat(countAsOwner("SELECT COUNT(*) FROM subscription_charges WHERE subscription_id = '"
                + SUB_TRIAL_PARTNER + "'")).isEqualTo(1);
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }

    @Test
    void failedChargePersistsFailedRowAndPastDueInsideTemplate() throws Exception {
        // Riskiest interaction of the per-row template: processCharge's
        // internal catch persists the FAILED charge + PAST_DUE subscription
        // in the SAME tx the template commits. A rollback-only regression
        // there would lose the failed-charge audit row silently.
        lenient().when(walletPort.reserveBalance(
                        org.mockito.ArgumentMatchers.eq("acc-par-001"), any(BigDecimal.class), anyString()))
                .thenReturn(new WalletPort.ReserveResult(null, "INSUFFICIENT_BALANCE"));

        subscriptionService.processScheduledCharge(SUB_PARTNER);

        assertThat(countAsOwner("SELECT COUNT(*) FROM subscription_charges WHERE subscription_id = '"
                + SUB_PARTNER + "' AND status = 'FAILED' AND tenant_id = '" + PARTNER_TENANT + "'"))
                .isEqualTo(1);
        assertThat(countAsOwner("SELECT COUNT(*) FROM subscriptions WHERE id = '" + SUB_PARTNER
                + "' AND status = 'PAST_DUE' AND tenant_id = '" + PARTNER_TENANT + "'")).isEqualTo(1);
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }

    @Test
    void scheduledChargeUnknownIdIsNoop() throws Exception {
        subscriptionService.processScheduledCharge(UUID.randomUUID());
        assertThat(countAsOwner("SELECT COUNT(*) FROM subscription_charges")).isZero();
        assertThat(Mockito.mockingDetails(walletPort).getInvocations()).isEmpty();
    }
}
