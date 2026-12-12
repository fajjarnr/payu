package id.payu.gateway.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import id.payu.gateway.config.GatewayConfig;
import id.payu.gateway.adapter.cache.HotRodCacheClient;
import io.quarkus.logging.Log;
import io.quarkus.scheduler.Scheduled;
import io.smallrye.mutiny.Uni;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Service to track API usage analytics.
 * Tracks request counts, response times, error rates, and other metrics.
 */
@ApplicationScoped
public class ApiAnalyticsService {

    private final Map<String, ApiMetrics> metricsBuffer = new ConcurrentHashMap<>();
    private final AtomicLong bufferSize = new AtomicLong(0);

    @Inject
    GatewayConfig config;

    @Inject
    HotRodCacheClient cache;

    @Inject
    ObjectMapper objectMapper;

    private boolean enabled;

    @PostConstruct
    void init() {
        this.enabled = config.analytics().enabled();
        Log.infof("API Analytics service initialized (enabled: %s)", enabled);
    }

    /**
     * Record a request for analytics.
     */
    public void recordRequest(String path, String method, int statusCode, long duration) {
        if (!enabled) {
            return;
        }

        String key = buildMetricsKey(path, method, statusCode);

        metricsBuffer.compute(key, (k, metrics) -> {
            if (metrics == null) {
                return new ApiMetrics(path, method, statusCode, duration);
            } else {
                metrics.record(duration, statusCode);
                return metrics;
            }
        });

        // bufferSize counts record CALLS (flush trigger), not distinct keys —
        // deliberate under the endpoint-aggregation decision (see buildMetricsKey).
        long currentSize = bufferSize.incrementAndGet();

        if (currentSize >= config.analytics().batchSize()) {
            flushMetrics();
        }
    }

    /**
     * Get metrics for a specific endpoint.
     */
    public Uni<Map<String, Object>> getMetrics(String path, String method) {
        String key = buildMetricsKey(path, method, 0);
        ApiMetrics metrics = metricsBuffer.get(key);

        if (metrics != null) {
            return Uni.createFrom().item(metrics.toMap());
        }

        String today = LocalDateTime.now().format(DateTimeFormatter.ISO_DATE);
        String cacheKey = "analytics:" + today + ":" + key;

        return cache.get(cacheKey)
            .flatMap(value -> {
                if (value != null) {
                    return Uni.createFrom().item(() -> {
                            Map<?, ?> parsed = parseMetricsJson(value);
                            @SuppressWarnings("unchecked")
                            Map<String, Object> result = (Map<String, Object>) parsed;
                            return result;
                        });
                }
                return Uni.createFrom().item(Map.<String, Object>of());
            })
            .onFailure().recoverWithItem(Map.<String, Object>of());
    }

    /**
     * Scheduled flush of metrics to Redis.
     */
    @Scheduled(every = "{gateway.analytics.flush-interval}", delayed = "1m")
    void flushMetrics() {
        if (!enabled || metricsBuffer.isEmpty()) {
            return;
        }

        try {
            String today = LocalDateTime.now().format(DateTimeFormatter.ISO_DATE);

            metricsBuffer.forEach((key, metrics) -> {
                String cacheKey = "analytics:" + today + ":" + key;
                String metricsJson = toJson(metrics);

                cache.put(cacheKey, metricsJson, java.time.Duration.ofDays(config.analytics().retentionDays()))
                    .subscribe()
                    .with(unused -> {}, failure -> Log.warnf(failure, "Failed to store metrics for %s", key));
            });

            long flushedSize = bufferSize.getAndSet(0);
            metricsBuffer.clear();

            Log.debugf("Flushed %d metrics to Data Grid", flushedSize);

        } catch (Exception e) {
            Log.errorf(e, "Failed to flush metrics to Data Grid");
        }
    }

    /**
     * ANALYTICS-STATUS-IGNORED-KEY-001 — DECISION (option B, loop 147): keys are
     * method:path BY DESIGN. getMetrics(path, method) has no status dimension,
     * so buckets aggregate per endpoint; the per-status signal lives in
     * errorCount/errorRate maintained by ApiMetrics.record. The statusCode
     * parameter is intentionally unused (kept for call-site symmetry).
     */
    private String buildMetricsKey(String path, String method, int statusCode) {
        return method + ":" + path;
    }

    private String toJson(ApiMetrics metrics) {
        // ANALYTICS-JSON-LOCALE-001: Locale.ROOT pins dot-decimal numbers;
        // the default locale would emit invalid JSON under comma locales.
        return String.format(java.util.Locale.ROOT,
            "{\"path\":\"%s\",\"method\":\"%s\",\"count\":%d,\"totalTime\":%d,\"minTime\":%d,\"maxTime\":%d,\"avgTime\":%.2f,\"errorCount\":%d}",
            metrics.path, metrics.method, metrics.count, metrics.totalTime,
            metrics.minTime, metrics.maxTime, metrics.getAverageTime(), metrics.errorCount
        );
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseMetricsJson(String json) {
        // Real parse (loop 147): numeric values arrive as Integer/Double per
        // Jackson defaults. Unparseable payloads (e.g. pre-fix comma-decimal
        // flushes) fall back to the raw wrapper instead of failing the read.
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception e) {
            return Map.of("raw", json);
        }
    }

    /**
     * Inner class to hold metrics for a specific endpoint.
     */
    public static class ApiMetrics {
        private final String path;
        private final String method;
        private final int statusCode;
        private long count = 1;
        private long totalTime;
        private long minTime = Long.MAX_VALUE;
        private long maxTime = 0;
        private long errorCount = 0;
        private final Instant firstSeen = Instant.now();
        private Instant lastSeen = Instant.now();

        public ApiMetrics(String path, String method, int statusCode, long duration) {
            this.path = path;
            this.method = method;
            this.statusCode = statusCode;
            this.totalTime = duration;
            this.minTime = duration;
            this.maxTime = duration;
            this.errorCount = (statusCode >= 400) ? 1 : 0;
        }

        /**
         * ANALYTICS-ERRORCOUNT-FROZEN-001 fixed: every recorded response with
         * status >= 400 increments errorCount (previously frozen at the
         * first-seen status from construction).
         */
        public void record(long duration, int statusCode) {
            count++;
            totalTime += duration;
            minTime = Math.min(minTime, duration);
            maxTime = Math.max(maxTime, duration);
            if (statusCode >= 400) {
                errorCount++;
            }
            lastSeen = Instant.now();
        }

        public double getAverageTime() {
            return count > 0 ? (double) totalTime / count : 0;
        }

        public double getErrorRate() {
            return count > 0 ? (double) errorCount / count * 100 : 0;
        }

        public Map<String, Object> toMap() {
            return Map.of(
                "path", path,
                "method", method,
                "count", count,
                "totalTime", totalTime,
                "minTime", minTime,
                "maxTime", maxTime,
                "averageTime", getAverageTime(),
                "errorRate", getErrorRate(),
                "firstSeen", firstSeen.toString(),
                "lastSeen", lastSeen.toString()
            );
        }
    }
}
