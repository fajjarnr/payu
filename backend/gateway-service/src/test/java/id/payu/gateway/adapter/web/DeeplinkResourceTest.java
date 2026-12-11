package id.payu.gateway.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.gateway.application.service.DeeplinkService;
import id.payu.gateway.interfaces.dto.ApiResponse;
import jakarta.ws.rs.core.Response;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Characterization of DeeplinkResource (POST /api/v1/deeplinks).
 *
 * <p>Excluded by design (gate loop 98): DEEPLINK-NULL-REQUEST-001 — a null
 * request NPEs at the Log accessor line before the service call, but whether
 * an empty-body POST reaches the resource vs container 400 is unproven in
 * plain-unit; excluded per loop94 policy and ticketed for IT verification.
 */
class DeeplinkResourceTest {

    private DeeplinkResource resource;
    private DeeplinkService service;

    @BeforeEach
    void setUp() {
        resource = new DeeplinkResource();
        service = mock(DeeplinkService.class);
        resource.deeplinkService = service;
    }

    @Test
    void generateReturns201EnvelopeWithSameRequestAndResult() {
 DeeplinkService.DeeplinkRequest request = new DeeplinkService.DeeplinkRequest(
 "pay", "token-1", "50000.00", "order-1", "partner-1", 30);
 DeeplinkService.DeeplinkResult result = new DeeplinkService.DeeplinkResult(
 "payu://pay?token=token-1", "https://payu.id/pay?token=token-1", "pay",
 Instant.now().plusSeconds(3600), Map.of());
        when(service.generateDeeplink(any())).thenReturn(result);

        Instant before = Instant.now();
        Response r = resource.generateDeeplink(request);
        Instant after = Instant.now();

        assertEquals(201, r.getStatus());
        ArgumentCaptor<DeeplinkService.DeeplinkRequest> captor =
                ArgumentCaptor.forClass(DeeplinkService.DeeplinkRequest.class);
        verify(service).generateDeeplink(captor.capture());
        assertSame(request, captor.getValue());
        ApiResponse<?> envelope = (ApiResponse<?>) r.getEntity();
        assertTrue(envelope.success());
        assertSame(result, envelope.data());
        assertNull(envelope.error());
        assertNull(envelope.correlationId());
        assertTrue(!envelope.timestamp().isBefore(before) && !envelope.timestamp().isAfter(after),
                envelope.timestamp().toString());
    }

    @Test
    void serviceExceptionPropagatesSameInstance() {
        RuntimeException boom = new RuntimeException("secret missing");
        when(service.generateDeeplink(any())).thenThrow(boom);

 RuntimeException thrown = assertThrows(RuntimeException.class,
 () -> resource.generateDeeplink(new DeeplinkService.DeeplinkRequest(
 "pay", "t", "1", "o", "p", null)));
 assertSame(boom, thrown);
 }

 @Test
 void resultFieldsSurviveEnvelopeUnwrapped() {
 Instant expires = Instant.parse("2026-12-12T00:00:00Z");
 DeeplinkService.DeeplinkResult result = new DeeplinkService.DeeplinkResult(
 "payu://topup?x=1", "https://payu.id/topup?x=1", "topup", expires,
 Map.of("android", "payu://topup?x=1"));
 when(service.generateDeeplink(any())).thenReturn(result);

 Response r = resource.generateDeeplink(new DeeplinkService.DeeplinkRequest(
 "topup", "tok", "10", "ord", "par", null));

 ApiResponse<?> envelope = (ApiResponse<?>) r.getEntity();
 DeeplinkService.DeeplinkResult data = (DeeplinkService.DeeplinkResult) envelope.data();
 assertEquals("payu://topup?x=1", data.deeplinkUrl());
 assertEquals("https://payu.id/topup?x=1", data.universalLink());
 assertEquals("topup", data.action());
 assertEquals(expires, data.expiresAt());
 assertEquals(Map.of("android", "payu://topup?x=1"), data.platforms());
 }
}
