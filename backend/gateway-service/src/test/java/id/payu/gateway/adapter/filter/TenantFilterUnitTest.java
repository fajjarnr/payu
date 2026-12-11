package id.payu.gateway.adapter.filter;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.UriInfo;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/**
 * Plain-unit characterization of the branches of {@link TenantFilter}
 * not covered by the existing @QuarkusTest TenantFilterTest (loop 89):
 * partner fallback precedence, blank-tenant fallthrough, property
 * capture, and response echo. JUnit assertions (no AssertJ here).
 */
class TenantFilterUnitTest {

    private final TenantFilter filter = new TenantFilter();

    private ContainerRequestContext request(Map<String, String> headers, Map<String, Object> properties) {
        ContainerRequestContext request = mock(ContainerRequestContext.class);
        UriInfo uriInfo = mock(UriInfo.class);
        when(request.getUriInfo()).thenReturn(uriInfo);
        when(uriInfo.getPath()).thenReturn("api/v1/anything");
        when(request.getMethod()).thenReturn("GET");
        when(request.getHeaderString(any(String.class)))
                .thenAnswer(inv -> headers.get(inv.getArgument(0)));
        when(request.getProperty("tenant-id")).thenAnswer(inv -> properties.get(inv.getArgument(0)));
        doAnswer(inv -> {
            properties.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(request).setProperty(any(String.class), any());
        return request;
    }

    private ContainerResponseContext responseContext(MultivaluedMap<String, Object> headers) {
        ContainerResponseContext response = mock(ContainerResponseContext.class);
        when(response.getHeaders()).thenReturn(headers);
        return response;
    }

    @Test
    void tenantHeaderWinsOverPartner() {
        Map<String, Object> properties = new HashMap<>();

        filter.filter(request(Map.of(
                "X-Tenant-Id", "tenant-a",
                "X-Partner-Id", "partner-b"), properties));

        assertEquals("tenant-a", properties.get("tenant-id"));
    }

    @Test
    void blankTenantFallsThroughToPartner() {
        Map<String, Object> properties = new HashMap<>();

        filter.filter(request(Map.of(
                "X-Tenant-Id", "  ",
                "X-Partner-Id", "partner-b"), properties));

        assertEquals("partner-b", properties.get("tenant-id"));
    }

    @Test
    void missingBothDefaultsToDefaultTenant() {
        Map<String, Object> properties = new HashMap<>();

        filter.filter(request(Map.of(), properties));

        assertEquals(TenantFilter.DEFAULT_TENANT_ID, properties.get("tenant-id"));
    }

    @Test
    void paddedTenantValuePreservedVerbatim() {
        Map<String, Object> properties = new HashMap<>();

        filter.filter(request(Map.of("X-Tenant-Id", " tenant-x "), properties));

        assertEquals(" tenant-x ", properties.get("tenant-id"));
    }

    @Test
    void responseEchoesTenantHeaderWhenPropertyPresent() {
        Map<String, Object> properties = new HashMap<>();
        ContainerRequestContext request = request(Map.of("X-Tenant-Id", "tenant-a"), properties);
        filter.filter(request);
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();

        filter.filter(request, responseContext(headers));

        assertEquals("tenant-a", headers.getFirst(TenantFilter.TENANT_ID_HEADER));
    }

    @Test
    void responseWithoutPropertySetsNoTenantHeader() {
        ContainerRequestContext request = request(Map.of(), new HashMap<>());
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();

        filter.filter(request, responseContext(headers));

        assertNull(headers.getFirst(TenantFilter.TENANT_ID_HEADER));
    }
}
