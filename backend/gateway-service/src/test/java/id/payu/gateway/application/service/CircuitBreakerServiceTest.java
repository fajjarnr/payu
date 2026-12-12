package id.payu.gateway.application.service;

import id.payu.gateway.config.GatewayConfig;
import id.payu.gateway.domain.State;
import io.smallrye.mutiny.Uni;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@DisplayName("CircuitBreakerService Unit Tests")
class CircuitBreakerServiceTest {

    private CircuitBreakerService service;
    private GatewayConfig config;
    private GatewayConfig.CircuitBreakerConfig cbConfig;

    @BeforeEach
    void setUp() {
        config = Mockito.mock(GatewayConfig.class);
        cbConfig = Mockito.mock(GatewayConfig.CircuitBreakerConfig.class);
        when(config.circuitBreaker()).thenReturn(cbConfig);
        when(cbConfig.enabled()).thenReturn(true);
        when(cbConfig.failureRatio()).thenReturn(0.5);
        when(cbConfig.delay()).thenReturn(Duration.ofSeconds(30));
        when(cbConfig.successThreshold()).thenReturn(3);

        service = new CircuitBreakerService();
        // Inject config via reflection
        try {
            var field = CircuitBreakerService.class.getDeclaredField("config");
            field.setAccessible(true);
            field.set(service, config);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Nested
    @DisplayName("Circuit Breaker States")
    class CircuitBreakerStates {

        @Test
        @DisplayName("should start in CLOSED state")
        void shouldStartClosed() {
            CircuitBreakerService.CircuitBreakerInfo info = service.getCircuitState("test-service");
            assertEquals(State.CLOSED, info.state());
        }

        @Test
        @DisplayName("should allow requests when circuit is CLOSED")
        void shouldAllowRequestsWhenClosed() {
            Response response = service.execute("test-service", () ->
                    Uni.createFrom().item(Response.ok("success").build())
            ).await().atMost(Duration.ofSeconds(5));

            assertEquals(200, response.getStatus());
        }

        @Test
        @DisplayName("should record successes")
        void shouldRecordSuccesses() {
            for (int i = 0; i < 5; i++) {
                service.execute("test-service", () ->
                        Uni.createFrom().item(Response.ok("success").build())
                ).await().atMost(Duration.ofSeconds(5));
            }

            CircuitBreakerService.CircuitBreakerInfo info = service.getCircuitState("test-service");
            assertEquals(5, info.successCount());
            assertEquals(0, info.failureCount());
            assertEquals(State.CLOSED, info.state());
        }

        @Test
        @DisplayName("should record failures from 5xx responses")
        void shouldRecordFailuresFrom5xx() {
            service.execute("test-service", () ->
                    Uni.createFrom().item(Response.status(503).build())
            ).await().atMost(Duration.ofSeconds(5));

            CircuitBreakerService.CircuitBreakerInfo info = service.getCircuitState("test-service");
            assertEquals(1, info.failureCount());
        }

        @Test
        @DisplayName("should open circuit when failure ratio exceeded")
        void shouldOpenWhenFailureRatioExceeded() {
            // Need at least 10 requests (VOLUME_THRESHOLD) with >50% failures
            for (int i = 0; i < 12; i++) {
                service.execute("test-service", () ->
                        Uni.createFrom().item(Response.status(503).entity("error").build())
                ).await().atMost(Duration.ofSeconds(5));
            }

            CircuitBreakerService.CircuitBreakerInfo info = service.getCircuitState("test-service");
            assertEquals(State.OPEN, info.state());
        }

        @Test
        @DisplayName("should fail fast when circuit is OPEN")
        void shouldFailFastWhenOpen() {
            for (int i = 0; i < 12; i++) {
                service.execute("test-service", () ->
                        Uni.createFrom().item(Response.status(503).entity("error").build())
                ).await().atMost(Duration.ofSeconds(5));
            }

            // Next request should fail fast with 503 without calling the action
            Response response = service.execute("test-service", () ->
                    Uni.createFrom().item(Response.ok("should not reach here").build())
            ).await().atMost(Duration.ofSeconds(5));

            assertEquals(503, response.getStatus());
            // CIRCUITBREAKER-JSON-ESCAPE-001 fixed: structured Map entity
            // (LinkedHashMap keeps wire key order error,message,status,retryAfterSeconds).
            Map<String, Object> expected = new LinkedHashMap<>();
            expected.put("error", "CIRCUIT_OPEN");
            expected.put("message", "Service test-service is temporarily unavailable. Retry after "
                    + expectedRetryAfter(response) + " seconds.");
            expected.put("status", 503);
            expected.put("retryAfterSeconds", expectedRetryAfter(response));
            assertEquals(expected, response.getEntity());
            // Map.equals is order-insensitive; pin insertion order explicitly
            // (LinkedHashMap) so wire key order cannot silently regress.
            assertEquals(java.util.List.of("error", "message", "status", "retryAfterSeconds"),
                    java.util.List.copyOf(((Map<?, ?>) response.getEntity()).keySet()));
            assertEquals(jakarta.ws.rs.core.MediaType.APPLICATION_JSON_TYPE, response.getMediaType());
        }

        private static long expectedRetryAfter(Response response) {
            return Long.parseLong(response.getHeaderString("Retry-After"));
        }

        @Test
        @DisplayName("should include Retry-After header when circuit is OPEN")
        void shouldIncludeRetryAfterHeaderWhenOpen() {
            for (int i = 0; i < 12; i++) {
                service.execute("test-service", () ->
                        Uni.createFrom().item(Response.status(503).entity("error").build())
                ).await().atMost(Duration.ofSeconds(5));
            }

            Response response = service.execute("test-service", () ->
                    Uni.createFrom().item(Response.ok("should not reach here").build())
            ).await().atMost(Duration.ofSeconds(5));

            assertEquals(503, response.getStatus());
            assertNotNull(response.getHeaderString("Retry-After"), "Should have Retry-After header");
            int retryAfter = Integer.parseInt(response.getHeaderString("Retry-After"));
            assertTrue(retryAfter > 0, "Retry-After should be positive");
            assertTrue(retryAfter <= 30, "Retry-After should not exceed delay duration");

            // Structured body carries retryAfterSeconds as Long (getRetryAfterSeconds is long).
            Map<?, ?> body = (Map<?, ?>) response.getEntity();
            assertEquals("CIRCUIT_OPEN", body.get("error"));
            assertEquals((long) retryAfter, body.get("retryAfterSeconds"));
        }

        @Test
        @DisplayName("failure recovery entity is structured and breakout-safe")
        void failureRecoveryEntityIsStructuredAndBreakoutSafe() {
            String nasty = "boom \"quoted\" \\ tab\tsepctl";
            Response response = service.execute("test-service", () ->
                    Uni.createFrom().failure(new RuntimeException(nasty))
            ).await().atMost(Duration.ofSeconds(5));

            assertEquals(503, response.getStatus());
            Map<?, ?> entity = (Map<?, ?>) response.getEntity();
            assertEquals("SERVICE_UNAVAILABLE", entity.get("error"));
            // Raw message survives verbatim in the Map; Jackson escapes on the wire.
            assertEquals(nasty, entity.get("message"));
            assertEquals(503, entity.get("status"));
        }

        @Test
        @DisplayName("failure recovery null message keeps Unknown error string")
        void failureRecoveryNullMessageKeepsUnknownError() {
            Response response = service.execute("test-service", () ->
                    Uni.createFrom().failure(new RuntimeException())
            ).await().atMost(Duration.ofSeconds(5));

            assertEquals(503, response.getStatus());
            Map<?, ?> entity = (Map<?, ?>) response.getEntity();
            assertEquals("Unknown error", entity.get("message"));
        }

        @Test
        @DisplayName("open branch with quoted service name stays structured")
        void openBranchQuotedServiceNameStaysStructured() {
            String evilName = "svc\"evil\t";
            for (int i = 0; i < 12; i++) {
                service.execute(evilName, () ->
                        Uni.createFrom().item(Response.status(503).entity("error").build())
                ).await().atMost(Duration.ofSeconds(5));
            }

            Response response = service.execute(evilName, () ->
                    Uni.createFrom().item(Response.ok("should not reach here").build())
            ).await().atMost(Duration.ofSeconds(5));

            assertEquals(503, response.getStatus());
            Map<?, ?> entity = (Map<?, ?>) response.getEntity();
            assertEquals("CIRCUIT_OPEN", entity.get("error"));
            assertTrue(String.valueOf(entity.get("message")).contains(evilName),
                    "message must carry the raw service name: " + entity.get("message"));
        }

        @Test
        @DisplayName("should handle exceptions and record as failures")
        void shouldHandleExceptionsAsFailures() {
            Response response = service.execute("test-service", () ->
                    Uni.createFrom().failure(new RuntimeException("Connection refused"))
            ).await().atMost(Duration.ofSeconds(5));

            assertEquals(503, response.getStatus());
            CircuitBreakerService.CircuitBreakerInfo info = service.getCircuitState("test-service");
            assertEquals(1, info.failureCount());
        }

        @Test
        @DisplayName("should not open circuit below volume threshold")
        void shouldNotOpenBelowVolumeThreshold() {
            // Send fewer than 10 requests (volume threshold), all failures
            for (int i = 0; i < 5; i++) {
                service.execute("test-service", () ->
                        Uni.createFrom().item(Response.status(500).entity("error").build())
                ).await().atMost(Duration.ofSeconds(5));
            }

            CircuitBreakerService.CircuitBreakerInfo info = service.getCircuitState("test-service");
            assertEquals(State.CLOSED, info.state(),
                    "Circuit should remain CLOSED below volume threshold");
        }
    }

    @Nested
    @DisplayName("Circuit Breaker Disabled")
    class CircuitBreakerDisabled {

        @Test
        @DisplayName("should pass through when disabled")
        void shouldPassThroughWhenDisabled() {
            when(cbConfig.enabled()).thenReturn(false);

            Response response = service.execute("test-service", () ->
                    Uni.createFrom().item(Response.ok("direct").build())
            ).await().atMost(Duration.ofSeconds(5));

            assertEquals(200, response.getStatus());
        }
    }

    @Nested
    @DisplayName("Circuit State Inspection")
    class CircuitStateInspection {

        @Test
        @DisplayName("should return empty map initially")
        void shouldReturnEmptyMapInitially() {
            assertTrue(service.getCircuitStates().isEmpty());
        }

        @Test
        @DisplayName("should track multiple services independently")
        void shouldTrackMultipleServicesIndependently() {
            service.execute("service-a", () ->
                    Uni.createFrom().item(Response.ok().build())
            ).await().atMost(Duration.ofSeconds(5));

            service.execute("service-b", () ->
                    Uni.createFrom().item(Response.status(500).build())
            ).await().atMost(Duration.ofSeconds(5));

            var states = service.getCircuitStates();
            assertEquals(2, states.size());
            assertEquals(1, states.get("service-a").successCount());
            assertEquals(1, states.get("service-b").failureCount());
        }

        @Test
        @DisplayName("should reset circuit breaker")
        void shouldResetCircuitBreaker() {
            service.execute("test-service", () ->
                    Uni.createFrom().item(Response.status(500).build())
            ).await().atMost(Duration.ofSeconds(5));

            service.reset("test-service");

            CircuitBreakerService.CircuitBreakerInfo info = service.getCircuitState("test-service");
            assertEquals(State.CLOSED, info.state());
            assertEquals(0, info.failureCount());
        }

        @Test
        @DisplayName("should include openedAt and retryAfterSeconds in info when OPEN")
        void shouldIncludeOpenedAtAndRetryAfterInInfo() {
            for (int i = 0; i < 12; i++) {
                service.execute("test-service", () ->
                        Uni.createFrom().item(Response.status(503).entity("error").build())
                ).await().atMost(Duration.ofSeconds(5));
            }

            CircuitBreakerService.CircuitBreakerInfo info = service.getCircuitState("test-service");
            assertEquals(State.OPEN, info.state());
            assertNotNull(info.openedAt(), "openedAt should be set when OPEN");
            assertTrue(info.retryAfterSeconds() > 0, "retryAfterSeconds should be positive when OPEN");
            assertTrue(info.retryAfterSeconds() <= 30, "retryAfterSeconds should not exceed delay");
        }

        @Test
        @DisplayName("should have zero retryAfterSeconds when CLOSED")
        void shouldHaveZeroRetryAfterWhenClosed() {
            service.execute("test-service", () ->
                    Uni.createFrom().item(Response.ok().build())
            ).await().atMost(Duration.ofSeconds(5));

            CircuitBreakerService.CircuitBreakerInfo info = service.getCircuitState("test-service");
            assertEquals(State.CLOSED, info.state());
            assertEquals(0, info.retryAfterSeconds());
            assertNull(info.openedAt());
        }
    }
}
