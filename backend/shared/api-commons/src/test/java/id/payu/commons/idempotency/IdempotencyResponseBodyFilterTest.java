package id.payu.commons.idempotency;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.util.ContentCachingResponseWrapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link IdempotencyResponseBodyFilter} (loop 158) — the
 * wrap/passthrough matrix plus the two load-bearing guarantees: the first
 * response body survives intact ({@code copyBodyToResponse} in
 * {@code finally}), including when the chain throws after a partial write.
 * Fresh mock request per test (OncePerRequestFilter already-filtered
 * attribute would bypass wrapping on reuse).
 */
class IdempotencyResponseBodyFilterTest {

    private final IdempotencyResponseBodyFilter filter = new IdempotencyResponseBodyFilter();
    private final AtomicReference<HttpServletResponse> downstream = new AtomicReference<>();

    private MockHttpServletRequest request(String method) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/api/test");
        request.setContent("{}".getBytes(StandardCharsets.UTF_8));
        return request;
    }

    private MockHttpServletRequest keyedPost() {
        MockHttpServletRequest request = request("POST");
        request.addHeader("X-Idempotency-Key", "key-1");
        return request;
    }

    @Test
    void postWithKeyWrapsResponseAndCopiesBodyThrough() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(keyedPost(), response, (req, res) -> {
            downstream.set((HttpServletResponse) res);
            ((HttpServletResponse) res).setStatus(201);
            ((HttpServletResponse) res).getWriter().write("{\"id\":1}");
        });

        assertThat(downstream.get()).isInstanceOf(ContentCachingResponseWrapper.class);
        assertThat(response.getStatus()).isEqualTo(201);
        assertThat(response.getContentAsString()).isEqualTo("{\"id\":1}");
    }

    @Test
    void postWithoutKeyPassesThroughUnwrapped() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request("POST"), response, (req, res) -> {
            downstream.set((HttpServletResponse) res);
            ((HttpServletResponse) res).getWriter().write("ok");
        });

        assertThat(downstream.get()).isSameAs(response);
        assertThat(response.getContentAsString()).isEqualTo("ok");
    }

    @Test
    void getWithKeyPassesThroughUnwrapped() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockHttpServletRequest request = request("GET");
        request.addHeader("X-Idempotency-Key", "key-1");

        filter.doFilter(request, response, (req, res) -> downstream.set((HttpServletResponse) res));

        assertThat(downstream.get()).isSameAs(response);
    }

    @Test
    void eventStreamAcceptPassesThroughUnwrapped() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockHttpServletRequest request = keyedPost();
        request.addHeader("Accept", "text/event-stream");

        filter.doFilter(request, response, (req, res) -> downstream.set((HttpServletResponse) res));

        assertThat(downstream.get()).isSameAs(response);
    }

    @Test
    void partialBodyStillCopiedWhenChainThrows() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThatThrownBy(() -> filter.doFilter(keyedPost(), response, (req, res) -> {
            ((HttpServletResponse) res).setStatus(500);
            try {
                ((HttpServletResponse) res).getWriter().write("partial");
            } catch (java.io.IOException e) {
                throw new RuntimeException(e);
            }
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(response.getContentAsString()).isEqualTo("partial");
    }

    @Test
    void errorStatusBodyCopiedIntact() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(keyedPost(), response, (req, res) -> {
            ((HttpServletResponse) res).setStatus(409);
            try {
                ((HttpServletResponse) res).getWriter().write("{\"error\":\"Conflict\"}");
            } catch (java.io.IOException e) {
                throw new RuntimeException(e);
            }
        });

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).isEqualTo("{\"error\":\"Conflict\"}");
    }
}
