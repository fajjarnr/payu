package id.payu.gateway.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.gateway.config.GatewayConfig;
import io.smallrye.mutiny.Uni;
import io.vertx.core.http.HttpMethod;
import io.vertx.mutiny.core.buffer.Buffer;
import io.vertx.mutiny.ext.web.client.HttpRequest;
import io.vertx.mutiny.ext.web.client.HttpResponse;
import io.vertx.mutiny.ext.web.client.WebClient;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.lang.reflect.Field;
import java.time.Duration;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Characterization of SimulatorGatewayResource (simulator proxy endpoints).
 *
 * <p>Per-endpoint {@code @Timeout}/{@code @Retry}/{@code @CircuitBreaker}
 * annotations are bypassed under direct instantiation and remain IT surface
 * (SimulatorGatewayIntegrationTest); this suite pins the proxy() body logic.
 *
 * <p>Fixed (loop 97 pin, loop 146 fix):
 * <ul>
 *   <li>SIMULATOR-ERROR-JSON-ESCAPE-001: failure recovery now returns a
 *       structured Map entity ({error,message}) so the serializer escapes
 *       quotes/backslashes; a null message stays a null map value.</li>
 *   <li>Unconfigured-simulator 503 carries NO media type (no .type() call),
 *       while success and recovery responses are APPLICATION_JSON.</li>
 *   <li>SIMULATOR-HEADERS-NULL-GUARD-001 fixed (loop 149): null headers are
 *       tolerated (no correlation header forwarded), mirroring dispatch.</li>
 * </ul>
 *
 * <p>Stub discipline: timeout() is stubbed on EVERY ServiceConfig mock (a
 * null duration would fail the chain BEFORE the recovery attaches); response
 * fixtures are built fully before stubbing send/sendBuffer (no nested stubbing).
 */
class SimulatorGatewayResourceTest {

    private SimulatorGatewayResource resource;
    private GatewayConfig config;
    private WebClient webClient;
    @SuppressWarnings("rawtypes")
    private HttpRequest request;
    private GatewayConfig.ServiceConfig svc;
    private String svcHost;
    private int svcPort;
    private String responseCorrelation;

    private static void inject(Object target, String field, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(field);
        f.setAccessible(true);
        f.set(target, value);
    }

    @BeforeEach
    @SuppressWarnings({"unchecked", "rawtypes"})
    void setUp() throws Exception {
        resource = new SimulatorGatewayResource();
        config = mock(GatewayConfig.class);
        webClient = mock(WebClient.class);
        request = mock(HttpRequest.class);
        responseCorrelation = null;
        when(webClient.request(any(HttpMethod.class), anyInt(), anyString(), anyString()))
                .thenReturn(request);
        resource.config = config;
        inject(resource, "webClient", webClient);
    }

    private void configure(String simulator, String url) {
        svc = mock(GatewayConfig.ServiceConfig.class);
        when(svc.url()).thenReturn(url);
        when(svc.timeout()).thenReturn(Duration.ofSeconds(5));
        when(config.simulators()).thenReturn(Map.of(simulator, svc));
        String noScheme = url.substring(url.indexOf("://") + 3);
        int colon = noScheme.lastIndexOf(':');
        if (colon >= 0) {
            svcHost = noScheme.substring(0, colon);
            svcPort = Integer.parseInt(noScheme.substring(colon + 1));
        } else {
            svcHost = noScheme;
            svcPort = 80;
        }
    }

    private HttpHeaders headersWithCorrelation(String correlationId) {
        HttpHeaders headers = mock(HttpHeaders.class);
        when(headers.getHeaderString("X-Correlation-Id")).thenReturn(correlationId);
        return headers;
    }

    @SuppressWarnings("unchecked")
    private HttpResponse<Buffer> upstream(int status, String body) {
        HttpResponse<Buffer> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body != null ? mock(Buffer.class) : null);
        when(response.bodyAsString()).thenReturn(body);
        when(response.getHeader("X-Correlation-Id")).thenReturn(responseCorrelation);
        return response;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void stubSend(HttpResponse<Buffer> response) {
        when(request.send()).thenReturn(Uni.createFrom().item(response));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void stubSendBuffer(HttpResponse<Buffer> response) {
        when(request.sendBuffer(any(Buffer.class))).thenReturn(Uni.createFrom().item(response));
    }

    /**
     * Common proxy assertions: request-line captors, constant JSON headers,
     * timeout consultation, send vs sendBuffer selection.
     */
    private Response proxyCall(Supplier<Uni<Response>> invocation, HttpMethod expectedMethod,
                               String expectedPath, boolean withBody) {
        HttpResponse<Buffer> fixture = upstream(200, "ok");
        if (withBody) {
            stubSendBuffer(fixture);
        } else {
            stubSend(fixture);
        }

        Response r = invocation.get().await().indefinitely();

        ArgumentCaptor<HttpMethod> methods = ArgumentCaptor.forClass(HttpMethod.class);
        ArgumentCaptor<Integer> ports = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<String> hosts = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> paths = ArgumentCaptor.forClass(String.class);
        verify(webClient).request(methods.capture(), ports.capture(), hosts.capture(), paths.capture());
        assertEquals(expectedMethod, methods.getValue());
        assertEquals(svcPort, ports.getValue());
        assertEquals(svcHost, hosts.getValue());
        assertEquals(expectedPath, paths.getValue());
        verify(request).putHeader("Content-Type", "application/json");
        verify(request).putHeader("Accept", "application/json");
        verify(svc).timeout();
        if (withBody) {
            verify(request).sendBuffer(any(Buffer.class));
            verify(request, never()).send();
        } else {
            verify(request).send();
            verify(request, never()).sendBuffer(any(Buffer.class));
        }
        return r;
    }

    // ---------- endpoint mappings (9 thin tests) ----------

    @Test
    void bifastInquiryMapsToBiFastInquiryPostWithBodyAndCorrelation() {
        configure("bi-fast", "http://bifast-host:9101");
        HttpHeaders headers = headersWithCorrelation("corr-1");

        Response r = proxyCall(() -> resource.bifastInquiry("{\"x\":1}", headers),
                HttpMethod.POST, "/api/v1/inquiry", true);

        assertEquals(200, r.getStatus());
        assertEquals("ok", r.getEntity());
        verify(request).putHeader("X-Correlation-Id", "corr-1");
        ArgumentCaptor<Buffer> buffers = ArgumentCaptor.forClass(Buffer.class);
        verify(request).sendBuffer(buffers.capture());
        assertEquals("{\"x\":1}", buffers.getValue().toString());
    }

    @Test
    void bifastTransferMapsToBiFastTransferPostBlankBodyUsesSend() {
        configure("bi-fast", "http://bifast-host:9101");

        proxyCall(() -> resource.bifastTransfer("   ", headersWithCorrelation(null)),
                HttpMethod.POST, "/api/v1/transfer", false);
    }

    @Test
    void bifastStatusMapsToBiFastStatusGetWithRefConcat() {
        configure("bi-fast", "http://bifast-host:9101");

        proxyCall(() -> resource.bifastStatus("REF-1", headersWithCorrelation(null)),
                HttpMethod.GET, "/api/v1/status/REF-1", false);
    }

    @Test
    void dukcapilVerifyMapsToDukcapilVerifyPost() {
        configure("dukcapil", "http://duk-host:9102");

        proxyCall(() -> resource.dukcapilVerify("{\"nik\":\"1\"}", headersWithCorrelation(null)),
                HttpMethod.POST, "/api/v1/verify", true);
    }

    @Test
    void dukcapilMatchPhotoMapsToDukcapilMatchPhotoPost() {
        configure("dukcapil", "http://duk-host:9102");

        proxyCall(() -> resource.dukcapilMatchPhoto("{\"photo\":\"a\"}", headersWithCorrelation(null)),
                HttpMethod.POST, "/api/v1/match-photo", true);
    }

    @Test
    void dukcapilGetNikMapsToDukcapilNikGetAndDefaultPort80() {
        configure("dukcapil", "http://duk-host");

        proxyCall(() -> resource.dukcapilGetNik("123456", headersWithCorrelation(null)),
                HttpMethod.GET, "/api/v1/nik/123456", false);
    }

    @Test
    void qrisGenerateMapsToQrisGeneratePost() {
        configure("qris", "http://qris-host:9103");

        proxyCall(() -> resource.qrisGenerate("{\"amt\":100}", headersWithCorrelation(null)),
                HttpMethod.POST, "/api/v1/generate", true);
    }

    @Test
    void qrisPayMapsToQrisPayPost() {
        configure("qris", "http://qris-host:9103");

        proxyCall(() -> resource.qrisPay("{\"amt\":100}", headersWithCorrelation(null)),
                HttpMethod.POST, "/api/v1/pay", true);
    }

    @Test
    void qrisStatusMapsToQrisStatusGetWithIdConcat() {
        configure("qris", "http://qris-host:9103");

        proxyCall(() -> resource.qrisStatus("QR-9", headersWithCorrelation(null)),
                HttpMethod.GET, "/api/v1/status/QR-9", false);
    }

    // ---------- proxy branches ----------

    @Test
    void unconfiguredSimulator503ExactJsonNoMediaTypeAndNoRequest() {
        when(config.simulators()).thenReturn(Map.of());

        Response r = resource.qrisPay("{}", headersWithCorrelation(null)).await().indefinitely();

        assertEquals(503, r.getStatus());
        assertEquals("{\"error\":\"SERVICE_UNAVAILABLE\",\"message\":\"Simulator not configured\"}",
                r.getEntity());
        assertNull(r.getMediaType());
        verify(webClient, never()).request(any(HttpMethod.class), anyInt(), anyString(), anyString());
    }

    @Test
    void correlationHeaderAbsentWhenRequestOmitsIt() {
        configure("qris", "http://qris-host:9103");

        proxyCall(() -> resource.qrisStatus("QR-1", headersWithCorrelation(null)),
                HttpMethod.GET, "/api/v1/status/QR-1", false);

        verify(request, never()).putHeader(eq("X-Correlation-Id"), anyString());
    }

    @Test
    void responseMappingForwardsCorrelationHeaderAndForcesJsonType() {
        configure("bi-fast", "http://bifast-host:9101");
        responseCorrelation = "resp-corr-7";
        HttpResponse<Buffer> fixture = upstream(201, "created-body");
        stubSend(fixture);

        Response r = resource.bifastStatus("R2", headersWithCorrelation(null)).await().indefinitely();

        assertEquals(201, r.getStatus());
        assertEquals("created-body", r.getEntity());
        assertEquals(MediaType.APPLICATION_JSON_TYPE, r.getMediaType());
        assertEquals("resp-corr-7", r.getHeaderString("X-Correlation-Id"));
    }

    @Test
    void responseWithoutBodyOrCorrelationHasNullEntityButJsonType() {
        configure("bi-fast", "http://bifast-host:9101");
        HttpResponse<Buffer> fixture = upstream(204, null);
        stubSend(fixture);

        Response r = resource.bifastStatus("R3", headersWithCorrelation(null)).await().indefinitely();

        assertEquals(204, r.getStatus());
        assertNull(r.getEntity());
        assertEquals(MediaType.APPLICATION_JSON_TYPE, r.getMediaType());
        assertNull(r.getHeaderString("X-Correlation-Id"));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void upstreamFailureRecovers503ExactEntityWithMessage() {
        configure("bi-fast", "http://bifast-host:9101");
        when(request.send()).thenReturn(Uni.createFrom().failure(new RuntimeException("boom")));

        Response r = resource.bifastStatus("R4", headersWithCorrelation(null)).await().indefinitely();

        assertEquals(503, r.getStatus());
        assertEquals(java.util.Map.of("error", "SERVICE_UNAVAILABLE", "message", "boom"), r.getEntity());
        assertEquals(MediaType.APPLICATION_JSON_TYPE, r.getMediaType());
    }

    @Test
    void upstreamMessagelessFailureKeepsNullMessageValue() {
        configure("bi-fast", "http://bifast-host:9101");
        when(request.send()).thenReturn(Uni.createFrom().failure(new RuntimeException()));

        Response r = resource.bifastStatus("R5", headersWithCorrelation(null)).await().indefinitely();

        assertEquals(503, r.getStatus());
        java.util.LinkedHashMap<String, Object> expected = new java.util.LinkedHashMap<>();
        expected.put("error", "SERVICE_UNAVAILABLE");
        expected.put("message", null);
        assertEquals(expected, r.getEntity());
    }

    @Test
    void nullHeadersProceedWithoutCorrelationHeader() throws Exception {
        // Direct-call contract: null @Context headers must not NPE the proxy.
        configure("bi-fast", "http://bifast-host:9101");
        stubSend(upstream(200, "ok"));

        Response r = resource.bifastStatus("R-null-hdr", null).await().indefinitely();

        assertEquals(200, r.getStatus());
        verify(request, never()).putHeader(eq("X-Correlation-Id"), anyString());
    }

    @Test
    void upstreamFailureMessageWithQuoteAndBackslashStaysIntact() {
        // Breakout probe (loop 97 ticketed, loop 146 fixed at entity level):
        // the structured entity carries the raw message; JSON escaping is
        // the serializer's job (wire equivalence is integration surface).
        configure("bi-fast", "http://bifast-host:9101");
        String nasty = "say \"hi\" \\ bye\nline2";
        when(request.send()).thenReturn(Uni.createFrom().failure(new RuntimeException(nasty)));

        Response r = resource.bifastStatus("R6", headersWithCorrelation(null)).await().indefinitely();

        assertEquals(503, r.getStatus());
        Object entity = r.getEntity();
        assertTrue(entity instanceof java.util.Map, "entity must be structured, was: " + entity);
        assertEquals(nasty, ((java.util.Map<?, ?>) entity).get("message"));
        assertEquals("SERVICE_UNAVAILABLE", ((java.util.Map<?, ?>) entity).get("error"));
    }
}
