package id.payu.gateway.adapter.filter;

import id.payu.gateway.application.service.ApiKeyRotationService;
import id.payu.gateway.config.GatewayConfig;
import io.smallrye.mutiny.Uni;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Plain-unit characterization of {@link ApiKeyValidationFilter}
 * branches (loop 89) with a mocked ApiKeyRotationService returning
 * synchronous Unis. Prod note: api-keys.enabled=false in
 * application.yaml (dormant in prod); the service layer recovers
 * cache failures to a null item, which this filter renders as 401 —
 * the 500 branch is reachable only when the Uni itself fails.
 * JUnit assertions (no AssertJ in this module).
 */
class ApiKeyValidationFilterUnitTest {

    private GatewayConfig.ApiKeyConfig apiKeyConfig;
    private ApiKeyRotationService apiKeyService;
    private ApiKeyValidationFilter filter;
    private Map<String, String> headers;
    private Map<String, Object> properties;
    private AtomicReference<Response> aborted;

    @BeforeEach
    void setUp() {
        GatewayConfig config = mock(GatewayConfig.class);
        apiKeyConfig = mock(GatewayConfig.ApiKeyConfig.class);
        when(config.apiKeys()).thenReturn(apiKeyConfig);
        when(apiKeyConfig.enabled()).thenReturn(true);
        when(apiKeyConfig.headerName()).thenReturn("X-Api-Key");
        when(apiKeyConfig.bypassPaths()).thenReturn(List.of("/health"));
        apiKeyService = mock(ApiKeyRotationService.class);
        filter = new ApiKeyValidationFilter();
        filter.config = config;
        filter.apiKeyService = apiKeyService;
        headers = new HashMap<>();
        properties = new HashMap<>();
    }

    private ContainerRequestContext request(String path) {
        ContainerRequestContext request = mock(ContainerRequestContext.class);
        UriInfo uriInfo = mock(UriInfo.class);
        when(request.getUriInfo()).thenReturn(uriInfo);
        when(uriInfo.getPath()).thenReturn(path);
        when(request.getHeaderString(any(String.class)))
                .thenAnswer(inv -> headers.get(inv.getArgument(0)));
        doAnswer(inv -> {
            properties.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(request).setProperty(any(String.class), any());
        aborted = new AtomicReference<>();
        doAnswer(inv -> {
            aborted.set(inv.getArgument(0));
            return null;
        }).when(request).abortWith(any(Response.class));
        return request;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> abortEntity() {
        assertNotNull(aborted.get());
        return (Map<String, Object>) aborted.get().getEntity();
    }

    @Test
    void disabledPassesWithoutConsultingService() {
        when(apiKeyConfig.enabled()).thenReturn(false);

        filter.filter(request("/api/v1/partner/payments"));

        assertNull(aborted.get());
        verify(apiKeyService, never()).validateApiKey(any());
    }

    @Test
    void bypassPathPassesWithoutConsultingService() {
        filter.filter(request("/health"));

        assertNull(aborted.get());
        verify(apiKeyService, never()).validateApiKey(any());
    }

    @Test
    void bypassPrefixAlsoMatchesLongerPathsQuirk() {
        filter.filter(request("/healthcare"));

        assertNull(aborted.get());
        verify(apiKeyService, never()).validateApiKey(any());
    }

    @Test
    void slashLessHealthDoesNotBypass() {
        filter.filter(request("health"));

        assertEquals(401, aborted.get().getStatus());
        assertEquals("MISSING_API_KEY", abortEntity().get("error"));
    }

    @Test
    void missingOrBlankKeyAborts401WithoutConsultingService() {
        filter.filter(request("/api/v1/partner/payments"));
        assertEquals(401, aborted.get().getStatus());
        assertEquals("MISSING_API_KEY", abortEntity().get("error"));

        headers.put("X-Api-Key", "  ");
        filter.filter(request("/api/v1/partner/payments"));
        assertEquals("MISSING_API_KEY", abortEntity().get("error"));
        verify(apiKeyService, never()).validateApiKey(any());
    }

    @Test
    void nullUserIdAborts401Invalid() {
        headers.put("X-Api-Key", "bad-key");
        when(apiKeyService.validateApiKey("bad-key")).thenReturn(Uni.createFrom().nullItem());

        filter.filter(request("/api/v1/partner/payments"));

        assertEquals(401, aborted.get().getStatus());
        assertEquals("INVALID_API_KEY", abortEntity().get("error"));
    }

    @Test
    void validKeySetsUserIdProperty() {
        headers.put("X-Api-Key", "good-key");
        when(apiKeyService.validateApiKey("good-key")).thenReturn(Uni.createFrom().item("user-42"));

        filter.filter(request("/api/v1/partner/payments"));

        assertNull(aborted.get());
        assertEquals("user-42", properties.get("user-id"));
    }

    @Test
    void failedUniAborts500() {
        headers.put("X-Api-Key", "any-key");
        when(apiKeyService.validateApiKey("any-key"))
                .thenReturn(Uni.createFrom().failure(new RuntimeException("cache down")));

        filter.filter(request("/api/v1/partner/payments"));

        assertEquals(500, aborted.get().getStatus());
        assertEquals("API_KEY_VALIDATION_ERROR", abortEntity().get("error"));
    }
}
