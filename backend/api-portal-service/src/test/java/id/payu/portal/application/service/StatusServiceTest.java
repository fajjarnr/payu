package id.payu.portal.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import id.payu.portal.config.PortalConfig;
import id.payu.portal.interfaces.dto.ServiceStatusResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Fase 5C: public status aggregation — sanitization, partial failure, HTML content.
 */
@ExtendWith(MockitoExtension.class)
class StatusServiceTest {

    @Mock private PortalConfig config;
    @Mock private HttpClient httpClient;

    private StatusService statusService;

    private PortalConfig.ServiceConfig service(String name, String url) {
        PortalConfig.ServiceConfig s = mock(PortalConfig.ServiceConfig.class);
        when(s.name()).thenReturn(name);
        when(s.url()).thenReturn(url);
        return s;
    }

    @BeforeEach
    void setUp() throws Exception {
        Map<String, PortalConfig.ServiceConfig> services = new LinkedHashMap<>();
        services.put("wallet-service", service("Wallet Service", "http://internal-wallet-host:8080"));
        services.put("broken-service", service("Broken Service", "http://internal-broken-host:8080"));
        when(config.services()).thenReturn(services);

        // wallet healthy (200), broken times out (IOException)
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenAnswer(inv -> {
                    HttpRequest req = inv.getArgument(0);
                    if (req.uri().toString().contains("broken")) {
                        throw new IOException("connect timed out");
                    }
                    HttpResponse<String> r = mock(HttpResponse.class);
                    when(r.statusCode()).thenReturn(200);
                    return r;
                });

        statusService = new StatusService(config, httpClient, Duration.ofSeconds(30), Duration.ofSeconds(2));
    }

    @Test
    @DisplayName("response contains only name/status/timestamp — no internal URL or host")
    void sanitization() throws Exception {
        ServiceStatusResponse response = statusService.snapshot();

        String json = new ObjectMapper().writeValueAsString(response);
        assertFalse(json.contains("internal-wallet-host"), json);
        assertFalse(json.contains("internal-broken-host"), json);
        assertFalse(json.contains("8080"), json);
        assertFalse(json.contains("/q/health"), json);
        assertTrue(json.contains("Wallet Service"), json);
        response.services().forEach(s -> {
            assertNotNull(s.name());
            assertNotNull(s.status());
            assertNotNull(s.timestamp());
        });
    }

    @Test
    @DisplayName("one service timing out yields overall 200-equivalent snapshot with that service down")
    void partialFailure() {
        ServiceStatusResponse response = statusService.snapshot();

        Map<String, String> byName = new LinkedHashMap<>();
        response.services().forEach(s -> byName.put(s.name(), s.status()));
        assertEquals("up", byName.get("Wallet Service"));
        assertEquals("down", byName.get("Broken Service"));
        assertTrue(response.disclaimer().toLowerCase().contains("current status"),
                response.disclaimer());
    }

    @Test
    @DisplayName("HTML page lists registry service names with statuses and refresh")
    void htmlContent() {
        String html = statusService.renderHtml();

        assertTrue(html.contains("Wallet Service"), html);
        assertTrue(html.contains("Broken Service"), html);
        assertTrue(html.contains("up"), html);
        assertTrue(html.contains("down"), html);
        assertTrue(html.contains("http-equiv=\"refresh\""), html);
        assertFalse(html.contains("internal-wallet-host"), html);
        assertFalse(html.contains("internal-broken-host"), html);
    }

    @Test
    @DisplayName("snapshot is cached within TTL (second call does not re-probe)")
    void cacheTtl() throws Exception {
        statusService.snapshot();
        statusService.snapshot();

        verify(httpClient, times(2)).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
    }
}
