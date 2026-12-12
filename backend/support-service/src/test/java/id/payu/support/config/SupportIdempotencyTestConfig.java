package id.payu.support.config;

import id.payu.cache.service.DistributedAtomicCache;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Enumeration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Loop 157: in-memory {@link DistributedAtomicCache} for support idempotency
 * ITs, adapted from dispute-service's DisputeIdempotencyTestConfig (loop 39).
 * Without this bean the idempotency repository talks to the Hot Rod cache
 * (unreachable in tests), so {@code saveIfAbsent} fails and every first
 * idempotent request is rejected 409. {@code @Primary} makes the repository
 * use this fake. Atomicity is real ({@link ConcurrentHashMap}); TTLs ignored.
 *
 * <p>{@link ReplayableBodyFilter} mirrors the starter's body-caching filter
 * trigger (write methods + idempotency-key header present) because
 * {@code webAppContextSetup} does not add the starter's filter bean to the
 * MockMvc chain; without a replayable body the interceptor consumes the
 * stream and body-carrying POSTs fail binding 400.
 */
@TestConfiguration(proxyBeanMethods = false)
public class SupportIdempotencyTestConfig {

    @Bean
    @Primary
    public DistributedAtomicCache distributedAtomicCache() {
        return new InMemoryDistributedAtomicCache();
    }

    public static final class ReplayableBodyFilter extends OncePerRequestFilter {

        private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                        FilterChain filterChain) throws ServletException, IOException {
            if (!WRITE_METHODS.contains(request.getMethod()) || !hasIdempotencyKey(request)) {
                filterChain.doFilter(request, response);
                return;
            }
            filterChain.doFilter(new CachedBodyRequest(request), response);
        }

        private boolean hasIdempotencyKey(HttpServletRequest request) {
            Enumeration<String> names = request.getHeaderNames();
            if (names == null) {
                return false;
            }
            while (names.hasMoreElements()) {
                if (names.nextElement().toLowerCase().contains("idempotency-key")) {
                    return true;
                }
            }
            return false;
        }
    }

    private static final class CachedBodyRequest extends HttpServletRequestWrapper {
        private final byte[] body;

        private CachedBodyRequest(HttpServletRequest request) throws IOException {
            super(request);
            this.body = request.getInputStream().readAllBytes();
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream input = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public int read() {
                    return input.read();
                }

                @Override
                public boolean isFinished() {
                    return input.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener readListener) {
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }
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
