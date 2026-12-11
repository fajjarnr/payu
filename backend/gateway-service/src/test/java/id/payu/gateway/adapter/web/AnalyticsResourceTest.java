package id.payu.gateway.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.gateway.application.service.PersistentAnalyticsService;
import id.payu.gateway.domain.repository.ApiAnalyticsRepository;
import id.payu.gateway.domain.vo.HttpMethod;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import jakarta.ws.rs.core.Response;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Characterization of AnalyticsResource (/gateway/analytics).
 *
 * <p>Window defaults are bracketed per now() call (never exact boundaries);
 * explicit epoch-milli inputs pass through exactly. Records
 * EndpointMetrics/PartnerMetrics are public members of the public
 * ApiAnalyticsRepository interface — constructed directly, no reflection.
 * Asymmetry pinned: getMetrics null item -> explicit 404, while
 * getPartnerMetrics null item NPEs inside transform and is recovered to the
 * generic 500 by the downstream onFailure.
 */
class AnalyticsResourceTest {

    private AnalyticsResource resource;
    private PersistentAnalyticsService service;

    @BeforeEach
    void setUp() {
        resource = new AnalyticsResource();
        service = mock(PersistentAnalyticsService.class);
        resource.analyticsService = service;
    }

    private ApiAnalyticsRepository.EndpointMetrics endpointMetrics() {
        return new ApiAnalyticsRepository.EndpointMetrics(
                "/api/v1/pay", HttpMethod.POST, 100, 90, 10, 12.5, 3, 40, Map.of(200, 90L, 500, 10L));
    }

    private ApiAnalyticsRepository.PartnerMetrics partnerMetrics() {
        return new ApiAnalyticsRepository.PartnerMetrics(
                "partner-1", 50, 45, 5, 2, 9.5, 2, 30, Map.of(200, 45L));
    }

    // ---------- getMetrics ----------

    @Test
    void getMetricsBlankOrNullPath400AndServiceNeverCalled() {
        Response nullPath = resource.getMetrics(null, "GET", null, null).await().indefinitely();
        assertEquals(400, nullPath.getStatus());
        assertEquals(Map.of("error", "path parameter is required"), nullPath.getEntity());

        Response blank = resource.getMetrics("  ", "GET", null, null).await().indefinitely();
        assertEquals(400, blank.getStatus());
        verify(service, never()).getEndpointMetrics(any(), any(), any(), any());
    }

    @Test
    void getMetricsPresentMapsExactAndDefaultWindowBracketed() {
        Instant before = Instant.now();
        when(service.getEndpointMetrics(eq("/api/v1/pay"), eq("GET"), any(Instant.class), any(Instant.class)))
                .thenReturn(Uni.createFrom().item(endpointMetrics()));

        Response r = resource.getMetrics("/api/v1/pay", "GET", null, null).await().indefinitely();
        Instant after = Instant.now();

        assertEquals(200, r.getStatus());
        assertEquals(Map.of(
                "endpoint", "/api/v1/pay",
                "method", "POST",
                "totalRequests", 100L,
                "successfulRequests", 90L,
                "errorRequests", 10L,
                "avgResponseTime", 12.5,
                "minResponseTime", 3L,
                "maxResponseTime", 40L,
                "statusCodeDistribution", Map.of(200, 90L, 500, 10L)), r.getEntity());
        ArgumentCaptor<Instant> froms = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> tos = ArgumentCaptor.forClass(Instant.class);
        verify(service).getEndpointMetrics(eq("/api/v1/pay"), eq("GET"), froms.capture(), tos.capture());
        assertTrue(!froms.getValue().isBefore(before.minusSeconds(3600).minusMillis(1))
                && !froms.getValue().isAfter(after.minusSeconds(3600).plusMillis(1)), froms.getValue().toString());
        assertTrue(!tos.getValue().isBefore(before) && !tos.getValue().isAfter(after), tos.getValue().toString());
    }

    @Test
    void getMetricsExplicitWindowPassesThroughExactly() {
        when(service.getEndpointMetrics(any(), any(), any(), any()))
                .thenReturn(Uni.createFrom().item(endpointMetrics()));

        resource.getMetrics("/api/v1/pay", "POST", 1_700_000_000_000L, 1_700_003_600_000L)
                .await().indefinitely();

        verify(service).getEndpointMetrics(eq("/api/v1/pay"), eq("POST"),
                eq(Instant.ofEpochMilli(1_700_000_000_000L)), eq(Instant.ofEpochMilli(1_700_003_600_000L)));
    }

    @Test
    void getMetricsNullItem404Exact() {
        when(service.getEndpointMetrics(any(), any(), any(), any()))
                .thenReturn(Uni.createFrom().nullItem());

        Response r = resource.getMetrics("/missing", "GET", null, null).await().indefinitely();

        assertEquals(404, r.getStatus());
        assertEquals(Map.of(
                "error", "METRICS_NOT_FOUND",
                "message", "No metrics found for the specified path"), r.getEntity());
    }

    @Test
    void getMetricsFailure500Exact() {
        when(service.getEndpointMetrics(any(), any(), any(), any()))
                .thenReturn(Uni.createFrom().failure(new RuntimeException("db down")));

        Response r = resource.getMetrics("/api/v1/pay", "GET", null, null).await().indefinitely();

        assertEquals(500, r.getStatus());
        assertEquals(Map.of(
                "error", "ANALYTICS_ERROR",
                "message", "Failed to retrieve metrics"), r.getEntity());
    }

    // ---------- getPartnerMetrics ----------

    @Test
    void getPartnerMetricsPresentMapsExactAndDefaultWindow24hBracketed() {
        Instant before = Instant.now();
        when(service.getPartnerMetrics(eq("partner-1"), any(Instant.class), any(Instant.class)))
                .thenReturn(Uni.createFrom().item(partnerMetrics()));

        Response r = resource.getPartnerMetrics("partner-1", null, null).await().indefinitely();
        Instant after = Instant.now();

        assertEquals(200, r.getStatus());
        assertEquals(Map.of(
                "partnerId", "partner-1",
                "totalRequests", 50L,
                "successfulRequests", 45L,
                "errorRequests", 5L,
                "serverErrors", 2L,
                "avgResponseTime", 9.5,
                "minResponseTime", 2L,
                "maxResponseTime", 30L,
                "statusCodeDistribution", Map.of(200, 45L)), r.getEntity());
        ArgumentCaptor<Instant> froms = ArgumentCaptor.forClass(Instant.class);
        verify(service).getPartnerMetrics(eq("partner-1"), froms.capture(), any(Instant.class));
        assertTrue(!froms.getValue().isBefore(before.minusSeconds(86400).minusMillis(1))
                && !froms.getValue().isAfter(after.minusSeconds(86400).plusMillis(1)), froms.getValue().toString());
    }

    @Test
    void getPartnerMetricsNullItemRecovers500Not404() {
        when(service.getPartnerMetrics(any(), any(), any()))
                .thenReturn(Uni.createFrom().nullItem());

        Response r = resource.getPartnerMetrics("ghost", null, null).await().indefinitely();

        assertEquals(500, r.getStatus());
        assertEquals(Map.of(
                "error", "ANALYTICS_ERROR",
                "message", "Failed to retrieve partner metrics"), r.getEntity());
    }

    @Test
    void getPartnerMetricsFailure500Exact() {
        when(service.getPartnerMetrics(any(), any(), any()))
                .thenReturn(Uni.createFrom().failure(new RuntimeException("db down")));

        Response r = resource.getPartnerMetrics("partner-1", null, null).await().indefinitely();

        assertEquals(500, r.getStatus());
        assertEquals(Map.of(
                "error", "ANALYTICS_ERROR",
                "message", "Failed to retrieve partner metrics"), r.getEntity());
    }

    // ---------- getTopEndpoints / config / health ----------

    @Test
    void getTopEndpointsMapsListAndEpochWindowAndPassesLimit() {
 
        var u1 = new ApiAnalyticsRepository.EndpointUsage("/api/v1/pay", HttpMethod.POST, 1000, 12.5, 0.1);
        var u2 = new ApiAnalyticsRepository.EndpointUsage("/api/v1/auth", HttpMethod.GET, 500, 3.0, 0.0);
        when(service.getTopEndpoints(eq(3), any(Instant.class), any(Instant.class)))
                .thenReturn(Multi.createFrom().items(u1, u2));

        Response r = resource.getTopEndpoints(3, 1_700_000_000_000L, 1_700_003_600_000L).await().indefinitely();

        assertEquals(200, r.getStatus());
        assertEquals(Map.of(
                "endpoints", List.of(u1, u2),
                "from", 1_700_000_000_000L,
                "to", 1_700_003_600_000L), r.getEntity());
        verify(service).getTopEndpoints(3,
                Instant.ofEpochMilli(1_700_000_000_000L), Instant.ofEpochMilli(1_700_003_600_000L));
    }

    @Test
    void getTopEndpointsDefaultWindowIs24hBracketed() {
        Instant before = Instant.now();
        when(service.getTopEndpoints(any(Integer.class), any(Instant.class), any(Instant.class)))
                .thenReturn(Multi.createFrom().empty());

        Response r = resource.getTopEndpoints(10, null, null).await().indefinitely();
        Instant after = Instant.now();

        assertEquals(200, r.getStatus());
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) r.getEntity();
        long from = (Long) body.get("from");
        long to = (Long) body.get("to");
        assertTrue(from >= before.minusSeconds(86400).toEpochMilli() - 1
                && from <= after.minusSeconds(86400).toEpochMilli() + 1, String.valueOf(from));
        assertTrue(to >= before.toEpochMilli() && to <= after.toEpochMilli(), String.valueOf(to));
        assertEquals(List.of(), body.get("endpoints"));
    }

    @Test
    void getTopEndpointsFailure500Exact() {
        when(service.getTopEndpoints(any(Integer.class), any(Instant.class), any(Instant.class)))
                .thenReturn(Multi.createFrom().failure(new RuntimeException("db down")));

        Response r = resource.getTopEndpoints(10, null, null).await().indefinitely();

        assertEquals(500, r.getStatus());
        assertEquals(Map.of(
                "error", "ANALYTICS_ERROR",
                "message", "Failed to retrieve top endpoints"), r.getEntity());
    }

    @Test
    void getConfigMapsRetentionAndBufferSize() {
        when(service.getRetentionConfig()).thenReturn(Map.of("rawDays", 90, "aggDays", 365));
        when(service.getBufferSize()).thenReturn(42L);

        Response r = resource.getConfig();

        assertEquals(200, r.getStatus());
        assertEquals(Map.of(
                "retention", Map.of("rawDays", 90, "aggDays", 365),
                "bufferSize", 42L), r.getEntity());
    }

    @Test
    void healthMapsUpAnalyticsAndBufferSize() {
        when(service.getBufferSize()).thenReturn(7L);

        Response r = resource.health();

        assertEquals(200, r.getStatus());
        assertEquals(Map.of(
                "status", "UP",
                "service", "analytics",
                "bufferSize", 7L), r.getEntity());
    }
}
