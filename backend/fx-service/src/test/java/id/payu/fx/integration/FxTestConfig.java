package id.payu.fx.integration;

import id.payu.cache.service.DistributedAtomicCache;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shared test configuration for fx-service integration tests.
 *
 * <p>Provides an in-memory {@link DistributedAtomicCache} so the api-commons
 * idempotency auto-configuration chain (repository → service → interceptor)
 * activates in tests exactly as in prod (Hot Rod backed). Atomicity is real
 * ({@link ConcurrentHashMap} put-if-absent/replace); TTLs are ignored, which
 * is fine for test-scoped entries. The previous mock-JwtDecoder bean in this
 * class was dead code (imported by no test; both ITs declare their own
 * {@code @MockitoBean JwtDecoder}) and has been removed.
 */
@TestConfiguration(proxyBeanMethods = false)
public class FxTestConfig {

    @Bean
    public DistributedAtomicCache distributedAtomicCache() {
        return new InMemoryDistributedAtomicCache();
    }

    static final class InMemoryDistributedAtomicCache implements DistributedAtomicCache {

        private final ConcurrentHashMap<String, String> store = new ConcurrentHashMap<>();

        @Override
        public String getString(String key) {
            return store.get(key);
        }

        @Override
        public void putString(String key, String value, Duration ttl) {
            store.put(key, value);
        }

        @Override
        public boolean putStringIfAbsent(String key, String value, Duration ttl) {
            return store.putIfAbsent(key, value) == null;
        }

        @Override
        public boolean replaceString(String key, String value, Duration ttl) {
            return store.replace(key, value) != null;
        }

        @Override
        public long increment(String key, Duration ttl) {
            String updated = store.merge(key, "1", (current, one) -> String.valueOf(Long.parseLong(current) + 1));
            return Long.parseLong(updated);
        }

        @Override
        public long getRemainingTtlSeconds(String key) {
            return -1L;
        }

        @Override
        public void evict(String key) {
            store.remove(key);
        }
    }
}
