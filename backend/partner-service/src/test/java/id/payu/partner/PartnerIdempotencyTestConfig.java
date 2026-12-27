package id.payu.partner;

import id.payu.cache.service.DistributedAtomicCache;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * In-memory {@link DistributedAtomicCache} for partner full-context tests.
 * Without it the Hot Rod-backed cache is unreachable in tests:
 * {@code putStringIfAbsent} fails, {@code saveIfAbsent} returns false, and
 * every first idempotent request is rejected 409 instead of reaching the
 * controller validation. Atomicity is real (ConcurrentHashMap); TTLs ignored.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PartnerIdempotencyTestConfig {

    @Bean
    @Primary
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
