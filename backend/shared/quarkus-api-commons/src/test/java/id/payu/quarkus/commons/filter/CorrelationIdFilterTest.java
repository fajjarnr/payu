package id.payu.quarkus.commons.filter;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.UriInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Characterization of {@link CorrelationIdFilter} (loop 81) with
 * java.lang.reflect.Proxy context fakes (module has no Mockito) and a
 * real MultivaluedHashMap. MDC assertions rely on the test-scoped
 * logback-classic provider added in the same commit (slf4j alone is NOP).
 * MDC is cleared around every test — single-fork surefire shares the
 * thread-local.
 */
class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @BeforeEach
    void clearMdcBefore() {
        MDC.clear();
    }

    @AfterEach
    void clearMdcAfter() {
        MDC.clear();
    }

    private UriInfo uriInfo() {
        return (UriInfo) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {UriInfo.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getPath" -> "test";
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private ContainerRequestContext requestContext(Map<String, String> headers,
                                                   Map<String, Object> properties) {
        return (ContainerRequestContext) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {ContainerRequestContext.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getHeaderString" -> headers.get((String) args[0]);
                    case "setProperty" -> {
                        properties.put((String) args[0], args[1]);
                        yield null;
                    }
                    case "getProperty" -> properties.get((String) args[0]);
                    case "getMethod" -> "GET";
                    case "getUriInfo" -> uriInfo();
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private ContainerResponseContext responseContext(MultivaluedMap<String, Object> headers) {
        return (ContainerResponseContext) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {ContainerResponseContext.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getHeaders" -> headers;
                    case "getStatus" -> 200;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    @Test
    void canonicalHeadersWinAndPopulateMdcAndProperties() {
        Map<String, String> headers = Map.of(
                "X-Correlation-ID", "corr-canonical",
                "X-Correlation-Id", "corr-legacy",
                "X-Request-ID", "req-canonical",
                "X-Request-Id", "req-legacy");
        Map<String, Object> properties = new HashMap<>();
        long before = System.currentTimeMillis();

        filter.filter(requestContext(headers, properties));
        long after = System.currentTimeMillis();

        assertThat(properties.get("correlationId")).isEqualTo("corr-canonical");
        assertThat(properties.get("requestId")).isEqualTo("req-canonical");
        assertThat((Long) properties.get("request-start-time")).isBetween(before, after);
        assertThat(MDC.get("correlationId")).isEqualTo("corr-canonical");
        assertThat(MDC.get("requestId")).isEqualTo("req-canonical");
        assertThat(MDC.get("correlation_id")).isEqualTo("corr-canonical");
        assertThat(MDC.get("request_id")).isEqualTo("req-canonical");
    }

    @Test
    void blankCanonicalFallsThroughToLegacyAndValuesPreservedVerbatim() {
        Map<String, String> headers = Map.of(
                "X-Correlation-ID", "  ",
                "X-Correlation-Id", " corr-legacy ",
                "X-Request-ID", "",
                "X-Request-Id", "req-legacy");
        Map<String, Object> properties = new HashMap<>();

        filter.filter(requestContext(headers, properties));

        assertThat(properties.get("correlationId")).isEqualTo(" corr-legacy ");
        assertThat(properties.get("requestId")).isEqualTo("req-legacy");
        assertThat(MDC.get("correlationId")).isEqualTo(" corr-legacy ");
    }

    @Test
    void missingHeadersGenerateIdsMatchingPatternsAndDistinctPerCall() {
        Map<String, Object> first = new HashMap<>();
        Map<String, Object> second = new HashMap<>();

        filter.filter(requestContext(Map.of(), first));
        String firstCorr = (String) first.get("correlationId");
        String firstReq = (String) first.get("requestId");
        filter.filter(requestContext(Map.of(), second));

        assertThat(firstCorr).matches("[0-9a-f]{32}");
        assertThat(firstReq).matches("[0-9a-f]{8}");
        assertThat(second.get("correlationId")).asString().matches("[0-9a-f]{32}");
        assertThat(second.get("correlationId")).isNotEqualTo(firstCorr);
        assertThat(MDC.get("correlationId")).isEqualTo(second.get("correlationId"));
    }

    @Test
    void responseEchoesBothCasingsAndClearsMdc() {
        Map<String, Object> properties = new HashMap<>();
        ContainerRequestContext request = requestContext(Map.of(
                "X-Correlation-ID", "corr-1",
                "X-Request-ID", "req-1"), properties);
        filter.filter(request);
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();

        filter.filter(request, responseContext(headers));

        assertThat(headers.getFirst("X-Correlation-ID")).isEqualTo("corr-1");
        assertThat(headers.getFirst("X-Correlation-Id")).isEqualTo("corr-1");
        assertThat(headers.getFirst("X-Request-ID")).isEqualTo("req-1");
        assertThat(headers.getFirst("X-Request-Id")).isEqualTo("req-1");
        assertThat(MDC.get("correlationId")).isNull();
        assertThat(MDC.get("requestId")).isNull();
        assertThat(MDC.get("correlation_id")).isNull();
        assertThat(MDC.get("request_id")).isNull();
    }

    @Test
    void responseWithoutPropertiesSetsNoIdHeadersAndLeavesPresetUntouched() {
        // LOGGING-TRACEID-MDC-001 contract (loop 150): response-only invocation
        // (request filter never ran) must NOT clear MDC it never set.
        MDC.put("correlationId", "stale");
        ContainerRequestContext request = requestContext(Map.of(), new HashMap<>());
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();

        filter.filter(request, responseContext(headers));

        assertThat(headers.getFirst("X-Correlation-ID")).isNull();
        assertThat(headers.getFirst("X-Request-ID")).isNull();
        assertThat(MDC.get("correlationId")).isEqualTo("stale");
    }

    @Test
    void requestResponseRoundTripRestoresPresetMdcValues() {
        MDC.put("correlationId", "preset-corr");
        MDC.put("requestId", "preset-req");
        MDC.put("correlation_id", "preset-corr-snake");
        MDC.put("request_id", "preset-req-snake");
        Map<String, Object> properties = new HashMap<>();
        ContainerRequestContext request = requestContext(Map.of(), properties);

        filter.filter(request);
        // During request phase the generated ids overwrite the presets.
        assertThat(MDC.get("correlationId")).isNotEqualTo("preset-corr");
        assertThat(MDC.get("correlation_id")).isNotEqualTo("preset-corr-snake");

        filter.filter(request, responseContext(new MultivaluedHashMap<>()));

        assertThat(MDC.get("correlationId")).isEqualTo("preset-corr");
        assertThat(MDC.get("requestId")).isEqualTo("preset-req");
        assertThat(MDC.get("correlation_id")).isEqualTo("preset-corr-snake");
        assertThat(MDC.get("request_id")).isEqualTo("preset-req-snake");
    }
}
