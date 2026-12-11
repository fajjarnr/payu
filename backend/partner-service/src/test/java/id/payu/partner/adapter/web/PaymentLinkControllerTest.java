package id.payu.partner.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.partner.application.service.PaymentLinkService;
import id.payu.partner.interfaces.dto.CreatePaymentLinkRequest;
import id.payu.partner.interfaces.dto.PaymentLinkResponse;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Plain-instantiation characterization of PaymentLinkController (partner-service).
 *
 * <p>No prior PaymentLink controller test exists. Partner-local ApiResponse
 * (same package; no api-commons import). created = 201 NO Location.
 * PageRequest built inline uncapped — oversized size pin proves no
 * Math.min(size,100) clamp exists in this copy (separate from Merchant copy).
 * BYPASSED: class @PreAuthorize("hasRole('ADMIN')"), @Audited, @Valid,
 * @Idempotent aspect, @RequestParam binding.
 */
class PaymentLinkControllerTest {

    private PaymentLinkController controller;
    private PaymentLinkService service;

    @BeforeEach
    void setUp() {
        service = mock(PaymentLinkService.class);
        controller = new PaymentLinkController(service);
    }

    @Test
    void create201CaptorSameRequestAssertSameDataNoLocation() {
        CreatePaymentLinkRequest request = new CreatePaymentLinkRequest();
        PaymentLinkResponse created = new PaymentLinkResponse();
        when(service.createPaymentLink(eq(7L), any())).thenReturn(created);

        ResponseEntity<ApiResponse<PaymentLinkResponse>> r = controller.create(7L, request);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertNull(r.getHeaders().getLocation());
        assertTrue(r.getBody().isSuccess());
        assertSame(created, r.getBody().getData());
        ArgumentCaptor<CreatePaymentLinkRequest> captor = ArgumentCaptor.forClass(CreatePaymentLinkRequest.class);
        verify(service).createPaymentLink(eq(7L), captor.capture());
        assertSame(request, captor.getValue());
    }

    @Test
    void listCaptorUncappedSizeSortDescAssertSamePage() {
        PaymentLinkResponse link = new PaymentLinkResponse();
        Page<PaymentLinkResponse> page = new PageImpl<>(List.of(link), PageRequest.of(3, 250), 901L);
        when(service.listByPartner(eq(7L), any(Pageable.class))).thenReturn(page);

        ResponseEntity<ApiResponse<Page<PaymentLinkResponse>>> r = controller.list(7L, 3, 250);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());
        assertSame(page, r.getBody().getData());
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(service).listByPartner(eq(7L), captor.capture());
        Pageable pageable = captor.getValue();
        assertEquals(3, pageable.getPageNumber());
        assertEquals(250, pageable.getPageSize());
        Sort.Order order = pageable.getSort().get().findFirst().orElseThrow();
        assertEquals("createdAt", order.getProperty());
        assertEquals(Sort.Direction.DESC, order.getDirection());
    }

    @Test
    void listNegativePageIAEBeforeService() {
        IllegalArgumentException thrown = org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class, () -> controller.list(7L, -1, 20));
        assertTrue(thrown.getMessage().contains("must not be less than"));
        verifyNoInteractions(service);
    }

    @Test
    void listZeroSizeIAEBeforeService() {
        IllegalArgumentException thrown = org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class, () -> controller.list(7L, 0, 0));
        assertTrue(thrown.getMessage().contains("must not be less than"));
        verifyNoInteractions(service);
    }

    @Test
    void getByIdVerbatimOkAssertSame() {
        PaymentLinkResponse link = new PaymentLinkResponse();
        when(service.getByIdForPartner(7L, 9L)).thenReturn(link);

        ResponseEntity<ApiResponse<PaymentLinkResponse>> r = controller.getById(7L, 9L);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());
        assertSame(link, r.getBody().getData());
        verify(service).getByIdForPartner(7L, 9L);
    }

    @Test
    void cancel204NullBodyVerbatim() {
        ResponseEntity<Void> r = controller.cancel(7L, 9L);

        assertEquals(HttpStatus.NO_CONTENT, r.getStatusCode());
        assertNull(r.getBody());
        verify(service).cancelPaymentLink(7L, 9L);
    }
}
