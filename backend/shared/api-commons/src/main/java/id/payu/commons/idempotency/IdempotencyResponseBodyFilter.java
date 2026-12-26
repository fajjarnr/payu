package id.payu.commons.idempotency;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.ServletResponseWrapper;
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
 * idempotency-key header.
 *
 * <p>INVESTMENT-BUY-CONFLICT-001: async handlers ({@code CompletableFuture})
 * return from the initial REQUEST dispatch before the body is rendered. The
 * initial wrapper is kept on the request attribute; the ASYNC redispatch
 * renders through the container's response chain (which wraps it) and the
 * wrapper is flushed once rendering finishes.</p>
 */
final class IdempotencyResponseBodyFilter extends OncePerRequestFilter {

    static final String RESPONSE_WRAPPER_ATTR = "idempotency.responseWrapper";
    private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!WRITE_METHODS.contains(request.getMethod()) || !hasIdempotencyKey(request)
                || isEventStream(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        ContentCachingResponseWrapper wrapper;
        if (request.getDispatcherType() == DispatcherType.ASYNC
                && request.getAttribute(RESPONSE_WRAPPER_ATTR) instanceof ContentCachingResponseWrapper stored) {
            wrapper = stored;
            HttpServletResponse target = isWrappedBy(response, stored) ? response : stored;
            try {
                filterChain.doFilter(request, target);
            } finally {
                wrapper.copyBodyToResponse();
            }
            return;
        }

        wrapper = new ContentCachingResponseWrapper(response);
        request.setAttribute(RESPONSE_WRAPPER_ATTR, wrapper);
        try {
            filterChain.doFilter(request, wrapper);
        } finally {
            boolean asyncStartedHere = request.isAsyncStarted()
                    && request.getDispatcherType() != DispatcherType.ASYNC;
            if (!asyncStartedHere) {
                wrapper.copyBodyToResponse();
            }
        }
    }

    private boolean isWrappedBy(ServletResponse response, ContentCachingResponseWrapper target) {
        ServletResponse current = response;
        while (current instanceof ServletResponseWrapper wrapper) {
            if (current == target) {
                return true;
            }
            current = wrapper.getResponse();
        }
        return current == target;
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
