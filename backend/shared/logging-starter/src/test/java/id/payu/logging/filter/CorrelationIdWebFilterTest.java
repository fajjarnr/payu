package id.payu.logging.filter;

import id.payu.logging.config.PayuLoggingProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.util.context.ContextView;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Characterization of {@link CorrelationIdWebFilter} (loop 63).
 *
 * <p>Scope honesty: this WebFlux twin is DORMANT today — every service
 * carrying spring-boot-starter-webflux compile-scope also carries the
 * servlet starter, so Spring deduces SERVLET and the REACTIVE beans in
 * PayuLoggingAutoConfiguration never activate. The MDC contract pinned
 * here is synchronous-only: {@code doFirst} sets MDC on the subscribing
 * thread; async thread-switching inside the chain loses it (deferred
 * defect LOGGING-WEBFLUX-MDC-001). Reactor Context carries only
 * {correlation_id, service}; service_version/environment are MDC-only.
 * Subscribed via bare {@code block()} — no StepVerifier (reactor-test is
 * not on this module's test classpath).
 */
class CorrelationIdWebFilterTest {

    private PayuLoggingProperties properties;
    private CorrelationIdWebFilter filter;
    private HttpHeaders requestHeaders;
    private HttpHeaders responseHeaders;
    private ServerWebExchange exchange;
    private final AtomicReference<ContextView> capturedCtx = new AtomicReference<>();
    private final AtomicReference<Map<String, String>> capturedMdc = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        properties = new PayuLoggingProperties();
        filter = new CorrelationIdWebFilter(properties);
        requestHeaders = new HttpHeaders();
        responseHeaders = new HttpHeaders();
        ServerHttpRequest request = mock(ServerHttpRequest.class);
        when(request.getHeaders()).thenReturn(requestHeaders);
        ServerHttpResponse response = mock(ServerHttpResponse.class);
        when(response.getHeaders()).thenReturn(responseHeaders);
        exchange = mock(ServerWebExchange.class);
        when(exchange.getRequest()).thenReturn(request);
        when(exchange.getResponse()).thenReturn(response);
        MDC.clear();
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    private WebFilterChain capturingChain() {
        WebFilterChain chain = mock(WebFilterChain.class);
        when(chain.filter(any())).thenReturn(Mono.deferContextual(ctx -> {
            capturedCtx.set(ctx);
            capturedMdc.set(Map.copyOf(MDC.getCopyOfContextMap() == null
                    ? Map.of() : MDC.getCopyOfContextMap()));
            return Mono.empty();
        }));
        return chain;
    }

    private void run() {
        filter.filter(exchange, capturingChain()).block(Duration.ofSeconds(5));
    }

    @Test
    void reusesIncomingHeaderInResponseContextAndMdc() {
        requestHeaders.set("X-Correlation-Id", "abc123def456");
        run();
        assertThat(responseHeaders.getFirst("X-Correlation-Id")).isEqualTo("abc123def456");
        assertThat((String) capturedCtx.get().get("correlation_id")).isEqualTo("abc123def456");
        assertThat(capturedMdc.get())
                .containsEntry("correlation_id", "abc123def456")
                .containsEntry("service", "unknown-service")
                .containsEntry("service_version", "1.0.0")
                .containsEntry("environment", "dev");
        // Context carries only {correlation_id, service} — pin the absence.
        assertThat(capturedCtx.get().hasKey("service_version")).isFalse();
        assertThat(capturedCtx.get().hasKey("environment")).isFalse();
        // doFinally cleanup after completion.
        assertThat(MDC.get("correlation_id")).isNull();
    }

    @Test
    void generatesDashlessUuidWhenHeaderAbsent() {
        run();
        String generated = responseHeaders.getFirst("X-Correlation-Id");
        assertThat(generated).matches("[0-9a-f]{32}");
        assertThat((String) capturedCtx.get().get("correlation_id")).isEqualTo(generated);
        assertThat(capturedMdc.get()).containsEntry("correlation_id", generated);
    }

    @Test
    void generatesDashlessUuidWhenHeaderBlank() {
        requestHeaders.set("X-Correlation-Id", "   ");
        run();
        assertThat(responseHeaders.getFirst("X-Correlation-Id")).matches("[0-9a-f]{32}");
    }

    @Test
    void configuredServiceNamePropagatesToContextAndMdc() {
        properties.setServiceName("payments-svc");
        requestHeaders.set("X-Correlation-Id", "cid-1");
        run();
        assertThat((String) capturedCtx.get().get("service")).isEqualTo("payments-svc");
        assertThat(capturedMdc.get()).containsEntry("service", "payments-svc");
    }

    @Test
    void presetMdcValuesRestoredAfterRun() {
        // LOGGING-TRACEID-MDC-001 contract (loop 150): preset values restored
        // after completion (snapshot inside doFirst, restore in doFinally).
        MDC.put("correlation_id", "preset-corr");
        MDC.put("service", "preset-svc");
        MDC.put("service_version", "preset-ver");
        MDC.put("environment", "preset-env");
        run();
        assertThat(MDC.get("correlation_id")).isEqualTo("preset-corr");
        assertThat(MDC.get("service")).isEqualTo("preset-svc");
        assertThat(MDC.get("service_version")).isEqualTo("preset-ver");
        assertThat(MDC.get("environment")).isEqualTo("preset-env");
    }

    @Test
    void errorSignalAlsoClearsMdc() {
        requestHeaders.set("X-Correlation-Id", "cid-err");
        WebFilterChain chain = mock(WebFilterChain.class);
        when(chain.filter(any())).thenReturn(Mono.error(new IllegalStateException("downstream boom")));
        assertThatThrownBy(() -> filter.filter(exchange, chain).block(Duration.ofSeconds(5)))
                .isInstanceOf(IllegalStateException.class);
        assertThat(MDC.get("correlation_id")).isNull();
        assertThat(MDC.get("service")).isNull();
    }
}
