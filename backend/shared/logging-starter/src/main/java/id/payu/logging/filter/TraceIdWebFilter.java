package id.payu.logging.filter;

import id.payu.logging.config.PayuLoggingProperties;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import org.slf4j.MDC;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Reactive WebFilter that extracts OpenTelemetry trace and span IDs
 * and adds them to MDC. Equivalent of {@link TraceIdFilter} for WebFlux applications.
 */
public class TraceIdWebFilter implements WebFilter {

    private static final String TRACE_FLAGS_KEY = "trace_flags";

    private final String traceIdKey;
    private final String spanIdKey;

    public TraceIdWebFilter(PayuLoggingProperties properties) {
        if (properties != null && properties.getTracing() != null) {
            this.traceIdKey = properties.getTracing().getTraceIdMdcKey();
            this.spanIdKey = properties.getTracing().getSpanIdMdcKey();
        } else {
            this.traceIdKey = "trace_id";
            this.spanIdKey = "span_id";
        }
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        // LOGGING-TRACEID-MDC-001 fixed (twin): snapshot INSIDE doFirst
        // (subscription thread, co-located with the puts) into a holder,
        // restore in doFinally. True async MDC propagation remains
        // LOGGING-WEBFLUX-MDC-001 (dormant — no REACTIVE services deployed).
        java.util.Map<String, String> previous = new java.util.HashMap<>();
        return chain.filter(exchange)
                .doFirst(() -> {
                    previous.put(traceIdKey, MDC.get(traceIdKey));
                    previous.put(spanIdKey, MDC.get(spanIdKey));
                    previous.put(TRACE_FLAGS_KEY, MDC.get(TRACE_FLAGS_KEY));
                    Span currentSpan = Span.current();
                    SpanContext spanContext = currentSpan.getSpanContext();
                    if (spanContext.isValid()) {
                        MDC.put(traceIdKey, spanContext.getTraceId());
                        MDC.put(spanIdKey, spanContext.getSpanId());
                        MDC.put(TRACE_FLAGS_KEY, spanContext.getTraceFlags().toString());
                    }
                })
                .doFinally(signal -> {
                    previous.forEach((key, value) -> {
                        if (value != null) {
                            MDC.put(key, value);
                        } else {
                            MDC.remove(key);
                        }
                    });
                });
    }
}
