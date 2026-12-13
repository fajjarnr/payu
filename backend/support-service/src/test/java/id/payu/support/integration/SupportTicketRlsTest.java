package id.payu.support.integration;

import static org.assertj.core.api.Assertions.assertThat;

import id.payu.security.multitenancy.TenantContext;
import id.payu.support.application.service.SupportTicketService;
import id.payu.support.domain.port.out.SupportTicketEventPublisherPort;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * RLS-DECLARED-QUERY-TX-001 (support slice): {@code list()} had no
 * transaction, so its derived queries ran in autocommit and
 * {@code TenantDataSource} skipped the GUC bind — the ticket list was
 * always empty under FORCE RLS. Additionally {@code create()} hardcoded
 * tenant {@code 'payu'} while the binder falls back to {@code 'default'}
 * when no tenant header/claim is present, so creation violated the
 * policy WITH CHECK for default-context callers (rows=0 live).
 *
 * <p>Faithful conditions mirror the lending/wallet/billing slices:
 * non-superuser app role, production FORCE RLS policy (V5), no wrapping
 * test transaction, superuser seeding.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.jpa.hibernate.ddl-auto=none",
                "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect",
                "spring.datasource.driver-class-name=org.postgresql.Driver",
                "spring.task.scheduling.enabled=false",
                // test-resources application.yml disables Flyway + H2; this
                // IT needs real migrations on the Testcontainers PG.
                "spring.flyway.enabled=true"
        })
@Testcontainers(disabledWithoutDocker = true)
@Tag("integration")
@DisplayName("RLS-DECLARED-QUERY-TX-001 support slice — ticket list under FORCE RLS")
class SupportTicketRlsTest {

    private static final String APP_USER = "payu_app";
    private static final String APP_PASSWORD = "app";

    private static final UUID TICKET_OPEN = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID TICKET_RESOLVED = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID TICKET_OTHER_USER = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID TICKET_PARTNER = UUID.fromString("44444444-4444-4444-4444-444444444444");

    @Container
    static final PostgreSQLContainer PG = new PostgreSQLContainer("postgres:16-alpine")
            .withDatabaseName("support_test");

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
        // support-service runs on the TenantDataSource-wrapped primary
        // datasource (application-local.yml points it at localhost).
        registry.add("spring.datasource.primary.jdbc-url", PG::getJdbcUrl);
        registry.add("spring.datasource.primary.username", () -> APP_USER);
        registry.add("spring.datasource.primary.password", () -> APP_PASSWORD);
        registry.add("spring.datasource.primary.driver-class-name", () -> "org.postgresql.Driver");
    }

    @MockitoBean
    private SupportTicketEventPublisherPort publisherPort;

    // Hygiene (support app has no @EnableScheduling; the outbox starter
    // polls on a scheduler): keep background threads off this context.
    @MockitoBean(name = "taskScheduler")
    private org.springframework.scheduling.TaskScheduler taskScheduler;

    @Autowired
    private SupportTicketService ticketService;

    @BeforeEach
    void seedAsOwner() throws Exception {
        TenantContext.clear();
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement()) {
            st.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO " + APP_USER);
            st.execute("GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO " + APP_USER);
            st.execute("DELETE FROM support_tickets");
            insertTicket(st, TICKET_OPEN, "user-1", "payu", "OPEN");
            insertTicket(st, TICKET_RESOLVED, "user-1", "payu", "RESOLVED");
            insertTicket(st, TICKET_OTHER_USER, "user-2", "payu", "OPEN");
            insertTicket(st, TICKET_PARTNER, "user-1", "partner-x", "OPEN");
        }
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    private static void insertTicket(Statement st, UUID id, String userId, String tenant, String status)
            throws Exception {
        st.execute("INSERT INTO support_tickets (id, tenant_id, user_id, subject, description, category,"
                + " priority, status, created_at, updated_at) VALUES ('" + id + "', '" + tenant + "', '" + userId
                + "', 'Subject " + id + "', 'desc', 'OTHER', 'MEDIUM', '" + status + "',"
                + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
    }

    private String tenantOf(UUID ticketId) throws Exception {
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT tenant_id FROM support_tickets WHERE id = '" + ticketId + "'")) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    @Test
    void listUnderPayuContextReturnsSeededRowsAndHidesPartnerRow() {
        TenantContext.setTenantId("payu");
        try {
            var mine = ticketService.list("user-1", null);
            // 2 'payu' rows for user-1; the partner-x row for the same user
            // must stay invisible (negative control).
            assertThat(mine).hasSize(2);
            assertThat(mine).extracting("id").containsExactlyInAnyOrder(TICKET_OPEN, TICKET_RESOLVED);
        } finally {
            TenantContext.clear();
        }
    }

    @Test
    void listByStatusBranchFilters() {
        TenantContext.setTenantId("payu");
        try {
            assertThat(ticketService.list("user-1", "OPEN")).hasSize(1);
            assertThat(ticketService.list("user-1", "RESOLVED")).hasSize(1);
            assertThat(ticketService.list("user-1", "CLOSED")).isEmpty();
        } finally {
            TenantContext.clear();
        }
    }

    @Test
    void defaultContextCreateListRoundTrip() throws Exception {
        // No tenant header/claim: binder + writer must agree on 'default'
        // (pre-fix create hardcoded 'payu' and violated WITH CHECK here).
        TenantContext.clear();
        var created = ticketService.create("user-9",
                Map.of("subject", "Help", "description", "Broken", "category", "ACCOUNT", "priority", "HIGH"));
        assertThat(tenantOf(created.id())).isEqualTo("default");
        assertThat(ticketService.list("user-9", null)).hasSize(1);
        assertThat(TenantContext.isExplicitlySet()).isFalse();
    }

    @Test
    void payuContextCreateListRoundTrip() throws Exception {
        TenantContext.setTenantId("payu");
        try {
            var created = ticketService.create("user-7",
                    Map.of("subject", "Card lost", "description", "Block it", "category", "CARD", "priority", "URGENT"));
            assertThat(tenantOf(created.id())).isEqualTo("payu");
            assertThat(ticketService.list("user-7", null)).hasSize(1);
        } finally {
            TenantContext.clear();
        }
    }

    @Test
    void unknownUserListIsEmpty() {
        TenantContext.setTenantId("payu");
        try {
            assertThat(ticketService.list("user-nobody", null)).isEmpty();
        } finally {
            TenantContext.clear();
        }
    }
}
