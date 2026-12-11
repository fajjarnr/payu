package id.payu.partner.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.partner.application.service.WebhookService;
import id.payu.partner.interfaces.dto.WebhookDeliveryDTO;
import id.payu.partner.interfaces.dto.WebhookSubscriptionDTO;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Characterization of WebhookController (partner webhooks REST).
 *
 * <p>Pure delegation except getDeliveries' PageRequest cap
 * (Math.min(size, 100)) — the one piece of controller logic, pinned via
 * Pageable captor including Spring's own IAE for page=-1 / size=0 (type +
 * message-contains only; upstream text is not our contract). Class-level
 * @PreAuthorize and @Audited are bypassed by plain instantiation — no
 * 403/audit coverage is claimed.
 */
class WebhookControllerTest {

    private WebhookController controller;
    private WebhookService service;

    @BeforeEach
    void setUp() {
        service = mock(WebhookService.class);
        controller = new WebhookController(service);
    }

    @Test
    void createReturns201SameDtoAndPassesArgsVerbatim() {
        WebhookSubscriptionDTO dto = new WebhookSubscriptionDTO();
        WebhookSubscriptionDTO created = new WebhookSubscriptionDTO();
        when(service.createSubscription(7L, dto)).thenReturn(created);

        ResponseEntity<?> r = controller.createWebhook(7L, dto);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        ApiResponse<?> body = (ApiResponse<?>) r.getBody();
        assertTrue(body.isSuccess());
        assertSame(created, body.getData());
    }

    @Test
    void listReturns200SameList() {
        List<WebhookSubscriptionDTO> list = List.of(new WebhookSubscriptionDTO());
        when(service.listSubscriptions(7L)).thenReturn(list);

        ResponseEntity<?> r = controller.listWebhooks(7L);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(list, ((ApiResponse<?>) r.getBody()).getData());
    }

    @Test
    void getReturns200SameDto() {
        WebhookSubscriptionDTO dto = new WebhookSubscriptionDTO();
        when(service.getSubscription(7L, 3L)).thenReturn(dto);

        ResponseEntity<?> r = controller.getWebhook(7L, 3L);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(dto, ((ApiResponse<?>) r.getBody()).getData());
    }

    @Test
    void updatePassesArgsAndReturns200SameDto() {
        WebhookSubscriptionDTO dto = new WebhookSubscriptionDTO();
        WebhookSubscriptionDTO updated = new WebhookSubscriptionDTO();
        when(service.updateSubscription(7L, 3L, dto)).thenReturn(updated);

        ResponseEntity<?> r = controller.updateWebhook(7L, 3L, dto);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(updated, ((ApiResponse<?>) r.getBody()).getData());
    }

    @Test
    void deleteCallsServiceAndReturns204NoBody() {
        ResponseEntity<?> r = controller.deleteWebhook(7L, 3L);

        assertEquals(HttpStatus.NO_CONTENT, r.getStatusCode());
        assertNull(r.getBody());
        verify(service).deleteSubscription(7L, 3L);
    }

    @Test
    void regenerateSecretReturns200SameDto() {
        WebhookSubscriptionDTO dto = new WebhookSubscriptionDTO();
        when(service.regenerateSecret(7L, 3L)).thenReturn(dto);

        ResponseEntity<?> r = controller.regenerateSecret(7L, 3L);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(dto, ((ApiResponse<?>) r.getBody()).getData());
    }

    @Test
    void replayReturns200SameDeliveryDto() {
        WebhookDeliveryDTO delivery = mock(WebhookDeliveryDTO.class);
        when(service.replayDelivery(7L, 3L, 9L)).thenReturn(delivery);

        ResponseEntity<?> r = controller.replayDelivery(7L, 3L, 9L);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(delivery, ((ApiResponse<?>) r.getBody()).getData());
    }

    @Test
    void serviceExceptionPropagatesSameInstance() {
        RuntimeException boom = new RuntimeException("partner missing");
        when(service.getSubscription(any(), any())).thenThrow(boom);

        assertSame(boom, assertThrows(RuntimeException.class, () -> controller.getWebhook(7L, 3L)));
    }

    @Test
    void deliveriesPassPageAndCappedSizeToService() {
        Page<WebhookDeliveryDTO> page = new PageImpl<>(List.of());
        when(service.getDeliveries(eq(7L), eq(3L), any(Pageable.class))).thenReturn(page);
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);

 ResponseEntity<?> r = controller.getDeliveries(7L, 3L, 2, 20);
 assertEquals(HttpStatus.OK, r.getStatusCode());
 assertSame(page, ((ApiResponse<?>) r.getBody()).getData());
 controller.getDeliveries(7L, 3L, 0, 100);
 controller.getDeliveries(7L, 3L, 0, 101);
 verify(service, org.mockito.Mockito.times(3)).getDeliveries(eq(7L), eq(3L), captor.capture());
 assertEquals(List.of(2, 0, 0),
 captor.getAllValues().stream().map(Pageable::getPageNumber).toList());
 assertEquals(List.of(20, 100, 100),
 captor.getAllValues().stream().map(Pageable::getPageSize).toList());
    }

    @Test
    void deliveriesSizeZeroRejectedBySpringBeforeServiceCall() {
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> controller.getDeliveries(7L, 3L, 0, 0));
        assertTrue(thrown.getMessage().contains("must not be less than"), thrown.getMessage());
        verify(service, never()).getDeliveries(any(), any(), any());
    }

    @Test
    void deliveriesNegativePageRejectedBySpringBeforeServiceCall() {
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> controller.getDeliveries(7L, 3L, -1, 20));
        assertTrue(thrown.getMessage().contains("must not be less than"), thrown.getMessage());
        verify(service, never()).getDeliveries(any(), any(), any());
    }
}
