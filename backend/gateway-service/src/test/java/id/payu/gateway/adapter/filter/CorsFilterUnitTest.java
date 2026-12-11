package id.payu.gateway.adapter.filter;

import id.payu.gateway.config.GatewayConfig;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Plain-unit characterization of {@link CorsFilter} (loop 90).
 * init() CSV parsing is observable through the joined response
 * headers; credentials/max-age are live-read per request while
 * origins/methods/headers are snapshotted at init. Pinned quirk:
 * trailing-"*" origin matching is raw startsWith without boundary
 * check (CORS-PREFIX-BOUNDARY-001). JUnit assertions (no AssertJ).
 */
class CorsFilterUnitTest {

    private GatewayConfig.CorsConfig corsConfig;
    private CorsFilter filter;
    private Map<String, String> requestHeaders;

    @BeforeEach
    void setUp() {
        GatewayConfig config = mock(GatewayConfig.class);
        corsConfig = mock(GatewayConfig.CorsConfig.class);
        when(config.cors()).thenReturn(corsConfig);
        when(corsConfig.enabled()).thenReturn(true);
        when(corsConfig.allowedOrigins()).thenReturn("https://app.payu.id");
        when(corsConfig.allowedMethods()).thenReturn("GET, POST");
        when(corsConfig.allowedHeaders()).thenReturn("Content-Type, X-Api-Key");
        when(corsConfig.exposedHeaders()).thenReturn("X-Total-Count");
        when(corsConfig.allowCredentials()).thenReturn(false);
        when(corsConfig.maxAge()).thenReturn(3600);
        filter = new CorsFilter();
        filter.config = config;
        filter.init();
        requestHeaders = new HashMap<>();
    }

    private ContainerRequestContext request() {
        ContainerRequestContext request = mock(ContainerRequestContext.class);
        when(request.getHeaderString(any(String.class)))
                .thenAnswer(inv -> requestHeaders.get(inv.getArgument(0)));
        return request;
    }

    private ContainerResponseContext response(MultivaluedMap<String, Object> headers) {
        ContainerResponseContext response = mock(ContainerResponseContext.class);
        when(response.getHeaders()).thenReturn(headers);
        return response;
    }

    @Test
    void allowedOriginGetsAllHeaders() {
        requestHeaders.put("Origin", "https://app.payu.id");
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();

        filter.filter(request(), response(headers));

        assertEquals("https://app.payu.id", headers.getFirst("Access-Control-Allow-Origin"));
        assertEquals("GET, POST", headers.getFirst("Access-Control-Allow-Methods"));
        assertEquals("Content-Type, X-Api-Key", headers.getFirst("Access-Control-Allow-Headers"));
        assertEquals("X-Total-Count", headers.getFirst("Access-Control-Expose-Headers"));
        assertNull(headers.getFirst("Access-Control-Allow-Credentials"));
        assertEquals("3600", headers.getFirst("Access-Control-Max-Age"));
    }

    @Test
    void credentialsAndCustomMaxAgeLiveRead() {
        when(corsConfig.allowCredentials()).thenReturn(true);
        when(corsConfig.maxAge()).thenReturn(7200);
        requestHeaders.put("Origin", "https://app.payu.id");
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();

        filter.filter(request(), response(headers));

        assertEquals("true", headers.getFirst("Access-Control-Allow-Credentials"));
        assertEquals("7200", headers.getFirst("Access-Control-Max-Age"));
    }

    @Test
    void disabledLeavesPreseededHeaderUntouched() {
        when(corsConfig.enabled()).thenReturn(false);
        requestHeaders.put("Origin", "https://app.payu.id");
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        headers.putSingle("Access-Control-Allow-Origin", "preseeded");

        filter.filter(request(), response(headers));

        assertEquals("preseeded", headers.getFirst("Access-Control-Allow-Origin"));
        assertNull(headers.getFirst("Access-Control-Max-Age"));
    }

    @Test
    void missingOrBlankOriginLeavesHeadersUntouched() {
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        headers.putSingle("Access-Control-Allow-Origin", "preseeded");

        filter.filter(request(), response(headers));
        assertEquals("preseeded", headers.getFirst("Access-Control-Allow-Origin"));

        requestHeaders.put("Origin", "  ");
        filter.filter(request(), response(headers));
        assertEquals("preseeded", headers.getFirst("Access-Control-Allow-Origin"));
    }

    @Test
    void disallowedOriginRemovesPreseededAllowOrigin() {
        requestHeaders.put("Origin", "https://evil.example.com");
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        headers.putSingle("Access-Control-Allow-Origin", "preseeded");

        filter.filter(request(), response(headers));

        assertNull(headers.getFirst("Access-Control-Allow-Origin"));
        assertNull(headers.getFirst("Access-Control-Max-Age"));
    }

    @Test
    void wildcardOriginEchoesSpecificRequestOrigin() {
        when(corsConfig.allowedOrigins()).thenReturn("*");
        filter.init();
        requestHeaders.put("Origin", "https://anywhere.example.com");
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();

        filter.filter(request(), response(headers));

        assertEquals("https://anywhere.example.com", headers.getFirst("Access-Control-Allow-Origin"));
    }

    @Test
    void trailingStarPrefixMatchWithoutBoundaryQuirk() {
        when(corsConfig.allowedOrigins()).thenReturn("https://payu.fajjjar.my.id*");
        filter.init();
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();

        requestHeaders.put("Origin", "https://payu.fajjjar.my.id.evil.com");
        filter.filter(request(), response(headers));
        assertEquals("https://payu.fajjjar.my.id.evil.com",
                headers.getFirst("Access-Control-Allow-Origin"));

        requestHeaders.put("Origin", "https://other.example.com");
        MultivaluedMap<String, Object> headers2 = new MultivaluedHashMap<>();
        filter.filter(request(), response(headers2));
        assertNull(headers2.getFirst("Access-Control-Allow-Origin"));
    }

    @Test
    void initParsesCsvWithTrimAndEmptySegmentFiltering() {
        when(corsConfig.allowedOrigins()).thenReturn(" https://a.example.com , ,https://b.example.com ,");
        when(corsConfig.allowedMethods()).thenReturn(" GET ,,POST ,");
        when(corsConfig.allowedHeaders()).thenReturn("");
        when(corsConfig.exposedHeaders()).thenReturn(" , ");
        filter.init();

        requestHeaders.put("Origin", "https://b.example.com");
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        filter.filter(request(), response(headers));

        assertEquals("https://b.example.com", headers.getFirst("Access-Control-Allow-Origin"));
        assertEquals("GET, POST", headers.getFirst("Access-Control-Allow-Methods"));
        assertNull(headers.getFirst("Access-Control-Allow-Headers"));
        assertNull(headers.getFirst("Access-Control-Expose-Headers"));
    }

    @Test
    void allowedOriginsAreSnapshottedAtInitNotLiveRead() {
        // Re-stub config WITHOUT re-calling init(): the snapshot must not change.
        when(corsConfig.allowedOrigins()).thenReturn("https://other.example.com");
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();

        requestHeaders.put("Origin", "https://other.example.com");
        filter.filter(request(), response(headers));
        assertNull(headers.getFirst("Access-Control-Allow-Origin"));

        requestHeaders.put("Origin", "https://app.payu.id");
        filter.filter(request(), response(headers));
        assertEquals("https://app.payu.id", headers.getFirst("Access-Control-Allow-Origin"));
    }

    @Test
    void emptyAllowedOriginsDeniesEveryOrigin() {
        when(corsConfig.allowedOrigins()).thenReturn("");
        filter.init();
        requestHeaders.put("Origin", "https://app.payu.id");
        MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();

        filter.filter(request(), response(headers));

        assertNull(headers.getFirst("Access-Control-Allow-Origin"));
    }
}
