package id.payu.dispute.integration;

import id.payu.cache.service.DistributedAtomicCache;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Enumeration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loop 39: in-memory {@link DistributedAtomicCache} for dispute ITs.
 *
 * <p>Since the api-commons idempotency registration fix (loop 38), the
 * interceptor is actually registered in dispute-service too. Without this
 * bean the repository talks to the Hot Rod cache (unreachable in tests):
 * {@code putStringIfAbsent} fails, {@code saveIfAbsent} returns false, and
 * every first idempotent request is rejected 409. {@code @Primary} makes the
 * idempotency repository inject this fake instead of the Hot Rod bean.
 * Atomicity is real ({@link ConcurrentHashMap}); TTLs are ignored.
 *
 * <p>Also registers a replayable-body filter mirror: these ITs use
 * {@code @AutoConfigureMockMvc(addFilters = false)} (security chain would
 * wipe {@code @WithMockUser}), which also disables the starter's
 * package-private {@code IdempotencyRequestBodyFilter}. Without a replayable
 * body the interceptor consumes the stream and body-carrying POSTs fail
 * binding with 400. The mirror copies the starter filter's exact trigger
 * (write methods + idempotency-key header present).
 */
@TestConfiguration(proxyBeanMethods = false)
public class DisputeIdempotencyTestConfig {

    @Bean
    @Primary
    public DistributedAtomicCache distributedAtomicCache() {
        return new InMemoryDistributedAtomicCache();
    }

    @Bean
    public MockMvcBuilderCustomizer replayableBodyFilterCustomizer() {
        return builder -> builder.addFilters(new ReplayableBodyFilter());
    }

    static final class ReplayableBodyFilter extends OncePerRequestFilter {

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
