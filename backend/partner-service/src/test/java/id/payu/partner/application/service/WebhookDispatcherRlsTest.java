package id.payu.partner.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import id.payu.partner.adapter.persistence.repository.WebhookAttemptRepository;
import id.payu.partner.adapter.persistence.repository.WebhookDeliveryRepository;
import id.payu.partner.adapter.persistence.repository.WebhookSubscriptionRepository;
import id.payu.security.multitenancy.TenantContext;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * RLS-DECLARED-QUERY-TX-001 (partner slice): {@code dispatch} is
 * {@code @Async} with no transaction and no tenant — the subscription
 * lookup on FORCE RLS {@code webhook_subscriptions} always returned
 * empty, so external webhooks were never dispatched (internal handlers
 * still ran). {@code retryFailedDeliveries} bound tenant 'default' and
 * lazy-loaded subscriptions failed for partner rows, aborting the whole
 * batch every 30s. Now: SYSTEM snapshots + per-subscription/per-delivery
 * template transactions under the owning tenant, HTTP outside any tx.
 *
 * <p>Faithful conditions: NON-superuser app role as datasource user
 * (the shared harness superuser would bypass FORCE RLS and prove
 * nothing), production policies from Flyway (V20/V22), superuser seeding.
 * The dispatcher is constructed manually (same-package test constructor)
 * with a mock HttpClient capturing the tenant in force during send.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.jpa.hibernate.ddl-auto=none",
                "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect",
                "spring.datasource.driver-class-name=org.postgresql.Driver",
                "spring.task.scheduling.enabled=false",
                "spring.flyway.enabled=true",
                "partner.jwt.secret=test-jwt-secret"
        })
@Testcontainers(disabledWithoutDocker = true)
@Tag("integration")
@ActiveProfiles("test")
@DisplayName("WebhookDispatcher — tenant-scoped dispatch/retry under FORCE RLS")
class WebhookDispatcherRlsTest {

    private static final String APP_USER = "payu_app";
    private static final String APP_PASSWORD = "app";

    private static final long SUB_DEFAULT = 201L;
    private static final long SUB_PARTNER = 202L;
    private static final long DELIVERY_PARTNER = 301L;
    private static final long DELIVERY_DEFAULT = 302L;

    @Container
    static final PostgreSQLContainer PG = new PostgreSQLContainer("postgres:16-alpine")
            .withDatabaseName("partner_test");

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
        // application-local.yml points the primary datasource at localhost
        // (support IT trap): repoint it at the container too.
        registry.add("spring.datasource.primary.jdbc-url", PG::getJdbcUrl);
        registry.add("spring.datasource.primary.username", () -> APP_USER);
        registry.add("spring.datasource.primary.password", () -> APP_PASSWORD);
        registry.add("spring.datasource.primary.driver-class-name", () -> "org.postgresql.Driver");
    }

    @MockitoBean(name = "taskScheduler")
    private org.springframework.scheduling.TaskScheduler taskScheduler;

    @Autowired
    private WebhookSubscriptionRepository subscriptionRepository;

    @Autowired
    private WebhookDeliveryRepository deliveryRepository;

    @Autowired
    private WebhookAttemptRepository attemptRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void seedAsOwner() throws Exception {
        TenantContext.clear();
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement()) {
            st.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO " + APP_USER);
            st.execute("GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO " + APP_USER);
            st.execute("DELETE FROM webhook_attempts");
            st.execute("DELETE FROM webhook_deliveries");
            st.execute("DELETE FROM webhook_subscriptions");
            st.execute("DELETE FROM partners");
            st.execute("INSERT INTO partners (id, name, type, email, tenant_id) VALUES "
                    + "(101, 'DefaultPartner', 'MERCHANT', 'def@example.com', 'default'), "
                    + "(102, 'PartnerX', 'MERCHANT', 'par@example.com', 'partner-x')");
            insertSubscription(st, SUB_DEFAULT, 101, "https://8.8.8.8/hook-def", "default");
            insertSubscription(st, SUB_PARTNER, 102, "https://8.8.8.8/hook-par", "partner-x");
            insertDelivery(st, DELIVERY_PARTNER, SUB_PARTNER, "evt-retry-par", "2020-01-01T00:00:00Z");
            insertDelivery(st, DELIVERY_DEFAULT, SUB_DEFAULT, "evt-retry-def", "2020-01-02T00:00:00Z");
        }
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    private static void insertSubscription(Statement st, long id, long partnerId, String url, String tenant)
            throws Exception {
        st.execute("INSERT INTO webhook_subscriptions (id, partner_id, url, events, secret, active,"
                + " max_retries, tenant_id, version, created_at, updated_at) VALUES (" + id + ", " + partnerId
                + ", '" + url + "', 'payment.completed', 'whsec_test_secret', true, 5, '" + tenant + "', 0,"
                + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
    }

    private static void insertDelivery(Statement st, long id, long subscriptionId, String eventId,
                                       String nextRetryAt) throws Exception {
        st.execute("INSERT INTO webhook_deliveries (id, subscription_id, event_id, event_type, payload, status,"
                + " attempt_count, max_attempts, next_retry_at, version, created_at) VALUES (" + id + ", "
                + subscriptionId + ", '" + eventId + "', 'payment.completed', '{}', 'FAILED', 1, 5, '"
                + nextRetryAt + "', 0, CURRENT_TIMESTAMP)");
    }

    private String deliveryStatus(long deliveryId) throws Exception {
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT status FROM webhook_deliveries WHERE subscription_id IN ("
                     + "SELECT id FROM webhook_subscriptions WHERE id = " + deliveryId + ")")) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    private long countDeliveries(long subscriptionId, String eventId) throws Exception {
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM webhook_deliveries WHERE subscription_id = "
                     + subscriptionId + " AND event_id = '" + eventId + "'")) {
            assertThat(rs.next()).isTrue();
            return rs.getLong(1);
        }
    }

    @SuppressWarnings("unchecked")
    private HttpClient capturingHttpClient(List<String> seenTenants) throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> ok = mock(HttpResponse.class);
        when(ok.statusCode()).thenReturn(200);
        when(ok.body()).thenReturn("ok");
        doAnswer(inv -> {
            seenTenants.add(TenantContext.getTenantId());
            return ok;
        }).when(httpClient).send(any(), any());
        return httpClient;
    }

    private WebhookDispatcherService dispatcher(HttpClient httpClient) {
        return new WebhookDispatcherService(subscriptionRepository, deliveryRepository, attemptRepository,
                httpClient, new WebhookUrlValidatorService(), List.of(), transactionManager);
    }

    @Test
    void dispatchReachesPartnerAndDefaultSubscriptions() throws Exception {
        List<String> seenTenants = Collections.synchronizedList(new java.util.ArrayList<>());
        WebhookDispatcherService dispatcher = dispatcher(capturingHttpClient(seenTenants));

        dispatcher.dispatch("payment.completed", "evt-dispatch-1", Map.of("k", "v"));

        assertThat(countDeliveries(SUB_PARTNER, "evt-dispatch-1")).isEqualTo(1);
        assertThat(countDeliveries(SUB_DEFAULT, "evt-dispatch-1")).isEqualTo(1);
        assertThat(seenTenants).containsExactlyInAnyOrder("default", "partner-x");
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }

    @Test
    void retryProcessesPartnerDeliveryWithoutPoisoningDefault() throws Exception {
        List<String> seenTenants = Collections.synchronizedList(new java.util.ArrayList<>());
        WebhookDispatcherService dispatcher = dispatcher(capturingHttpClient(seenTenants));

        dispatcher.retryFailedDeliveries();

        // Partner delivery (earliest next_retry_at) first: must complete
        // and must not abort the default-tenant row behind it.
        assertThat(deliveryStatus(SUB_PARTNER)).isEqualTo("DELIVERED");
        assertThat(deliveryStatus(SUB_DEFAULT)).isEqualTo("DELIVERED");
        assertThat(seenTenants).containsExactly("partner-x", "default");
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }
}
