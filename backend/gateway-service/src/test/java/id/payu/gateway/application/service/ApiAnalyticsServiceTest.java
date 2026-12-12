package id.payu.gateway.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.gateway.adapter.cache.HotRodCacheClient;
import id.payu.gateway.config.GatewayConfig;
import io.smallrye.mutiny.Uni;
import java.lang.reflect.Field;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Characterization of ApiAnalyticsService (in-memory metrics buffer → cache flush).
 *
 * <p>Fixed (gate loop 94 pins, loop 147 fixes):
 * <ul>
 *   <li>ANALYTICS-ERRORCOUNT-FROZEN-001: record(duration, statusCode) now
 *       increments errorCount for >=400 on every call.</li>
 *   <li>ANALYTICS-STATUS-IGNORED-KEY-001: DECISION option B — buildMetricsKey
 *       intentionally aggregates per method:path (endpoint-level contract of
 *       getMetrics); the status dimension lives in errorCount/errorRate.
 *       bufferSize counts record calls (flush trigger), not distinct keys —
 *       both semantics documented in production javadoc.</li>
 *   <li>ANALYTICS-JSON-LOCALE-001: toJson uses Locale.ROOT (dot decimal);
 *       parseMetricsJson is a real Jackson parse with raw-map fallback.</li>
 * </ul>
 *
 * <p>Stub discipline: cache.put is stubbed to a sync voidItem Uni in setUp
 * (an unstubbed put returns null → NPE swallowed by flush's catch leaves the
 * buffer intact); batchSize/enabled/retentionDays are stubbed explicitly per
 * service instance; init() is invoked manually after field injection.
 */
class ApiAnalyticsServiceTest {

    private HotRodCacheClient cache;
    private GatewayConfig config;
    private GatewayConfig.AnalyticsConfig analytics;

    private ApiAnalyticsService newService(boolean enabled, int batchSize, int retentionDays) throws Exception {
        analytics = mock(GatewayConfig.AnalyticsConfig.class);
        when(analytics.enabled()).thenReturn(enabled);
        when(analytics.batchSize()).thenReturn(batchSize);
        when(analytics.retentionDays()).thenReturn(retentionDays);
        config = mock(GatewayConfig.class);
        when(config.analytics()).thenReturn(analytics);

        ApiAnalyticsService service = new ApiAnalyticsService();
        inject(service, "config", config);
        inject(service, "cache", cache);
        inject(service, "objectMapper", new com.fasterxml.jackson.databind.ObjectMapper());
        service.init();
        return service;
    }

    private static void inject(Object target, String field, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(field);
        f.setAccessible(true);
        f.set(target, value);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, ApiAnalyticsService.ApiMetrics> buffer(ApiAnalyticsService service) throws Exception {
        Field f = ApiAnalyticsService.class.getDeclaredField("metricsBuffer");
        f.setAccessible(true);
        return (Map<String, ApiAnalyticsService.ApiMetrics>) f.get(service);
    }

    @BeforeEach
    void setUp() {
        cache = mock(HotRodCacheClient.class);
        when(cache.put(anyString(), anyString(), any(Duration.class)))
                .thenReturn(Uni.createFrom().voidItem());
        when(cache.get(anyString())).thenReturn(Uni.createFrom().nullItem());
    }

    // ---------- ApiMetrics direct ----------

    @Test
    void metricsConstructorOkStatusZeroErrors() {
        ApiAnalyticsService.ApiMetrics m = new ApiAnalyticsService.ApiMetrics("/x", "GET", 200, 120);
        Map<String, Object> map = m.toMap();
        assertEquals("/x", map.get("path"));
        assertEquals("GET", map.get("method"));
        assertEquals(1L, map.get("count"));
        assertEquals(120L, map.get("totalTime"));
        assertEquals(120L, map.get("minTime"));
        assertEquals(120L, map.get("maxTime"));
        assertEquals(120.0, (Double) map.get("averageTime"), 0.0001);
        assertEquals(0.0, (Double) map.get("errorRate"), 0.0001);
    }

    @Test
    void metricsConstructorErrorStatusAndBoundary399() {
        ApiAnalyticsService.ApiMetrics err = new ApiAnalyticsService.ApiMetrics("/x", "GET", 400, 50);
        assertEquals(100.0, (Double) err.toMap().get("errorRate"), 0.0001);
        ApiAnalyticsService.ApiMetrics almost = new ApiAnalyticsService.ApiMetrics("/x", "GET", 399, 50);
        assertEquals(0.0, (Double) almost.toMap().get("errorRate"), 0.0001);
    }

    @Test
    void metricsRecordUpdatesCountTotalMinMaxAndAverage() {
        ApiAnalyticsService.ApiMetrics m = new ApiAnalyticsService.ApiMetrics("/x", "GET", 200, 100);
        m.record(300, 200);
        m.record(50, 200);
        Map<String, Object> map = m.toMap();
        assertEquals(3L, map.get("count"));
        assertEquals(450L, map.get("totalTime"));
        assertEquals(50L, map.get("minTime"));
        assertEquals(300L, map.get("maxTime"));
        assertEquals(150.0, (Double) map.get("averageTime"), 0.0001);
        assertTrue(!InstantParse(map.get("lastSeen").toString()).isBefore(InstantParse(map.get("firstSeen").toString())));
        assertEquals(10, map.size());
    }

    private static java.time.Instant InstantParse(String s) {
        return java.time.Instant.parse(s);
    }

    @Test
    void metricsErrorCountTracksStatusesFirstOkThenErrors() {
        ApiAnalyticsService.ApiMetrics m = new ApiAnalyticsService.ApiMetrics("/x", "GET", 200, 10);
        m.record(10, 500);
        m.record(10, 503);
        m.record(10, 404);
        // errorCount now updates per record: 3 errors / 4 total = 75%.
        assertEquals(75.0, (Double) m.toMap().get("errorRate"), 0.0001);
        assertEquals(4L, m.toMap().get("count"));
    }

    @Test
    void metricsErrorCountTracksStatusesFirstErrorThenOk() {
        ApiAnalyticsService.ApiMetrics m = new ApiAnalyticsService.ApiMetrics("/x", "GET", 500, 10);
        m.record(10, 200);
        m.record(10, 200);
        m.record(10, 200);
        // Only the constructor-seeded first error counts: 1/4 = 25%.
        assertEquals(25.0, (Double) m.toMap().get("errorRate"), 0.0001);
    }

    // ---------- recordRequest / getMetrics ----------

    @Test
    void recordRequestDisabledIsNoOp() throws Exception {
        ApiAnalyticsService service = newService(false, 100, 90);

        service.recordRequest("/x", "GET", 200, 100);

        assertTrue(buffer(service).isEmpty());
        verify(cache, never()).put(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void recordRequestMergesStatusesIntoOneBucket() throws Exception {
        ApiAnalyticsService service = newService(true, 100, 90);

        service.recordRequest("/x", "GET", 200, 100);
        service.recordRequest("/x", "GET", 500, 300);

        Map<String, Object> metrics = service.getMetrics("/x", "GET").await().indefinitely();
        assertEquals(2L, metrics.get("count"));
        assertEquals(400L, metrics.get("totalTime"));
        // Option-B aggregation: one bucket; the 500 now counts in errorRate.
        assertEquals(50.0, (Double) metrics.get("errorRate"), 0.0001);
        assertEquals(1, buffer(service).size());
    }

    @Test
    void recordRequestDistinctMethodsAreDistinctBuckets() throws Exception {
        ApiAnalyticsService service = newService(true, 100, 90);

        service.recordRequest("/x", "GET", 200, 100);
        service.recordRequest("/x", "POST", 201, 200);

        assertEquals(2, buffer(service).size());
        assertEquals(1L, service.getMetrics("/x", "GET").await().indefinitely().get("count"));
        assertEquals(200L, service.getMetrics("/x", "POST").await().indefinitely().get("totalTime"));
    }

    @Test
    void getMetricsBufferHitNeverTouchesCache() throws Exception {
        ApiAnalyticsService service = newService(true, 100, 90);
        service.recordRequest("/x", "GET", 200, 100);

        Map<String, Object> metrics = service.getMetrics("/x", "GET").await().indefinitely();

        assertEquals(1L, metrics.get("count"));
        verify(cache, never()).get(anyString());
    }

    @Test
    void getMetricsCacheHitReturnsParsedJsonMap() throws Exception {
        ApiAnalyticsService service = newService(true, 100, 90);
        when(cache.get(anyString())).thenReturn(Uni.createFrom().item("{\"count\":7,\"avgTime\":12.50}"));

        Map<String, Object> result = service.getMetrics("/missing", "GET").await().indefinitely();

        // Real Jackson parse: count arrives as Integer, avgTime as Double.
        assertEquals(7, result.get("count"));
        assertEquals(12.5, (Double) result.get("avgTime"), 0.0001);
        assertFalse(result.containsKey("raw"));
        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        verify(cache).get(keyCaptor.capture());
        String key = keyCaptor.getValue();
        LocalDate today = LocalDate.now();
        assertTrue(key.startsWith("analytics:") && key.endsWith(":GET:/missing"), key);
        assertTrue(key.contains(":" + today + ":") || key.contains(":" + today.minusDays(1) + ":")
                || key.contains(":" + today.plusDays(1) + ":"), key);
    }

    @Test
    void getMetricsCacheMissAndFailureBothReturnEmpty() throws Exception {
        ApiAnalyticsService service = newService(true, 100, 90);
        when(cache.get(anyString())).thenReturn(Uni.createFrom().nullItem());
        assertTrue(service.getMetrics("/none", "GET").await().indefinitely().isEmpty());

        when(cache.get(anyString())).thenReturn(Uni.createFrom().failure(new RuntimeException("down")));
        assertTrue(service.getMetrics("/none", "GET").await().indefinitely().isEmpty());
    }

    // ---------- flush ----------

    @Test
    void recordRequestAtBatchSizeFlushesAndResetsCounting() throws Exception {
        ApiAnalyticsService service = newService(true, 2, 30);

        service.recordRequest("/x", "GET", 200, 100);
        verify(cache, never()).put(anyString(), anyString(), any(Duration.class));

        // Second call (same key) reaches batchSize=2 → flush: bufferSize counts calls.
        service.recordRequest("/x", "GET", 200, 100);
        verify(cache, times(1)).put(anyString(), anyString(), any(Duration.class));
        assertTrue(buffer(service).isEmpty());

        // Behavioral recount proof of bufferSize reset: 1st new record does not
        // flush, 2nd does.
        service.recordRequest("/x", "GET", 200, 100);
        verify(cache, times(1)).put(anyString(), anyString(), any(Duration.class));
        service.recordRequest("/x", "GET", 200, 100);
        verify(cache, times(2)).put(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void flushMetricsEmptyBufferDoesNothing() throws Exception {
        ApiAnalyticsService service = newService(true, 100, 90);

        service.flushMetrics();

        verify(cache, never()).put(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void flushMetricsDisabledRetainsSeededBuffer() throws Exception {
        ApiAnalyticsService service = newService(false, 100, 90);
        buffer(service).put("GET:/x", new ApiAnalyticsService.ApiMetrics("/x", "GET", 200, 100));

        service.flushMetrics();

        verify(cache, never()).put(anyString(), anyString(), any(Duration.class));
        // Buffer retained (not cleared) — still served from memory.
        assertEquals(1L, service.getMetrics("/x", "GET").await().indefinitely().get("count"));
    }

    @Test
    void flushMetricsWritesJsonFragmentsWithRetentionTtl() throws Exception {
        java.util.Locale originalLocale = java.util.Locale.getDefault();
        ApiAnalyticsService service;
        String key;
        String json;
        Duration ttl;
        try {
            // ANALYTICS-JSON-LOCALE-001: comma-decimal default locale must not
            // leak into JSON numbers (Locale.ROOT in toJson). Restore in finally.
            java.util.Locale.setDefault(java.util.Locale.GERMANY);
            service = newService(true, 100, 30);
            service.recordRequest("/x", "GET", 200, 100);
            service.recordRequest("/x", "GET", 200, 200);
            service.flushMetrics();

            ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<String> jsons = ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<Duration> ttls = ArgumentCaptor.forClass(Duration.class);
            verify(cache).put(keys.capture(), jsons.capture(), ttls.capture());
            key = keys.getValue();
            json = jsons.getValue();
            ttl = ttls.getValue();
        } finally {
            java.util.Locale.setDefault(originalLocale);
        }
        LocalDate today = LocalDate.now();
        assertTrue(key.startsWith("analytics:") && key.endsWith(":GET:/x"), key);
        assertTrue(key.contains(":" + today + ":") || key.contains(":" + today.minusDays(1) + ":")
                || key.contains(":" + today.plusDays(1) + ":"), key);
        assertEquals(Duration.ofDays(30), ttl);
        assertTrue(json.contains("\"path\":\"/x\""), json);
        assertTrue(json.contains("\"method\":\"GET\""), json);
        assertTrue(json.contains("\"count\":2"), json);
        assertTrue(json.contains("\"totalTime\":300"), json);
        assertTrue(json.contains("\"minTime\":100"), json);
        assertTrue(json.contains("\"maxTime\":200"), json);
        assertTrue(json.contains("\"errorCount\":0"), json);
        // Dot decimal even under German default locale.
        assertTrue(json.contains("\"avgTime\":150.00"), json);
        // Exactly the 8 toJson keys — no errorRate/firstSeen/lastSeen (contrast toMap).
        assertFalse(json.contains("errorRate"), json);
        assertFalse(json.contains("firstSeen"), json);
        assertFalse(json.contains("lastSeen"), json);
        assertTrue(buffer(service).isEmpty());
    }

    @Test
    void flushMetricsPutFailureSwallowedAndBufferStillCleared() throws Exception {
        ApiAnalyticsService service = newService(true, 100, 90);
        when(cache.put(anyString(), anyString(), any(Duration.class)))
                .thenReturn(Uni.createFrom().failure(new RuntimeException("down")));
        service.recordRequest("/x", "GET", 200, 100);

        service.flushMetrics();

        assertTrue(buffer(service).isEmpty());
        // Cleared → next getMetrics falls through to cache (stubbed null → empty).
        assertTrue(service.getMetrics("/x", "GET").await().indefinitely().isEmpty());
    }
}
