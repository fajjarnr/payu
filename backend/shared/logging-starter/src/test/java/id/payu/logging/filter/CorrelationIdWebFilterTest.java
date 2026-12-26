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
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;
import reactor.util.context.ContextView;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Characterization of {@link CorrelationIdWebFilter} (loop 63).
 *
 * <p>LOGGING-WEBFLUX-MDC-001: MDC travels via Reactor Context and Reactor
 * automatic context propagation restores it across async thread switches
 * and clears it afterwards. Reactor Context carries correlation_id,
 * service plus the MDC map; service_version/environment are MDC-only.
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
    void propagatesMdcAcrossAsyncThreadSwitchWithoutLeaking() throws Exception {
        requestHeaders.set("X-Correlation-Id", "cid-async");
        Scheduler single = Schedulers.newSingle("mdc-correlation");
        try {
            WebFilterChain chain = mock(WebFilterChain.class);
            when(chain.filter(any())).thenReturn(
                    Mono.delay(Duration.ofMillis(5))
                            .publishOn(single)
                            .flatMap(tick -> Mono.defer(() -> {
                                capturedMdc.set(Map.copyOf(MDC.getCopyOfContextMap() == null
                                        ? Map.of() : MDC.getCopyOfContextMap()));
                                return Mono.empty();
                            })));
            filter.filter(exchange, chain).block(Duration.ofSeconds(5));
            assertThat(capturedMdc.get())
                    .containsEntry("correlation_id", "cid-async")
                    .containsEntry("service", "unknown-service")
                    .containsEntry("service_version", "1.0.0")
                    .containsEntry("environment", "dev");
            assertThat(MDC.get("correlation_id")).isNull();

            AtomicReference<Map<String, String>> leaked = new AtomicReference<>();
            CountDownLatch done = new CountDownLatch(1);
            single.schedule(() -> {
                leaked.set(MDC.getCopyOfContextMap());
                done.countDown();
            });
            assertThat(done.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(leaked.get()).isNull();
        } finally {
            single.dispose();
        }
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
