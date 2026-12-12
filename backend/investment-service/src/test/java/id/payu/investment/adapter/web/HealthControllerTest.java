package id.payu.investment.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.Set;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.listener.ListenerContainerRegistry;
import org.springframework.kafka.listener.MessageListenerContainer;

/**
 * Characterization of HealthController (investment-service).
 *
 * <p>Plain instantiation (manual ctor — @InjectMocks cannot express the null
 * registry branch). Fixed (loop 147): DOWN now returns HTTP 503 with the
 * same body (INVEST-HEALTH-DOWN-RETURNS-200-001; deployment probes use
 * /actuator/health/* so they are unaffected); checkKafka evaluates
 * getListenerContainerIds() INSIDE its try (first-call throw/null becomes
 * kafka=DOWN / NOT_CONFIGURED respectively — INVEST-HEALTH-KAFKA-FIRSTCALL-001).
 * Latency values are nondeterministic: pinned as Long &gt;= 0, never exact.
 */
@ExtendWith(MockitoExtension.class)
class HealthControllerTest {

    private DataSource dataSource;
    private Connection connection;
    private Statement statement;
    private ListenerContainerRegistry registry;

    @BeforeEach
    void setUp() {
        dataSource = mock(DataSource.class);
        connection = mock(Connection.class);
        statement = mock(Statement.class);
        registry = mock(ListenerContainerRegistry.class);
    }

    private void stubDbHealthy() throws Exception {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.createStatement()).thenReturn(statement);
    }

    private MessageListenerContainer container(boolean running) {
        MessageListenerContainer container = mock(MessageListenerContainer.class);
        when(container.isRunning()).thenReturn(running);
        return container;
    }

    private void assertLatency(Map<String, Object> details, String key) {
        Object value = details.get(key);
        assertTrue(value instanceof Long, key + " must be Long but was " + value);
        assertTrue((Long) value >= 0, key + " must be >= 0 but was " + value);
    }

    private Map<String, Object> detailsOf(ResponseEntity<Map<String, Object>> r) {
        return (Map<String, Object>) r.getBody().get("details");
    }

    // ---------- all up ----------

    @Test
    void allUpDbOkKafkaNotConfigured200() throws Exception {
        stubDbHealthy();
        HealthController controller = new HealthController(dataSource, null);

        ResponseEntity<Map<String, Object>> r = controller.health();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals("UP", r.getBody().get("status"));
        assertEquals("investment-service", r.getBody().get("service"));
        assertTrue(Instant.parse((String) r.getBody().get("timestamp")) != null);
        Map<String, Object> details = detailsOf(r);
        assertEquals("UP", details.get("database"));
        assertLatency(details, "database.latency_ms");
        assertEquals("NOT_CONFIGURED", details.get("kafka"));
        assertFalse(details.containsKey("kafka.latency_ms"));
        assertFalse(details.containsKey("kafka.listeners"));
        assertFalse(details.containsKey("kafka.error"));
        verify(statement).execute("SELECT 1");
        verify(connection).close();
        verify(statement).close();
    }

    @Test
    void kafkaRunningUpWithListenerCount() throws Exception {
        stubDbHealthy();
        when(registry.getListenerContainerIds()).thenReturn(new java.util.LinkedHashSet<>(java.util.List.of("c1", "c2")));
        MessageListenerContainer c1 = container(true);
        MessageListenerContainer c2 = container(true);
        when(registry.getListenerContainer("c1")).thenReturn(c1);
        when(registry.getListenerContainer("c2")).thenReturn(c2);
        HealthController controller = new HealthController(dataSource, registry);

        ResponseEntity<Map<String, Object>> r = controller.health();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals("UP", r.getBody().get("status"));
        Map<String, Object> details = detailsOf(r);
        assertEquals("UP", details.get("kafka"));
        assertEquals(2, details.get("kafka.listeners"));
        assertLatency(details, "kafka.latency_ms");
        assertFalse(details.containsKey("kafka.error"));
    }

    @Test
    void kafkaEmptyIdsNotConfiguredCountsAsUp() throws Exception {
        stubDbHealthy();
        when(registry.getListenerContainerIds()).thenReturn(java.util.Set.of());
        HealthController controller = new HealthController(dataSource, registry);

        ResponseEntity<Map<String, Object>> r = controller.health();

        assertEquals("UP", r.getBody().get("status"));
        Map<String, Object> details = detailsOf(r);
        assertEquals("NOT_CONFIGURED", details.get("kafka"));
        assertFalse(details.containsKey("kafka.latency_ms"));
    }

    // ---------- kafka down variants (HTTP 503) ----------

    @Test
    void kafkaNotRunningDownReturns503() throws Exception {
        stubDbHealthy();
        when(registry.getListenerContainerIds()).thenReturn(new java.util.LinkedHashSet<>(java.util.List.of("c1", "c2")));
        MessageListenerContainer up = container(true);
        MessageListenerContainer down = container(false);
        when(registry.getListenerContainer("c1")).thenReturn(up);
        when(registry.getListenerContainer("c2")).thenReturn(down);
        HealthController controller = new HealthController(dataSource, registry);

        ResponseEntity<Map<String, Object>> r = controller.health();

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, r.getStatusCode());
        assertEquals("DOWN", r.getBody().get("status"));
        Map<String, Object> details = detailsOf(r);
        assertEquals("DOWN", details.get("kafka"));
        assertEquals("Some Kafka listeners are not running", details.get("kafka.error"));
        assertLatency(details, "kafka.latency_ms");
        assertFalse(details.containsKey("kafka.listeners"));
    }

    @Test
    void kafkaNullContainerTreatedNotRunningDown() throws Exception {
        stubDbHealthy();
        when(registry.getListenerContainerIds()).thenReturn(java.util.Set.of("c1"));
        when(registry.getListenerContainer("c1")).thenReturn(null);
        HealthController controller = new HealthController(dataSource, registry);

        ResponseEntity<Map<String, Object>> r = controller.health();

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, r.getStatusCode());
        assertEquals("DOWN", r.getBody().get("status"));
        assertEquals("Some Kafka listeners are not running", detailsOf(r).get("kafka.error"));
    }

    @Test
    void kafkaInsideTryThrowBecomesDownWithError() throws Exception {
        stubDbHealthy();
        when(registry.getListenerContainerIds()).thenReturn(java.util.Set.of("c1"));
        when(registry.getListenerContainer("c1")).thenThrow(new RuntimeException("boom"));
        HealthController controller = new HealthController(dataSource, registry);

        ResponseEntity<Map<String, Object>> r = controller.health();

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, r.getStatusCode());
        assertEquals("DOWN", r.getBody().get("status"));
        Map<String, Object> details = detailsOf(r);
        assertEquals("DOWN", details.get("kafka"));
        assertEquals("RuntimeException: boom", details.get("kafka.error"));
        assertLatency(details, "kafka.latency_ms");
    }

    @Test
    void kafkaFirstCallThrowBecomesDownBody503() throws Exception {
        stubDbHealthy();
        when(registry.getListenerContainerIds()).thenThrow(new RuntimeException("registry dead"));
        HealthController controller = new HealthController(dataSource, registry);

        // INVEST-HEALTH-KAFKA-FIRSTCALL-001 fixed: first-call evaluation is
        // inside the try — DOWN body + kafka.error, HTTP 503, never a throw.
        ResponseEntity<Map<String, Object>> r = controller.health();

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, r.getStatusCode());
        assertEquals("DOWN", r.getBody().get("status"));
        Map<String, Object> details = detailsOf(r);
        assertEquals("DOWN", details.get("kafka"));
        assertEquals("RuntimeException: registry dead", details.get("kafka.error"));
        assertLatency(details, "kafka.latency_ms");
    }

    @Test
    void kafkaNullIdsNotConfiguredCountsAsUp() throws Exception {
        // Pinned choice: null container-id set = nothing observable (like
        // empty) = NOT_CONFIGURED counts as up, never an NPE escape.
        stubDbHealthy();
        when(registry.getListenerContainerIds()).thenReturn(null);
        HealthController controller = new HealthController(dataSource, registry);

        ResponseEntity<Map<String, Object>> r = controller.health();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals("UP", r.getBody().get("status"));
        assertEquals("NOT_CONFIGURED", detailsOf(r).get("kafka"));
    }

    // ---------- database down variants (HTTP 503) ----------

    @Test
    void dbGetConnectionThrowsDownNoStatementInteraction() throws Exception {
        when(dataSource.getConnection()).thenThrow(new SQLException("db gone"));
        HealthController controller = new HealthController(dataSource, null);

        ResponseEntity<Map<String, Object>> r = controller.health();

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, r.getStatusCode());
        assertEquals("DOWN", r.getBody().get("status"));
        Map<String, Object> details = detailsOf(r);
        assertEquals("DOWN", details.get("database"));
        assertEquals("SQLException: db gone", details.get("database.error"));
        assertLatency(details, "database.latency_ms");
        verifyNoInteractions(connection, statement);
    }

    @Test
    void dbExecuteThrowsDownClosesStillRun() throws Exception {
        stubDbHealthy();
        when(statement.execute("SELECT 1")).thenThrow(new SQLException("syntax"));
        HealthController controller = new HealthController(dataSource, null);

        ResponseEntity<Map<String, Object>> r = controller.health();

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, r.getStatusCode());
        assertEquals("DOWN", r.getBody().get("status"));
        Map<String, Object> details = detailsOf(r);
        assertEquals("DOWN", details.get("database"));
        assertEquals("SQLException: syntax", details.get("database.error"));
        assertLatency(details, "database.latency_ms");
        verify(statement).execute("SELECT 1");
        verify(connection).close();
        verify(statement).close();
    }

    @Test
    void dbDownKafkaUpStillDown() throws Exception {
        when(dataSource.getConnection()).thenThrow(new SQLException("db gone"));
        when(registry.getListenerContainerIds()).thenReturn(java.util.Set.of("c1"));
        MessageListenerContainer upContainer = container(true);
        when(registry.getListenerContainer("c1")).thenReturn(upContainer);
        HealthController controller = new HealthController(dataSource, registry);

        ResponseEntity<Map<String, Object>> r = controller.health();

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, r.getStatusCode());
        assertEquals("DOWN", r.getBody().get("status"));
        Map<String, Object> details = detailsOf(r);
        assertEquals("DOWN", details.get("database"));
        assertEquals("UP", details.get("kafka"));
    }
}
