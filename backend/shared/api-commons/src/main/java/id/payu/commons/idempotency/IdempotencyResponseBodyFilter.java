package id.payu.commons.idempotency;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Enumeration;
import java.util.Set;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

/**
 * Buffers the response for keyed write requests so the idempotency
 * interceptor can capture the real body at {@code afterCompletion}
 * (loop 158: IDEMPOTENCY-REPLAY-EMPTY-BODY-001). Trigger mirrors
 * {@link IdempotencyRequestBodyFilter}: write methods carrying an
 * idempotency-key header. {@code copyBodyToResponse()} runs in
 * {@code finally} unconditionally — skipping it would empty even the
 * FIRST response. The interceptor gates storage to 2xx itself; this
 * filter is status-agnostic and transparent.
 *
 * <p>Known residual (accepted, loop 158): keyed async/streaming POSTs
 * ({@code Callable}/{@code DeferredResult}/SSE bodies) are not captured
 * correctly — {@code OncePerRequestFilter} skips async dispatches and a
 * buffering wrapper would flush partial content. No {@code @Idempotent}
 * handler returns streaming types today (repo grep, loop 158); SSE
 * {@code Accept} is excluded explicitly. Revisit if one appears.
 */
final class IdempotencyResponseBodyFilter extends OncePerRequestFilter {

    private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!WRITE_METHODS.contains(request.getMethod()) || !hasIdempotencyKey(request)
                || isEventStream(request) || response instanceof ContentCachingResponseWrapper) {
            filterChain.doFilter(request, response);
            return;
        }
        ContentCachingResponseWrapper wrapper = new ContentCachingResponseWrapper(response);
        try {
            filterChain.doFilter(request, wrapper);
        } finally {
            wrapper.copyBodyToResponse();
        }
    }

    private boolean isEventStream(HttpServletRequest request) {
        String accept = request.getHeader("Accept");
        return accept != null && accept.contains("text/event-stream");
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
