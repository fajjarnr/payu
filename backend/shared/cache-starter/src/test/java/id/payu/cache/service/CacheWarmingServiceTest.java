package id.payu.cache.service;

import id.payu.cache.properties.CacheProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.event.ApplicationReadyEvent;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;

/**
 * Characterization of {@link CacheWarmingService} (loop 58) via a
 * subclass spy on the protected warmCacheKey hook (default impl is a
 * no-op debug log) and a capturing executor. startupDelay is ZERO in
 * every fixture — the delay sleep runs even on the async path once the
 * captured task executes. Metrics counters are JVM-global: not asserted.
 */
class CacheWarmingServiceTest {

    private static class SpyWarmingService extends CacheWarmingService {
        final List<String> warmed = new ArrayList<>();
        final Set<String> failingKeys;

        SpyWarmingService(CacheProperties properties, Executor executor, Set<String> failingKeys) {
            super(mock(CacheService.class), properties, executor);
            this.failingKeys = failingKeys;
        }

        @Override
        protected void warmCacheKey(String cacheName, String key) {
            if (failingKeys.contains(key)) {
                throw new RuntimeException("warm failed for " + key);
            }
            warmed.add(cacheName + ":" + key);
        }
    }

    private CacheProperties props(boolean enabled, boolean async) {
        CacheProperties properties = new CacheProperties();
        CacheProperties.CacheWarming warming = properties.getCacheWarming();
        warming.setEnabled(enabled);
        warming.setAsync(async);
        warming.setStartupDelay(Duration.ZERO);

        CacheProperties.CacheConfig accounts = new CacheProperties.CacheConfig();
        accounts.setWarmKeys(new ArrayList<>(List.of("a1", "a2")));
        properties.getCaches().put("accounts", accounts);

        CacheProperties.CacheConfig empty = new CacheProperties.CacheConfig();
        properties.getCaches().put("empty-cache", empty);
        return properties;
    }

    private ApplicationReadyEvent readyEvent() {
        return mock(ApplicationReadyEvent.class);
    }

    @Test
    void disabledWarmingDoesNothing() {
        List<Runnable> tasks = new ArrayList<>();
        SpyWarmingService service = new SpyWarmingService(props(false, true), tasks::add, Set.of());

        service.onApplicationEvent(readyEvent());

        assertThat(tasks).isEmpty();
        assertThat(service.warmed).isEmpty();
    }

    @Test
    void asyncWarmingSubmitsThenWarmsAllConfiguredKeys() {
        List<Runnable> tasks = new ArrayList<>();
        SpyWarmingService service = new SpyWarmingService(props(true, true), tasks::add, Set.of());

        service.onApplicationEvent(readyEvent());

        assertThat(service.warmed).isEmpty();
        assertThat(tasks).hasSize(1);

        tasks.get(0).run();

        assertThat(service.warmed).containsExactly("accounts:a1", "accounts:a2");
    }

    @Test
    void syncWarmingRunsInline() {
        List<Runnable> tasks = new ArrayList<>();
        SpyWarmingService service = new SpyWarmingService(props(true, false), tasks::add, Set.of());

        service.onApplicationEvent(readyEvent());

        assertThat(tasks).isEmpty();
        assertThat(service.warmed).containsExactly("accounts:a1", "accounts:a2");
    }

    @Test
    void perKeyFailureIsIsolated() {
        List<Runnable> tasks = new ArrayList<>();
        SpyWarmingService service = new SpyWarmingService(props(true, false), tasks::add, Set.of("a1"));

        assertThatCode(() -> service.onApplicationEvent(readyEvent())).doesNotThrowAnyException();

        assertThat(service.warmed).containsExactly("accounts:a2");
    }

    @Test
    void manualWarmUnknownOrEmptyCacheIsNoOp() {
        SpyWarmingService service = new SpyWarmingService(props(true, false), r -> { }, Set.of());

        service.warmCache("does-not-exist");
        service.warmCache("empty-cache");

        assertThat(service.warmed).isEmpty();
    }

    @Test
    void manualWarmKnownCacheWarmsKeysWithIsolation() {
        SpyWarmingService service = new SpyWarmingService(props(true, false), r -> { }, Set.of("a2"));

        service.warmCache("accounts");

        assertThat(service.warmed).containsExactly("accounts:a1");
    }
}
