package id.payu.logging.filter;

import id.payu.logging.config.PayuLoggingProperties;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import io.opentelemetry.context.Scope;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Characterization of the SERVLET {@link TraceIdFilter} (loop 64) — the
 * live twin (registered by PayuLoggingAutoConfiguration for SERVLET apps),
 * previously the one logging filter without tests. Harness mirrors
 * TraceIdWebFilterTest (loop 63): valid span via
 * {@code Span.wrap(SpanContext.create(4-arg)).makeCurrent()} without SDK.
 *
 * <p>Preset-key case pins current behavior as-is and references ticket
 * LOGGING-TRACEID-MDC-001: the unconditional {@code finally} removal
 * deletes pre-existing MDC values it did not set (restore-vs-remove
 * contract undecided; candidate pattern MdcKafkaListenerHelper).
 */
class TraceIdFilterTest {

    private static final String TRACE_ID = "0af7651916cd43dd8448eb211c80319c";
    private static final String SPAN_ID = "b9c7c989b97918e1";

    private HttpServletRequest request;
    private HttpServletResponse response;
    private final AtomicReference<Map<String, String>> duringChain = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        MDC.clear();
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    private jakarta.servlet.FilterChain chainCapturingMdc() {
        return (req, res) -> duringChain.set(
                MDC.getCopyOfContextMap() == null ? Map.of() : Map.copyOf(MDC.getCopyOfContextMap()));
    }

    private SpanContext sampledSpanContext() {
        return SpanContext.create(TRACE_ID, SPAN_ID, TraceFlags.getSampled(), TraceState.getDefault());
    }

    @Test
    void validSpanPopulatesMdcDuringChainAndClearsAfter() throws Exception {
        TraceIdFilter filter = new TraceIdFilter(new PayuLoggingProperties());
        try (Scope ignored = Span.wrap(sampledSpanContext()).makeCurrent()) {
            filter.doFilter(request, response, chainCapturingMdc());
        }
        assertThat(duringChain.get())
                .containsEntry("trace_id", TRACE_ID)
                .containsEntry("span_id", SPAN_ID)
                .containsEntry("trace_flags", "01");
        assertThat(MDC.get("trace_id")).isNull();
        assertThat(MDC.get("span_id")).isNull();
        assertThat(MDC.get("trace_flags")).isNull();
    }

    @Test
    void absentSpanLeavesMdcEmptyDuringAndAfter() throws Exception {
        TraceIdFilter filter = new TraceIdFilter(new PayuLoggingProperties());
        filter.doFilter(request, response, chainCapturingMdc());
        assertThat(duringChain.get()).doesNotContainKeys("trace_id", "span_id", "trace_flags");
        assertThat(MDC.get("trace_id")).isNull();
    }

    @Test
    void invalidSpanRestoresPresetMdcKeys() throws Exception {
        // LOGGING-TRACEID-MDC-001 fixed (loop 150): CONTRACT = restore previous
        // values (MdcKafkaListenerHelper precedent). Preset values survive
        // during AND after the chain; the filter only ever restores what it
        // found, including the no-put invalid-span path.
        MDC.put("trace_id", "preset-trace");
        MDC.put("span_id", "preset-span");
        MDC.put("trace_flags", "preset-flags");
        TraceIdFilter filter = new TraceIdFilter(new PayuLoggingProperties());

        filter.doFilter(request, response, chainCapturingMdc());

        assertThat(duringChain.get())
                .containsEntry("trace_id", "preset-trace")
                .containsEntry("span_id", "preset-span")
                .containsEntry("trace_flags", "preset-flags");
        assertThat(MDC.get("trace_id")).isEqualTo("preset-trace");
        assertThat(MDC.get("span_id")).isEqualTo("preset-span");
        assertThat(MDC.get("trace_flags")).isEqualTo("preset-flags");
    }

    @Test
    void customMdcKeysFromPropertiesAreHonored() throws Exception {
        PayuLoggingProperties props = new PayuLoggingProperties();
        props.getTracing().setTraceIdMdcKey("tid");
        props.getTracing().setSpanIdMdcKey("sid");
        TraceIdFilter filter = new TraceIdFilter(props);
        try (Scope ignored = Span.wrap(sampledSpanContext()).makeCurrent()) {
            filter.doFilter(request, response, chainCapturingMdc());
        }
        assertThat(duringChain.get())
                .containsEntry("tid", TRACE_ID)
                .containsEntry("sid", SPAN_ID)
                .containsEntry("trace_flags", "01")
                .doesNotContainKeys("trace_id", "span_id");
        assertThat(MDC.get("tid")).isNull();
        assertThat(MDC.get("sid")).isNull();
        assertThat(MDC.get("trace_flags")).isNull();
    }

    @Test
    void noArgCtorUsesDefaultKeys() throws Exception {
        // Servlet-only ctor (this(null) path, TraceIdFilter:24-35).
        TraceIdFilter filter = new TraceIdFilter();
        try (Scope ignored = Span.wrap(sampledSpanContext()).makeCurrent()) {
            filter.doFilter(request, response, chainCapturingMdc());
        }
        assertThat(duringChain.get()).containsEntry("trace_id", TRACE_ID);
    }

    @Test
    void chainServletExceptionPropagatesSameInstanceAndClearsMdc() {
        TraceIdFilter filter = new TraceIdFilter(new PayuLoggingProperties());
        ServletException boom = new ServletException("downstream boom");
        jakarta.servlet.FilterChain throwing = (req, res) -> {
            throw boom;
        };
        try (Scope ignored = Span.wrap(sampledSpanContext()).makeCurrent()) {
            assertThatThrownBy(() -> filter.doFilter(request, response, throwing))
                    .isSameAs(boom);
        }
        assertThat(MDC.get("trace_id")).isNull();
        assertThat(MDC.get("trace_flags")).isNull();
    }
}
