package id.payu.dispute.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.dispute.domain.model.Refund;
import id.payu.dispute.domain.model.RefundStatus;
import id.payu.dispute.domain.port.in.RefundUseCase;
import id.payu.dispute.interfaces.dto.CancelRefundRequest;
import id.payu.dispute.interfaces.dto.CreateFullRefundRequest;
import id.payu.dispute.interfaces.dto.CreatePartialRefundRequest;
import id.payu.dispute.interfaces.dto.FailRefundRequest;
import id.payu.dispute.interfaces.dto.RefundListResponse;
import id.payu.dispute.interfaces.dto.RefundResponse;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Characterization of RefundController (dispute-service) body logic.
 *
 * <p>MockMvc role + @Idempotent-reflection coverage lives in
 * RefundControllerSecurityTest; this plain class pins only the delta it
 * cannot observe (exact captors, raw empty 404 body, full toResponse field
 * mapping, list total) on this unauthenticated controller (no Authentication
 * parameter anywhere; @PreAuthorize class-level bypassed by direct calls).
 * toResponse dereferences status.name() unguarded — the null-status pin is
 * fixture-reachable only (domain create sets it).
 */
class RefundControllerTest {

    private RefundController controller;
    private RefundUseCase useCase;

    private static final UUID REFUND_ID = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
    private static final UUID TRANSACTION_ID = UUID.fromString("7a1c9e24-5678-4def-abcd-0123456789ab");

    @BeforeEach
    void setUp() {
        useCase = mock(RefundUseCase.class);
        controller = new RefundController(useCase);
    }

    private Refund refundFixture() {
        return Refund.builder()
                .id(REFUND_ID)
                .transactionId(TRANSACTION_ID)
                .idempotencyKey("idem-key-1")
                .amount(new BigDecimal("75000.50"))
                .currency("IDR")
                .reason("customer request")
                .status(RefundStatus.PROCESSING)
                .failureReason("failure-detail")
                .createdAt(Instant.parse("2026-03-01T08:00:00Z"))
                .processedAt(Instant.parse("2026-03-01T09:00:00Z"))
                .completedAt(Instant.parse("2026-03-01T10:00:00Z"))
                .failedAt(Instant.parse("2026-03-01T11:00:00Z"))
                .cancelledAt(Instant.parse("2026-03-01T12:00:00Z"))
                .build();
    }

    private void assertRefundMapping(RefundResponse r) {
        assertEquals(REFUND_ID, r.getId());
        assertEquals(TRANSACTION_ID, r.getTransactionId());
        assertEquals(new BigDecimal("75000.50"), r.getAmount());
        assertEquals("IDR", r.getCurrency());
        assertEquals("customer request", r.getReason());
        assertEquals("PROCESSING", r.getStatus());
        assertEquals("failure-detail", r.getFailureReason());
        assertEquals(Instant.parse("2026-03-01T08:00:00Z"), r.getCreatedAt());
        assertEquals(Instant.parse("2026-03-01T09:00:00Z"), r.getProcessedAt());
        assertEquals(Instant.parse("2026-03-01T10:00:00Z"), r.getCompletedAt());
        assertEquals(Instant.parse("2026-03-01T11:00:00Z"), r.getFailedAt());
        assertEquals(Instant.parse("2026-03-01T12:00:00Z"), r.getCancelledAt());
    }

    @Test
    void createFullRefund201CaptorAndMappingNoLocation() {
        CreateFullRefundRequest request = new CreateFullRefundRequest();
        request.setTransactionId(TRANSACTION_ID);
        request.setReason("customer request");
        when(useCase.createFullRefund(TRANSACTION_ID, "customer request")).thenReturn(refundFixture());

        ResponseEntity<RefundResponse> r = controller.createFullRefund(request);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertNull(r.getHeaders().getLocation());
        assertRefundMapping(r.getBody());
        verify(useCase).createFullRefund(TRANSACTION_ID, "customer request");
    }

    @Test
    void createPartialRefund201CaptorFourArgs() {
        CreatePartialRefundRequest request = new CreatePartialRefundRequest();
        request.setTransactionId(TRANSACTION_ID);
        request.setAmount(new BigDecimal("25000.25"));
        request.setCurrency("IDR");
        request.setReason("partial reason");
        when(useCase.createPartialRefund(TRANSACTION_ID, new BigDecimal("25000.25"), "IDR", "partial reason"))
                .thenReturn(refundFixture());

        ResponseEntity<RefundResponse> r = controller.createPartialRefund(request);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertRefundMapping(r.getBody());
        verify(useCase).createPartialRefund(eq(TRANSACTION_ID),
                eq(new BigDecimal("25000.25")), eq("IDR"), eq("partial reason"));
    }

    @Test
    void processAndCompleteCaptors() {
        when(useCase.processRefund(REFUND_ID)).thenReturn(refundFixture());
        ResponseEntity<RefundResponse> processed = controller.processRefund(REFUND_ID);
        assertEquals(HttpStatus.OK, processed.getStatusCode());
        assertRefundMapping(processed.getBody());
        verify(useCase).processRefund(REFUND_ID);

        when(useCase.completeRefund(REFUND_ID)).thenReturn(refundFixture());
        ResponseEntity<RefundResponse> completed = controller.completeRefund(REFUND_ID);
        assertEquals(HttpStatus.OK, completed.getStatusCode());
        verify(useCase).completeRefund(REFUND_ID);
    }

    @Test
    void failAndCancelCaptorsReasonsVerbatim() {
        FailRefundRequest fail = new FailRefundRequest();
        fail.setFailureReason("gateway timeout");
        when(useCase.failRefund(REFUND_ID, "gateway timeout")).thenReturn(refundFixture());
        controller.failRefund(REFUND_ID, fail);
        verify(useCase).failRefund(REFUND_ID, "gateway timeout");

        CancelRefundRequest cancel = new CancelRefundRequest();
        cancel.setCancellationReason("user changed mind");
        when(useCase.cancelRefund(REFUND_ID, "user changed mind")).thenReturn(refundFixture());
        controller.cancelRefund(REFUND_ID, cancel);
        verify(useCase).cancelRefund(REFUND_ID, "user changed mind");
    }

    @Test
    void getRefundPresentOkMapping() {
        when(useCase.getRefund(REFUND_ID)).thenReturn(Optional.of(refundFixture()));

        ResponseEntity<RefundResponse> r = controller.getRefund(REFUND_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertRefundMapping(r.getBody());
    }

    @Test
    void getRefundAbsentRaw404NullBody() {
        when(useCase.getRefund(REFUND_ID)).thenReturn(Optional.empty());

        ResponseEntity<RefundResponse> r = controller.getRefund(REFUND_ID);

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertNull(r.getBody());
    }

    @Test
    void byTransactionListMappingTotalIsSize() {
        when(useCase.getRefundsByTransaction(TRANSACTION_ID))
                .thenReturn(List.of(refundFixture(), refundFixture()));

        ResponseEntity<RefundListResponse> r = controller.getRefundsByTransaction(TRANSACTION_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(2, r.getBody().getTotal());
        assertEquals(2, r.getBody().getRefunds().size());
        assertRefundMapping(r.getBody().getRefunds().get(0));
        verify(useCase).getRefundsByTransaction(TRANSACTION_ID);
    }

    @Test
    void byStatusBogusStringPassthroughVerbatim() {
        when(useCase.getRefundsByStatus("bogus")).thenReturn(List.of());

        ResponseEntity<RefundListResponse> r = controller.getRefundsByStatus("bogus");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(0, r.getBody().getTotal());
        verify(useCase).getRefundsByStatus("bogus");
    }

    @Test
    void mappingNullStatusNpesAtName() {
        Refund refund = refundFixture();
        refund.setStatus(null);
        when(useCase.processRefund(REFUND_ID)).thenReturn(refund);

        assertThrows(NullPointerException.class, () -> controller.processRefund(REFUND_ID));
    }

    @Test
    void useCaseExceptionPropagatesSameInstanceProcessRefund() {
        RuntimeException boom = new RuntimeException("db down");
        doThrow(boom).when(useCase).processRefund(any());

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> controller.processRefund(REFUND_ID));
        assertSame(boom, thrown);
    }
}
