package id.payu.gateway.adapter.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import id.payu.gateway.application.service.RequestTransformationService;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Plain-unit characterization of {@link ResponseTransformationFilter}
 * (loop 91). Dormancy split: the header path is currently inert (the
 * real service collects no operations) while body masking is live;
 * the config field is never read (dead injection) and is left null.
 * Excluded as unreachable through the real service: null returned
 * headers map, null entry lists, null masked body.
 */
class ResponseTransformationFilterUnitTest {

    private RequestTransformationService service;
    private ResponseTransformationFilter filter;
    private MultivaluedMap<String, Object> responseHeaders;
    private Object entity;
    private MediaType mediaType;
    private Object replacedEntity;
    private id.payu.gateway.config.GatewayConfig.TransformationsConfig disabledTransformations;

    @BeforeEach
    void setUp() {
        service = mock(RequestTransformationService.class);
        when(service.transformResponseHeaders(anyString(), anyString(), any()))
                .thenAnswer(inv -> inv.getArgument(2));
        when(service.maskResponseBody(anyString(), anyString(), anyString(), anyString()))
                .thenAnswer(inv -> inv.getArgument(2));
        filter = new ResponseTransformationFilter();
        filter.transformationService = service;
        filter.objectMapper = new ObjectMapper();
        id.payu.gateway.config.GatewayConfig config = mock(id.payu.gateway.config.GatewayConfig.class);
        id.payu.gateway.config.GatewayConfig.TransformationsConfig transformations =
                mock(id.payu.gateway.config.GatewayConfig.TransformationsConfig.class);
        when(transformations.enabled()).thenReturn(true);
        when(config.transformations()).thenReturn(transformations);
        filter.config = config;
        disabledTransformations = transformations;
        responseHeaders = new MultivaluedHashMap<>();
        entity = null;
        mediaType = MediaType.APPLICATION_JSON_TYPE;
        replacedEntity = null;
    }

    private ContainerRequestContext request(String path) {
        ContainerRequestContext request = mock(ContainerRequestContext.class);
        var uriInfo = mock(jakarta.ws.rs.core.UriInfo.class);
        when(request.getUriInfo()).thenReturn(uriInfo);
        when(uriInfo.getPath()).thenReturn(path);
        when(request.getMethod()).thenReturn("GET");
        return request;
    }

    private ContainerResponseContext response() {
        return responseWithHeaders(responseHeaders);
    }

    private ContainerResponseContext responseWithHeaders(MultivaluedMap<String, Object> headers) {
        ContainerResponseContext response = mock(ContainerResponseContext.class);
        when(response.getHeaders()).thenReturn(headers);
        when(response.getEntity()).thenReturn(entity);
        when(response.getMediaType()).thenReturn(mediaType);
        org.mockito.Mockito.doAnswer(inv -> {
            replacedEntity = inv.getArgument(0);
            return null;
        }).when(response).setEntity(any());
        return response;
    }

    @Test
    void disabledConfigIsNoOp() throws Exception {
        // RESPONSE-TRANSFORM-DEAD-CONFIG-001 fixed (option B): config is live.
        when(disabledTransformations.enabled()).thenReturn(false);
        entity = "{\"secret\":\"x\"}";

        filter.filter(request("/api/v1/partner/payments"), response());

        verify(service, never()).transformResponseHeaders(anyString(), anyString(), any());
        verify(service, never()).maskResponseBody(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void exemptPathsSkipBothServiceMethods() throws Exception {
        for (String path : List.of("/q/health", "/health", "/status")) {
            filter.filter(request(path), response());
        }
        verify(service, never()).transformResponseHeaders(anyString(), anyString(), any());
        verify(service, never()).maskResponseBody(anyString(), anyString(), anyString(), anyString());

        // "/health/" is not exempt (equality check).
        filter.filter(request("/health/"), response());
        verify(service).transformResponseHeaders(org.mockito.ArgumentMatchers.eq("/health/"),
                org.mockito.ArgumentMatchers.eq("GET"), any());
    }

    @SuppressWarnings("unchecked")
    @Test
    void headerValuesConvertedToStringsWithNullBecomingEmpty() throws Exception {
        responseHeaders.putSingle("Content-Length", 42);
        List<Object> withNull = new ArrayList<>();
        withNull.add(null);
        withNull.add("x");
        responseHeaders.put("X-Mixed", withNull);
        when(service.transformResponseHeaders(anyString(), anyString(), any()))
                .thenAnswer(inv -> new HashMap<>());

        filter.filter(request("/api/v1/partner/payments"), response());

        ArgumentCaptor<Map<String, List<String>>> captor = ArgumentCaptor.forClass(Map.class);
        verify(service).transformResponseHeaders(anyString(), anyString(), captor.capture());
        assertEquals(List.of("42"), captor.getValue().get("Content-Length"));
        assertEquals(List.of("", "x"), captor.getValue().get("X-Mixed"));
    }

    @Test
    void nullRawHeaderListSkippedInConversion() throws Exception {
        MultivaluedMap<String, Object> weird = mock(MultivaluedMap.class);
        when(weird.keySet()).thenReturn(Set.of("X-A", "X-B"));
        when(weird.get("X-A")).thenReturn(null);
        when(weird.get("X-B")).thenReturn(List.of("v"));
        when(service.transformResponseHeaders(anyString(), anyString(), any()))
                .thenAnswer(inv -> new HashMap<>());

        filter.filter(request("/api/v1/partner/payments"), responseWithHeaders(weird));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, List<String>>> captor = ArgumentCaptor.forClass(Map.class);
        verify(service).transformResponseHeaders(anyString(), anyString(), captor.capture());
        assertEquals(Map.of("X-B", List.of("v")), captor.getValue());
    }

    @Test
    void transformedHeadersReplaceAddAndEmptyListQuirk() throws Exception {
        responseHeaders.putSingle("X-A", "orig");
        responseHeaders.putSingle("X-Keep", "keep");
        responseHeaders.putSingle("X-Empty", "orig-empty");
        when(service.transformResponseHeaders(anyString(), anyString(), any())).thenAnswer(inv -> {
            Map<String, List<String>> transformed = new HashMap<>();
            transformed.put("X-A", List.of("n1", "n2"));
            transformed.put("X-New", List.of("new"));
            transformed.put("X-Empty", List.of());
            return transformed;
        });

        filter.filter(request("/api/v1/partner/payments"), response());

        assertEquals(List.of("n1", "n2"), responseHeaders.get("X-A"));
        assertEquals(List.of("new"), responseHeaders.get("X-New"));
        assertEquals(List.of("keep"), responseHeaders.get("X-Keep"));
        // Empty list cannot remove a header (synthetic pin).
        assertEquals(List.of("orig-empty"), responseHeaders.get("X-Empty"));
    }

    @Test
    void headerServiceThrowSwallowedAndBodyNowRuns() throws Exception {
        // RESPONSE-TRANSFORM-HEADER-PROPAGATION-001 fixed: header failure is
        // fail-open like the body path — logged, swallowed, body still runs.
        when(service.transformResponseHeaders(anyString(), anyString(), any()))
                .thenThrow(new RuntimeException("header boom"));
        entity = "{}";

        filter.filter(request("/api/v1/partner/payments"), response());

        verify(service).maskResponseBody(anyString(), anyString(), anyString(), anyString());
        assertNull(replacedEntity);
    }

    @Test
    void transformedHeadersNullMapAndNullEntryGuarded() throws Exception {
        // REQUEST-TRANSFORM-NULL-001 twin guards in transformHeaders:
        // null entry list skipped (others still apply), null map skips all.
        java.util.Map<String, List<String>> withNullEntry = new java.util.LinkedHashMap<>();
        withNullEntry.put("X-A", null);
        withNullEntry.put("X-B", List.of("new-b"));
        when(service.transformResponseHeaders(anyString(), anyString(), any()))
                .thenReturn(withNullEntry);
        responseHeaders.putSingle("X-A", "orig-a");

        filter.filter(request("/api/v1/partner/payments"), response());

        assertEquals(List.of("orig-a"), responseHeaders.get("X-A"));
        assertEquals(List.of("new-b"), responseHeaders.get("X-B"));

        when(service.transformResponseHeaders(anyString(), anyString(), any()))
                .thenReturn(null);
        filter.filter(request("/api/v1/partner/payments"), response());
        assertEquals(List.of("new-b"), responseHeaders.get("X-B"));
    }

    @Test
    void bodySkipsForNullMediaNonJsonAndNullEntity() throws Exception {
        entity = "{\"a\":1}";

        mediaType = null;
        filter.filter(request("/api/v1/partner/payments"), response());
        verify(service, never()).maskResponseBody(anyString(), anyString(), anyString(), anyString());

        mediaType = MediaType.TEXT_PLAIN_TYPE;
        filter.filter(request("/api/v1/partner/payments"), response());
        verify(service, never()).maskResponseBody(anyString(), anyString(), anyString(), anyString());

        mediaType = MediaType.APPLICATION_JSON_TYPE;
        entity = null;
        filter.filter(request("/api/v1/partner/payments"), response());
        verify(service, never()).maskResponseBody(anyString(), anyString(), anyString(), anyString());
        assertNull(replacedEntity);
    }

    @Test
    void stringEntityChangedSetsMaskedWithMimePassthrough() throws Exception {
        entity = "{\"password\":\"secret123\"}";
        mediaType = MediaType.APPLICATION_JSON_TYPE.withCharset("UTF-8");
        when(service.maskResponseBody(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("{\"password\":\"***\"}");

        filter.filter(request("/api/v1/partner/payments"), response());

        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> mimeCaptor = ArgumentCaptor.forClass(String.class);
        verify(service).maskResponseBody(anyString(), anyString(), bodyCaptor.capture(), mimeCaptor.capture());
        assertEquals("{\"password\":\"secret123\"}", bodyCaptor.getValue());
        assertEquals("application/json;charset=UTF-8", mimeCaptor.getValue());
        assertEquals("{\"password\":\"***\"}", replacedEntity);
    }

    @Test
    void stringEntityUnchangedNeverSetsEntity() throws Exception {
        entity = "{\"a\":1}";

        filter.filter(request("/api/v1/partner/payments"), response());

        assertNull(replacedEntity);
    }

    @Test
    void nonStringEntitySerializedViaObjectMapper() throws Exception {
        entity = Map.of("amount", 100);
        when(service.maskResponseBody(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("masked-json");

        filter.filter(request("/api/v1/partner/payments"), response());

        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(service).maskResponseBody(anyString(), anyString(), bodyCaptor.capture(), anyString());
        assertEquals("{\"amount\":100}", bodyCaptor.getValue());
        assertEquals("masked-json", replacedEntity);
    }

    @Test
    void jsonxMediaTypeSkipsMasking() throws Exception {
        // RESPONSE-TRANSFORM-MEDIATYPE-SUBSTRING-001 fixed: subtype must be
        // json or end with +json — jsonx no longer reaches masking.
        entity = "{}";
        mediaType = MediaType.valueOf("application/jsonx");

        filter.filter(request("/api/v1/partner/payments"), response());

        verify(service, never()).maskResponseBody(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void problemJsonMediaTypeReachesMasking() throws Exception {
        entity = "{\"a\":1}";
        mediaType = MediaType.valueOf("application/problem+json");
        when(service.maskResponseBody(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("{\"a\":2}");

        filter.filter(request("/api/v1/partner/payments"), response());

        verify(service).maskResponseBody(anyString(), anyString(), anyString(), anyString());
        assertEquals("{\"a\":2}", replacedEntity);
    }

    @Test
    void maskThrowSwallowedHeadersRemainApplied() throws Exception {
        responseHeaders.putSingle("X-A", "orig");
        when(service.transformResponseHeaders(anyString(), anyString(), any()))
                .thenAnswer(inv -> Map.of("X-A", List.of("new")));
        entity = "{\"a\":1}";
        when(service.maskResponseBody(anyString(), anyString(), anyString(), anyString()))
                .thenThrow(new RuntimeException("mask boom"));

        filter.filter(request("/api/v1/partner/payments"), response());

        assertEquals(List.of("new"), responseHeaders.get("X-A"));
        assertNull(replacedEntity);
    }

    @Test
    void unserializableEntitySwallowedWithoutMaskCall() throws Exception {
        Map<String, Object> cyclic = new HashMap<>();
        cyclic.put("self", cyclic);
        entity = cyclic;

        filter.filter(request("/api/v1/partner/payments"), response());

        verify(service, never()).maskResponseBody(anyString(), anyString(), anyString(), anyString());
        assertNull(replacedEntity);
    }
}
