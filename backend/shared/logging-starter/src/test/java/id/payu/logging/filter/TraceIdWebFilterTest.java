package id.payu.logging.filter;

import id.payu.logging.config.PayuLoggingProperties;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import io.opentelemetry.context.Scope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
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
 * Characterization of {@link TraceIdWebFilter} (loop 63).
 *
 * <p>Scope honesty: dormant WebFlux twin (no service deduces REACTIVE —
 * see CorrelationIdWebFilterTest). MDC is set on the subscribing thread
 * via {@code doFirst} (synchronous-only contract); this filter writes NO
 * Reactor Context entries at all. OpenTelemetry API 1.62 SpanContext
 * needs the 4-arg factory; sampled flags render as {@code "01"}.
 */
class TraceIdWebFilterTest {

    private static final String TRACE_ID = "0af7651916cd43dd8448eb211c80319c";
    private static final String SPAN_ID = "b9c7c989b97918e1";

    private final AtomicReference<ContextView> capturedCtx = new AtomicReference<>();
    private final AtomicReference<Map<String, String>> capturedMdc = new AtomicReference<>();
    private ServerWebExchange exchange;

    @BeforeEach
    void setUp() {
        exchange = mock(ServerWebExchange.class);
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
            capturedMdc.set(MDC.getCopyOfContextMap() == null
                    ? Map.of() : Map.copyOf(MDC.getCopyOfContextMap()));
            return Mono.empty();
        }));
        return chain;
    }

    private SpanContext sampledSpanContext() {
        return SpanContext.create(TRACE_ID, SPAN_ID, TraceFlags.getSampled(), TraceState.getDefault());
    }

    @Test
    void validSpanPopulatesMdcDuringChainAndClearsAfter() {
        TraceIdWebFilter filter = new TraceIdWebFilter(new PayuLoggingProperties());
        try (Scope ignored = Span.wrap(sampledSpanContext()).makeCurrent()) {
            filter.filter(exchange, capturingChain()).block(Duration.ofSeconds(5));
        }
        assertThat(capturedMdc.get())
                .containsEntry("trace_id", TRACE_ID)
                .containsEntry("span_id", SPAN_ID)
                .containsEntry("trace_flags", "01");
        // No Reactor Context writes in this filter — pin the absence.
        assertThat(capturedCtx.get().hasKey("trace_id")).isFalse();
        assertThat(MDC.get("trace_id")).isNull();
        assertThat(MDC.get("span_id")).isNull();
        assertThat(MDC.get("trace_flags")).isNull();
    }

    @Test
    void absentSpanLeavesMdcUntouched() {
        TraceIdWebFilter filter = new TraceIdWebFilter(new PayuLoggingProperties());
        filter.filter(exchange, capturingChain()).block(Duration.ofSeconds(5));
        assertThat(capturedMdc.get())
                .doesNotContainKeys("trace_id", "span_id", "trace_flags");
    }

    @Test
    void presetMdcKeysRestoredAfterChain() {
        // LOGGING-TRACEID-MDC-001 twin pin (loop 150): preset values survive
        // during AND after (snapshot taken inside doFirst, restored doFinally).
        MDC.put("trace_id", "preset-trace");
        MDC.put("span_id", "preset-span");
        MDC.put("trace_flags", "preset-flags");
        TraceIdWebFilter filter = new TraceIdWebFilter(new PayuLoggingProperties());

        filter.filter(exchange, capturingChain()).block(Duration.ofSeconds(5));

        assertThat(capturedMdc.get())
                .containsEntry("trace_id", "preset-trace")
                .containsEntry("span_id", "preset-span")
                .containsEntry("trace_flags", "preset-flags");
        assertThat(MDC.get("trace_id")).isEqualTo("preset-trace");
        assertThat(MDC.get("span_id")).isEqualTo("preset-span");
        assertThat(MDC.get("trace_flags")).isEqualTo("preset-flags");
    }

    @Test
    void customMdcKeysFromPropertiesAreHonored() {
        PayuLoggingProperties props = new PayuLoggingProperties();
        props.getTracing().setTraceIdMdcKey("tid");
        props.getTracing().setSpanIdMdcKey("sid");
        TraceIdWebFilter filter = new TraceIdWebFilter(props);
        try (Scope ignored = Span.wrap(sampledSpanContext()).makeCurrent()) {
            filter.filter(exchange, capturingChain()).block(Duration.ofSeconds(5));
        }
        assertThat(capturedMdc.get())
                .containsEntry("tid", TRACE_ID)
                .containsEntry("sid", SPAN_ID)
                .doesNotContainKeys("trace_id", "span_id");
    }

    @Test
    void nullPropertiesFallBackToDefaultKeys() {
        TraceIdWebFilter filter = new TraceIdWebFilter(null);
        try (Scope ignored = Span.wrap(sampledSpanContext()).makeCurrent()) {
            filter.filter(exchange, capturingChain()).block(Duration.ofSeconds(5));
        }
        assertThat(capturedMdc.get()).containsEntry("trace_id", TRACE_ID);
    }

    @Test
    void errorSignalAlsoClearsMdc() {
        TraceIdWebFilter filter = new TraceIdWebFilter(new PayuLoggingProperties());
        WebFilterChain chain = mock(WebFilterChain.class);
        when(chain.filter(any())).thenReturn(Mono.error(new IllegalStateException("downstream boom")));
        try (Scope ignored = Span.wrap(sampledSpanContext()).makeCurrent()) {
            assertThatThrownBy(() -> filter.filter(exchange, chain).block(Duration.ofSeconds(5)))
                    .isInstanceOf(IllegalStateException.class);
        }
        assertThat(MDC.get("trace_id")).isNull();
    }
}
