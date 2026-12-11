package id.payu.commons.idempotency;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link IdempotencyRequestBodyFilter} (loop 77) — only the
 * surface not already covered: IdempotencyInterceptorTest pins the
 * fingerprint/409 paths through the filter once, and
 * IdempotencyAutoConfigurationTest pins registration order/pattern. Here:
 * the wrap/passthrough matrix and CachedBodyRequest replay semantics.
 * The private CachedBodyRequest type is never referenced — behavior only.
 * Fresh mock request per doFilter call (OncePerRequestFilter's
 * already-filtered attribute would bypass wrapping on reuse).
 */
class IdempotencyRequestBodyFilterTest {

    private final IdempotencyRequestBodyFilter filter = new IdempotencyRequestBodyFilter();
    private final AtomicReference<HttpServletRequest> downstream = new AtomicReference<>();

    private HttpServletRequest run(MockHttpServletRequest request) throws Exception {
        downstream.set(null);
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> downstream.set((HttpServletRequest) req));
        return downstream.get();
    }

    private MockHttpServletRequest request(String method, String body) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/api/test");
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        return request;
    }

    @Test
    void postWithIdempotencyKeyWrapsRequestWithReplayableBody() throws Exception {
        MockHttpServletRequest request = request("POST", "{\"amount\":100}");
        request.addHeader("X-Idempotency-Key", "key-1");

        HttpServletRequest captured = run(request);

        assertThat(captured).isNotSameAs(request);
        assertThat(captured).isInstanceOf(HttpServletRequestWrapper.class);
        // Replay: two independent stream reads see identical bytes.
        assertThat(captured.getInputStream().readAllBytes())
                .isEqualTo("{\"amount\":100}".getBytes(StandardCharsets.UTF_8));
        assertThat(captured.getInputStream().readAllBytes())
                .isEqualTo("{\"amount\":100}".getBytes(StandardCharsets.UTF_8));
        // Reader sees the same content.
        assertThat(captured.getReader().readLine()).isEqualTo("{\"amount\":100}");
    }

    @Test
    void streamReportsReadyAndFinishedAfterConsumption() throws Exception {
        MockHttpServletRequest request = request("POST", "abc");
        request.addHeader("X-Idempotency-Key", "key-1");
        HttpServletRequest captured = run(request);

        ServletInputStream stream = captured.getInputStream();
        assertThat(stream.isReady()).isTrue();
        assertThat(stream.isFinished()).isFalse();
        stream.readAllBytes();
        assertThat(stream.isFinished()).isTrue();
        // setReadListener is an accepted no-op (sync servlet contract).
        stream.setReadListener(new ReadListener() {
            @Override public void onDataAvailable() { }
            @Override public void onAllDataRead() { }
            @Override public void onError(Throwable t) { }
        });
    }

    @Test
    void postWithoutIdempotencyKeyPassesThroughUnwrapped() throws Exception {
        MockHttpServletRequest request = request("POST", "body");

        assertThat(run(request)).isSameAs(request);
    }

    @Test
    void getWithIdempotencyKeyPassesThroughUnwrapped() throws Exception {
        MockHttpServletRequest request = request("GET", "");
        request.addHeader("X-Idempotency-Key", "key-1");

        assertThat(run(request)).isSameAs(request);
    }

    @Test
    void putPatchDeleteWithKeyAreWrapped() throws Exception {
        for (String method : new String[] {"PUT", "PATCH", "DELETE"}) {
            MockHttpServletRequest request = request(method, "body");
            request.addHeader("X-Idempotency-Key", "key-1");

            HttpServletRequest captured = run(request);

            assertThat(captured).as(method).isNotSameAs(request);
            assertThat(captured.getInputStream().readAllBytes())
                    .as(method).isEqualTo("body".getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    void headerNameMatchingIsCaseInsensitiveSubstring() throws Exception {
        MockHttpServletRequest upper = request("POST", "body");
        upper.addHeader("X-IDEMPOTENCY-KEY", "k");
        assertThat(run(upper)).isNotSameAs(upper);

        MockHttpServletRequest substring = request("POST", "body");
        substring.addHeader("foo-idempotency-key-bar", "k");
        assertThat(run(substring)).isNotSameAs(substring);
    }

    @Test
    void nullHeaderNamesPassesThroughUnwrapped() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/test") {
            @Override
            public Enumeration<String> getHeaderNames() {
                return null;
            }
        };
        request.setContent("body".getBytes(StandardCharsets.UTF_8));
        request.addHeader("X-Idempotency-Key", "key-1");

        assertThat(run(request)).isSameAs(request);
    }

    @Test
    void emptyBodyStillWrapsAndStreamIsFinished() throws Exception {
        MockHttpServletRequest request = request("POST", "");
        request.addHeader("X-Idempotency-Key", "key-1");

        HttpServletRequest captured = run(request);

        assertThat(captured).isNotSameAs(request);
        ServletInputStream stream = captured.getInputStream();
        assertThat(stream.readAllBytes()).isEmpty();
        assertThat(stream.isFinished()).isTrue();
    }
}
