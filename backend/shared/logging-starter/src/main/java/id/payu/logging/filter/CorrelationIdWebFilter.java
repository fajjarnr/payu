package id.payu.logging.filter;

import id.payu.logging.config.PayuLoggingProperties;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Reactive WebFilter that manages correlation ID for incoming requests.
 * Equivalent of {@link CorrelationIdFilter} for WebFlux applications.
 *
 * <p>Correlation ID travels via Reactor Context ({@code contextWrite}) and
 * the MDC map is restored on every signal/thread switch through Reactor's
 * automatic context propagation (LOGGING-WEBFLUX-MDC-001).
 */
public class CorrelationIdWebFilter implements WebFilter {

    private final PayuLoggingProperties properties;

    public CorrelationIdWebFilter(PayuLoggingProperties properties) {
        this.properties = properties;
        ReactiveMdcPropagation.enable();
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String headerName = properties.getCorrelation().getHeaderName();
        String mdcKey = properties.getCorrelation().getMdcKey();

        String correlationId = request.getHeaders().getFirst(headerName);
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString().replace("-", "");
        }

        exchange.getResponse().getHeaders().set(headerName, correlationId);

        String finalCorrelationId = correlationId;
        String serviceName = properties.getServiceName() != null
                ? properties.getServiceName() : "unknown-service";
        Map<String, String> mdcValues = new LinkedHashMap<>();
        putIfPresent(mdcValues, mdcKey, finalCorrelationId);
        putIfPresent(mdcValues, "service", serviceName);
        putIfPresent(mdcValues, "service_version", properties.getServiceVersion());
        putIfPresent(mdcValues, "environment", properties.getEnvironment());

        return chain.filter(exchange)
                .contextWrite(ctx -> ReactiveMdcPropagation.mergeMdc(ctx, mdcValues)
                        .put(mdcKey, finalCorrelationId)
                        .put("service", serviceName));
    }

    private static void putIfPresent(Map<String, String> target, String key, String value) {
        if (key != null && value != null) {
            target.put(key, value);
        }
    }
}
