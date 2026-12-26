package id.payu.logging.filter;

import id.payu.logging.config.PayuLoggingProperties;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reactive WebFilter that extracts OpenTelemetry trace and span IDs
 * and adds them to MDC across async thread switches via Reactor Context.
 * Equivalent of {@link TraceIdFilter} for WebFlux applications.
 */
public class TraceIdWebFilter implements WebFilter {

    private static final String TRACE_FLAGS_KEY = "trace_flags";

    private final String traceIdKey;
    private final String spanIdKey;

    public TraceIdWebFilter(PayuLoggingProperties properties) {
        ReactiveMdcPropagation.enable();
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
        SpanContext spanContext = Span.current().getSpanContext();
        if (!spanContext.isValid()) {
            return chain.filter(exchange);
        }
        Map<String, String> mdcValues = new LinkedHashMap<>();
        putIfPresent(mdcValues, traceIdKey, spanContext.getTraceId());
        putIfPresent(mdcValues, spanIdKey, spanContext.getSpanId());
        putIfPresent(mdcValues, TRACE_FLAGS_KEY, spanContext.getTraceFlags().toString());
        return chain.filter(exchange)
                .contextWrite(ctx -> ReactiveMdcPropagation.mergeMdc(ctx, mdcValues));
    }

    private static void putIfPresent(Map<String, String> target, String key, String value) {
        if (key != null && value != null) {
            target.put(key, value);
        }
    }
}
