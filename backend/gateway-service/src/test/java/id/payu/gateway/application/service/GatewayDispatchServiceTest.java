package id.payu.gateway.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.gateway.adapter.filter.TenantFilter;
import id.payu.gateway.config.GatewayConfig;
import io.smallrye.mutiny.Uni;
import io.vertx.core.http.HttpMethod;
import io.vertx.mutiny.core.buffer.Buffer;
import io.vertx.mutiny.ext.web.client.HttpRequest;
import io.vertx.mutiny.ext.web.client.HttpResponse;
import io.vertx.mutiny.ext.web.client.WebClient;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import java.lang.reflect.Field;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Characterization of GatewayDispatchService (dynamic-route proxy dispatch).
 *
 * <p>Mock-chain discipline (gate loop 95): the request-headers map is a REAL
 * MultivaluedHashMap and the response headers a REAL mutiny MultiMap — mocked
 * maps would no-op forEach and make the header-filtering assertions vacuous.
 * Header loop binds putHeader(String, Iterable) while tenant/X-Forwarded-Host
 * bind putHeader(String, String); verifications keep the overloads separate.
 * The circuit-breaker stub INVOKES the supplier (identity-passthrough would
 * never execute doProxy and would hide the retry/timeout wiring).
 */
class GatewayDispatchServiceTest {

    private GatewayDispatchService service;
    private GatewayConfig config;
    private CircuitBreakerService circuitBreaker;
    private RetryAndTimeoutService retry;
    private RouteRegistry routeRegistry;
    private WebClient webClient;
    @SuppressWarnings("rawtypes")
    private HttpRequest request;

    private static void inject(Object target, String field, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(field);
        f.setAccessible(true);
        f.set(target, value);
    }

    @BeforeEach
    @SuppressWarnings({"unchecked", "rawtypes"})
    void setUp() throws Exception {
        service = new GatewayDispatchService();
        config = mock(GatewayConfig.class);
        circuitBreaker = mock(CircuitBreakerService.class);
        retry = mock(RetryAndTimeoutService.class);
        routeRegistry = mock(RouteRegistry.class);
        webClient = mock(WebClient.class);
        request = mock(HttpRequest.class);

        when(circuitBreaker.execute(anyString(), any(Supplier.class))).thenAnswer(inv -> {
            Supplier<Uni<Response>> supplier = inv.getArgument(1, Supplier.class);
            return supplier.get();
        });
        when(retry.executeWithRetry(anyString(), any(Uni.class))).thenAnswer(inv -> inv.getArgument(1));
        when(retry.getTimeout(anyString())).thenReturn(Duration.ofSeconds(5));
        when(webClient.request(any(HttpMethod.class), anyInt(), anyString(), anyString()))
                .thenReturn(request);

        inject(service, "config", config);
        inject(service, "circuitBreakerService", circuitBreaker);
        inject(service, "retryAndTimeoutService", retry);
        inject(service, "routeRegistry", routeRegistry);
        inject(service, "webClient", webClient);
    }

    private RouteRegistry.ResolvedRoute route(String serviceName, String targetPath, String... methods) {
        return new RouteRegistry.ResolvedRoute(serviceName, targetPath,
                new RouteRegistry.RouteDefinition("/v1/x", serviceName, "/api", List.of(methods), true));
    }

    private void configureService(String serviceName, String url) {
        GatewayConfig.ServiceConfig svc = mock(GatewayConfig.ServiceConfig.class);
        when(svc.url()).thenReturn(url);
        when(config.services()).thenReturn(Map.of(serviceName, svc));
    }

    private HttpHeaders headers(Map<String, String> entries, String tenant) {
        HttpHeaders headers = mock(HttpHeaders.class);
        MultivaluedHashMap<String, String> map = new MultivaluedHashMap<>();
        entries.forEach((k, v) -> map.add(k, v));
        when(headers.getRequestHeaders()).thenReturn(map);
        when(headers.getHeaderString(TenantFilter.TENANT_ID_HEADER)).thenReturn(tenant);
        return headers;
    }

    @SuppressWarnings("unchecked")
    private HttpResponse<Buffer> upstreamResponse(int status, String body, boolean bodyPresent) {
        HttpResponse<Buffer> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(bodyPresent ? mock(Buffer.class) : null);
        when(response.bodyAsString()).thenReturn(body);
        io.vertx.mutiny.core.MultiMap multi = io.vertx.mutiny.core.MultiMap.caseInsensitiveMultiMap()
                .add("Content-Encoding", "gzip")
                .add("Content-Length", "7")
                .add("Transfer-Encoding", "chunked")
                .add("X-Custom", "v1");
        when(response.headers()).thenReturn(multi);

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
    private Response dispatch(String path, String method, String body,
                              HttpHeaders headers, UriInfo uriInfo) {
        return service.dispatch(path, method, body, headers, uriInfo).await().indefinitely();
    }

    @Test
    void unknownRouteReturns404ExactJsonAndNeverProxies() {
        when(routeRegistry.resolve("v1/nope")).thenReturn(Optional.empty());

        Response r = dispatch("v1/nope", "GET", null, null, null);

        assertEquals(404, r.getStatus());
        assertEquals(MediaType.APPLICATION_JSON_TYPE, r.getMediaType());
        // GATEWAYDISPATCH-JSON-ESCAPE-001 fixed: structured Map entity
        // (status as Integer preserves numeric JSON).
        assertEquals(java.util.Map.of(
                "error", "NOT_FOUND",
                "message", "No route found for path: v1/nope",
                "status", 404), r.getEntity());
        verify(circuitBreaker, never()).execute(anyString(), any());
    }

    @Test
    void unknownRouteWithQuotedPathStaysStructured() {
        String nastyPath = "v1/no\"pe\tback\\slash";
        when(routeRegistry.resolve(nastyPath)).thenReturn(Optional.empty());

        Response r = dispatch(nastyPath, "GET", null, null, null);

        assertEquals(404, r.getStatus());
        Object entity = r.getEntity();
        assertTrue(entity instanceof java.util.Map, "entity must be structured, was: " + entity);
        assertEquals("No route found for path: " + nastyPath,
                ((java.util.Map<?, ?>) entity).get("message"));
    }

    @Test
    void wrongMethodReturns405ExactJsonAndNeverProxies() {
        when(routeRegistry.resolve("v1/x")).thenReturn(Optional.of(route("svc", "/api/x", "POST")));

        Response r = dispatch("v1/x", "GET", null, null, null);

        assertEquals(405, r.getStatus());
        assertEquals(MediaType.APPLICATION_JSON_TYPE, r.getMediaType());
        assertEquals(java.util.Map.of(
                "error", "METHOD_NOT_ALLOWED",
                "message", "Method GET not allowed",
                "status", 405), r.getEntity());
        verify(circuitBreaker, never()).execute(anyString(), any());
    }

    @Test
    void unconfiguredServiceReturns502PlainEntityAndNeverProxies() {
        when(routeRegistry.resolve("v1/x")).thenReturn(Optional.of(route("ghost", "/api/x", "GET")));
        when(config.services()).thenReturn(Map.of());

        Response r = dispatch("v1/x", "GET", null, null, null);

        assertEquals(502, r.getStatus());
        assertEquals("Service ghost not configured in gateway", r.getEntity());
        assertNull(r.getMediaType());
        verify(circuitBreaker, never()).execute(anyString(), any());
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void happyGetProxiesWithStrippedResponseHeadersAndResilienceWiring() {
        when(routeRegistry.resolve("v1/x")).thenReturn(Optional.of(route("svc", "/api/x", "GET")));
        configureService("svc", "http://svc-host:9000");
 stubSend(upstreamResponse(201, "payload", true));

        Response r = dispatch("v1/x", "GET", null, headers(Map.of(), null), null);

        assertEquals(201, r.getStatus());
        assertEquals("payload", r.getEntity());
        assertEquals("v1", r.getHeaderString("X-Custom"));
        assertNull(r.getHeaderString("Content-Encoding"));
        assertNull(r.getHeaderString("Content-Length"));
        assertNull(r.getHeaderString("Transfer-Encoding"));
        // Resilience wiring: breaker under service name, retry + timeout consulted.
        verify(circuitBreaker).execute(eq("svc"), any(Supplier.class));
        verify(retry).executeWithRetry(eq("svc"), any(Uni.class));
        verify(retry).getTimeout("svc");
        // Blank/absent body → plain send(), never sendBuffer.
        verify(request).send();
        verify(request, never()).sendBuffer(any(Buffer.class));
    }

    @Test
    void requestLineUsesUrlPortHostPathAndQueryFromUriInfo() {
        when(routeRegistry.resolve("v1/x")).thenReturn(Optional.of(route("svc", "/api/x", "GET")));
        configureService("svc", "http://svc-host:9000");
 stubSend(upstreamResponse(200, "ok", true));
        UriInfo uriInfo = mock(UriInfo.class);
        when(uriInfo.getRequestUri()).thenReturn(URI.create("http://gw/api/v1/x?a=1&b=2"));

        dispatch("v1/x", "GET", null, headers(Map.of(), null), uriInfo);

        ArgumentCaptor<HttpMethod> methods = ArgumentCaptor.forClass(HttpMethod.class);
        ArgumentCaptor<Integer> ports = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<String> hosts = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> paths = ArgumentCaptor.forClass(String.class);
        verify(webClient).request(methods.capture(), ports.capture(), hosts.capture(), paths.capture());
        assertEquals(HttpMethod.GET, methods.getValue());
        assertEquals(9000, ports.getValue());
        assertEquals("svc-host", hosts.getValue());
        assertEquals("/api/x?a=1&b=2", paths.getValue());
    }

    @Test
    void defaultPort80WhenUrlHasNoPortAndNullUriInfoAddsNoQuery() {
        when(routeRegistry.resolve("v1/x")).thenReturn(Optional.of(route("svc", "/api/x", "GET")));
        configureService("svc", "http://svc-host");
 stubSend(upstreamResponse(200, "ok", true));

        dispatch("v1/x", "GET", null, headers(Map.of(), null), null);

        ArgumentCaptor<Integer> ports = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<String> paths = ArgumentCaptor.forClass(String.class);
        verify(webClient).request(any(HttpMethod.class), ports.capture(), anyString(), paths.capture());
        assertEquals(80, ports.getValue());
        assertEquals("/api/x", paths.getValue());
    }

    @Test
    void postWithBodyUsesSendBufferWithExactContent() {
        when(routeRegistry.resolve("v1/x")).thenReturn(Optional.of(route("svc", "/api/x", "POST")));
        configureService("svc", "http://svc-host:9000");
 stubSendBuffer(upstreamResponse(200, "ok", true));

        dispatch("v1/x", "POST", "{\"a\":1}", headers(Map.of(), null), null);

        ArgumentCaptor<Buffer> buffers = ArgumentCaptor.forClass(Buffer.class);
        verify(request).sendBuffer(buffers.capture());
        assertEquals("{\"a\":1}", buffers.getValue().toString());
        verify(request, never()).send();
    }

    @Test
    void blankBodyUsesPlainSend() {
        when(routeRegistry.resolve("v1/x")).thenReturn(Optional.of(route("svc", "/api/x", "GET")));
        configureService("svc", "http://svc-host:9000");
 stubSend(upstreamResponse(200, "ok", true));

        dispatch("v1/x", "GET", "   ", headers(Map.of(), null), null);

        verify(request).send();
        verify(request, never()).sendBuffer(any(Buffer.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void requestHeadersFilteredHostContentLengthAcceptEncoding() {
        when(routeRegistry.resolve("v1/x")).thenReturn(Optional.of(route("svc", "/api/x", "GET")));
        configureService("svc", "http://svc-host:9000");
 stubSend(upstreamResponse(200, "ok", true));
        HttpHeaders headers = headers(Map.of(
                "Host", "gw:8080",
                "Content-Length", "42",
                "Accept-Encoding", "gzip",
                "X-Ok", "v1"), null);

        dispatch("v1/x", "GET", null, headers, null);

        // Iterable-overload puts from the header loop: only X-Ok survives.
        ArgumentCaptor<String> iterKeys = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Iterable<String>> iterVals = ArgumentCaptor.forClass(Iterable.class);
        verify(request, times(1)).putHeader(iterKeys.capture(), iterVals.capture());
        assertEquals(List.of("X-Ok"), iterKeys.getAllValues());
        // Captor for Iterable<String> captures List values from MultivaluedHashMap.
        assertEquals(List.of("v1"), ((List<String>) iterVals.getAllValues().get(0)));
    }

    @Test
    void tenantHeaderForwardedAsStringAndForwardedHostAlwaysSet() {
        when(routeRegistry.resolve("v1/x")).thenReturn(Optional.of(route("svc", "/api/x", "GET")));
        configureService("svc", "http://svc-host:9000");
 stubSend(upstreamResponse(200, "ok", true));

        dispatch("v1/x", "GET", null, headers(Map.of(), "tenant-9"), null);

        verify(request).putHeader(TenantFilter.TENANT_ID_HEADER, "tenant-9");
        verify(request).putHeader("X-Forwarded-Host", "localhost:8080");
    }

    @Test
    void blankTenantHeaderNotForwardedButForwardedHostStillSet() {
        when(routeRegistry.resolve("v1/x")).thenReturn(Optional.of(route("svc", "/api/x", "GET")));
        configureService("svc", "http://svc-host:9000");
 stubSend(upstreamResponse(200, "ok", true));

        dispatch("v1/x", "GET", null, headers(Map.of(), "  "), null);

        verify(request, never()).putHeader(eq(TenantFilter.TENANT_ID_HEADER), anyString());
        verify(request).putHeader("X-Forwarded-Host", "localhost:8080");
    }

    @Test
    void upstreamFailureRecovers503ServiceUnavailable() {
        when(routeRegistry.resolve("v1/x")).thenReturn(Optional.of(route("svc", "/api/x", "GET")));
        configureService("svc", "http://svc-host:9000");
        when(request.send()).thenReturn(Uni.createFrom().failure(new RuntimeException("conn refused")));

        Response r = dispatch("v1/x", "GET", null, headers(Map.of(), null), null);

        assertEquals(503, r.getStatus());
        assertEquals("Service Unavailable", r.getEntity());
    }

    @Test
    void nullUpstreamBodyYieldsNullEntity() {
        when(routeRegistry.resolve("v1/x")).thenReturn(Optional.of(route("svc", "/api/x", "GET")));
        configureService("svc", "http://svc-host:9000");
 stubSend(upstreamResponse(204, null, false));

        Response r = dispatch("v1/x", "GET", null, headers(Map.of(), null), null);

        assertEquals(204, r.getStatus());
        assertNull(r.getEntity());
    }

    @Test
    void nullHeadersSkipsLoopAndTenantButStillSetsForwardedHost() {
        when(routeRegistry.resolve("v1/x")).thenReturn(Optional.of(route("svc", "/api/x", "GET")));
        configureService("svc", "http://svc-host:9000");
 stubSend(upstreamResponse(200, "ok", true));

        Response r = dispatch("v1/x", "GET", null, null, null);

        assertEquals(200, r.getStatus());
        verify(request).putHeader("X-Forwarded-Host", "localhost:8080");
        verify(request, never()).putHeader(eq(TenantFilter.TENANT_ID_HEADER), anyString());
    }

    @Test
    void emptyQueryStringNotAppended() {
        when(routeRegistry.resolve("v1/x")).thenReturn(Optional.of(route("svc", "/api/x", "GET")));
        configureService("svc", "http://svc-host:9000");
 stubSend(upstreamResponse(200, "ok", true));
        UriInfo uriInfo = mock(UriInfo.class);
        when(uriInfo.getRequestUri()).thenReturn(URI.create("http://gw/api/v1/x"));

        dispatch("v1/x", "GET", null, headers(Map.of(), null), uriInfo);

        ArgumentCaptor<String> paths = ArgumentCaptor.forClass(String.class);
        verify(webClient).request(any(HttpMethod.class), anyInt(), anyString(), paths.capture());
        assertEquals("/api/x", paths.getValue());
        assertTrue(!paths.getValue().contains("?"));
    }
}
