package id.payu.cache.service;

import id.payu.cache.properties.CacheProperties;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Characterization of {@link LocalCacheService} (loop 56), fence-guarded
 * against flakes: no sleep-based TTL expiry assertions, no exact
 * Caffeine counters (buffered snapshots), no exact size() after mutation,
 * no 30s-cooldown recovery test (needs clock injection — separate loop).
 */
class LocalCacheServiceTest {

    private static final AtomicInteger PREFIX_SEQ = new AtomicInteger();

    private CacheProperties enabledProps() {
        CacheProperties properties = new CacheProperties();
        properties.getLocalCache().setEnabled(true);
        properties.getMetrics().setPrefix("localcachetest" + PREFIX_SEQ.incrementAndGet());
        return properties;
    }

    private CacheProperties disabledProps() {
        CacheProperties properties = enabledProps();
        properties.getLocalCache().setEnabled(false);
        return properties;
    }

    @Test
    void putGetRoundtripOverwriteEvictClear() {
        LocalCacheService cache = new LocalCacheService(enabledProps());

        cache.put("k1", "v1");
        assertThat(cache.get("k1", String.class)).isEqualTo("v1");

        cache.put("k1", "v2");
        assertThat(cache.get("k1", String.class)).isEqualTo("v2");

        cache.evict("k1");
        assertThat(cache.get("k1", String.class)).isNull();

        cache.put("k2", "v2");
        cache.clear();
        assertThat(cache.get("k2", String.class)).isNull();
    }

    @Test
    void missAndWrongTypeAndNullValueReturnNull() {
        LocalCacheService cache = new LocalCacheService(enabledProps());

        assertThat(cache.get("absent", String.class)).isNull();

        cache.put("typed", "text");
        assertThat(cache.get("typed", Integer.class)).isNull();

        // Caffeine rejects null values; service swallows and stores nothing (pinned actual)
        cache.put("nullval", null);
        assertThat(cache.get("nullval", String.class)).isNull();
    }

    @Test
    void customTtlPutIsReadableImmediately() {
        LocalCacheService cache = new LocalCacheService(enabledProps());

        cache.put("ttl-key", "v", Duration.ofMinutes(5));

        assertThat(cache.get("ttl-key", String.class)).isEqualTo("v");
    }

    @Test
    void disabledInstanceIsNoOp() {
        LocalCacheService cache = new LocalCacheService(disabledProps());

        assertThat(cache.isEnabled()).isFalse();
        cache.put("k", "v");
        assertThat(cache.get("k", String.class)).isNull();
        assertThat(cache.size()).isZero();
        assertThat(cache.getStats()).isNull();
        assertThat(cache.getHealth()).isEqualTo(new LocalCacheService.CacheHealth(false, 0, 0.0, 0L));
    }

    @Test
    void statsDisabledInstanceReportsZeroHitRateAndEvictions() {
        CacheProperties properties = enabledProps();
        properties.getLocalCache().setRecordStats(false);
        LocalCacheService cache = new LocalCacheService(properties);

        cache.put("k", "v");
        assertThat(cache.get("k", String.class)).isEqualTo("v");

        assertThat(cache.getStats()).isNull();
        LocalCacheService.CacheHealth health = cache.getHealth();
        assertThat(health.enabled()).isTrue();
        assertThat(health.hitRate()).isEqualTo(0.0);
        assertThat(health.evictionCount()).isZero();
    }

    @Test
    void enabledHealthShapeAndStatsPresence() {
        LocalCacheService cache = new LocalCacheService(enabledProps());
        cache.put("k", "v");
        cache.get("k", String.class);

        assertThat(cache.isEnabled()).isTrue();
        assertThat(cache.getStats()).isNotNull();
        LocalCacheService.CacheHealth health = cache.getHealth();
        assertThat(health.enabled()).isTrue();
        assertThat(health.hitRate()).isBetween(0.0, 1.0);
    }

    @Test
    void redisAvailabilityTransitions() {
        LocalCacheService cache = new LocalCacheService(enabledProps());

        assertThat(cache.isRedisAvailable()).isTrue();
        cache.markRedisUnavailable();
        assertThat(cache.isRedisAvailable()).isFalse();
        cache.markRedisAvailable();
        assertThat(cache.isRedisAvailable()).isTrue();
    }
}
