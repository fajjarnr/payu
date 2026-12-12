package id.payu.gateway.adapter.filter;
import id.payu.gateway.application.service.RequestTransformationService;
import id.payu.gateway.config.GatewayConfig;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.UriInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Plain-unit characterization of {@link RequestTransformationFilter}
 * (loop 90).
 *
 * <p>Fixed (loop 153): the injected GatewayConfig is now live
 * (transformations.enabled, per-call check — REQUEST-TRANSFORM section of
 * the ticket was REQUEST-TRANSFORM-DEAD-CONFIG-001) and null returned
 * maps/value-lists are guarded (REQUEST-TRANSFORM-NULL-001); the
 * empty-list no-removal pin is synthetic (no real path produces empty lists).
 */
class RequestTransformationFilterUnitTest {

    private RequestTransformationService service;
    private RequestTransformationFilter filter;
    private MultivaluedMap<String, String> requestHeaders;
    private GatewayConfig.TransformationsConfig transformations;

    @BeforeEach
    void setUp() {
        service = mock(RequestTransformationService.class);
        // Harness rule (gate): always stub a non-null answer; default pass-through.
        when(service.transformRequestHeaders(anyString(), anyString(), any()))
                .thenAnswer(inv -> inv.getArgument(2));
        GatewayConfig config = mock(GatewayConfig.class);
        transformations = mock(GatewayConfig.TransformationsConfig.class);
        when(transformations.enabled()).thenReturn(true);
        when(config.transformations()).thenReturn(transformations);
        filter = new RequestTransformationFilter();
        filter.config = config;
        filter.transformationService = service;
        requestHeaders = new MultivaluedHashMap<>();
        requestHeaders.add("X-Original", "v1");
        requestHeaders.add("X-Keep", "keep");
    }

    private ContainerRequestContext request(String path, String method) {
        ContainerRequestContext request = mock(ContainerRequestContext.class);
        UriInfo uriInfo = mock(UriInfo.class);
        when(request.getUriInfo()).thenReturn(uriInfo);
        when(uriInfo.getPath()).thenReturn(path);
        when(request.getMethod()).thenReturn(method);
        when(request.getHeaders()).thenReturn(requestHeaders);
        return request;
    }

    @Test
    void disabledConfigServiceNeverCalled() throws Exception {
        // REQUEST-TRANSFORM-DEAD-CONFIG-001 fixed (option B): per-call config read.
        when(transformations.enabled()).thenReturn(false);

        filter.filter(request("/api/v1/partner/payments", "POST"));

        verify(service, never()).transformRequestHeaders(anyString(), anyString(), any());
        assertEquals(List.of("v1"), requestHeaders.get("X-Original"));
    }

    @Test
    void enabledConfigExemptPathsSkipService() throws Exception {

        for (String path : List.of("/q/health", "/health", "/status")) {
            filter.filter(request(path, "GET"));
        }
        verify(service, never()).transformRequestHeaders(anyString(), anyString(), any());

        // "/health/" is not exempt (equality check) — service is called.
        filter.filter(request("/health/", "GET"));
        verify(service).transformRequestHeaders(eq("/health/"), eq("GET"), any());
    }

    @Test
    void serviceReceivesDefensiveCopy() throws Exception {
        ArgumentCaptor<Map<String, List<String>>> captor = ArgumentCaptor.forClass(Map.class);

        filter.filter(request("/api/v1/partner/payments", "POST"));

        verify(service).transformRequestHeaders(eq("/api/v1/partner/payments"), eq("POST"), captor.capture());
        Map<String, List<String>> copy = captor.getValue();
        assertEquals(List.of("v1"), copy.get("X-Original"));
        assertEquals(List.of("keep"), copy.get("X-Keep"));
        assertNotSame(requestHeaders.get("X-Original"), copy.get("X-Original"));
    }

    @Test
    void transformedValuesReplaceAndAddHeaders() throws Exception {
        when(service.transformRequestHeaders(anyString(), anyString(), any())).thenAnswer(inv -> {
            Map<String, List<String>> transformed = new HashMap<>();
            transformed.put("X-Original", List.of("n1", "n2"));
            transformed.put("X-Added", List.of("new"));
            return transformed;
        });

        filter.filter(request("/api/v1/partner/payments", "POST"));

        assertEquals(List.of("n1", "n2"), requestHeaders.get("X-Original"));
        assertEquals(List.of("new"), requestHeaders.get("X-Added"));
        // Headers absent from the transformed map stay untouched.
        assertEquals(List.of("keep"), requestHeaders.get("X-Keep"));
    }

    @Test
    void emptyValueListLeavesOriginalHeaderIntactQuirk() throws Exception {
        when(service.transformRequestHeaders(anyString(), anyString(), any())).thenAnswer(inv -> {
            Map<String, List<String>> transformed = new HashMap<>();
            transformed.put("X-Original", List.of());
            return transformed;
        });

        filter.filter(request("/api/v1/partner/payments", "POST"));

        // Removal via empty list is impossible in production code (synthetic pin).
        assertEquals(List.of("v1"), requestHeaders.get("X-Original"));
    }

    @Test
    void serviceMutatingCopyDoesNotLeakWhenReturningDifferentMap() throws Exception {
        when(service.transformRequestHeaders(anyString(), anyString(), any())).thenAnswer(inv -> {
            @SuppressWarnings("unchecked")
            Map<String, List<String>> copy = (Map<String, List<String>>) inv.getArgument(2);
            copy.get("X-Original").add("mutated-copy-only");
            return new HashMap<>();
        });

        filter.filter(request("/api/v1/partner/payments", "POST"));

        assertEquals(List.of("v1"), requestHeaders.get("X-Original"));
        assertNull(requestHeaders.get("X-Added"));
    }
}
