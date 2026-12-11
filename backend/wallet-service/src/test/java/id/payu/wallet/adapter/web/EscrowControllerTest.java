package id.payu.wallet.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.api.common.response.ApiResponse;
import id.payu.wallet.domain.model.EscrowStatus;
import id.payu.wallet.domain.model.EscrowTransaction;
import id.payu.wallet.domain.port.in.EscrowUseCase;
import id.payu.wallet.interfaces.dto.CreateEscrowRequest;
import id.payu.wallet.interfaces.dto.EscrowResponse;
import id.payu.wallet.interfaces.dto.RefundEscrowRequest;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Plain-instantiation characterization of EscrowController (wallet-service).
 *
 * <p>No prior Escrow controller test exists. Wallet BaseController.okList is a
 * plain ok() delegate (no pagination/total); MetaInfo requestId is random
 * ("req-" prefix only is pinned). BYPASSED and NOT claimed: @PreAuthorize,
 * @Idempotent aspect, @Audited, @Valid. maskId is log-only and not asserted.
 * EscrowResponse.from dereferences status.name() and amount via
 * getNetAmount() unguarded — the null-status pin is fixture-reachable only.
 */
class EscrowControllerTest {

    private EscrowController controller;
    private EscrowUseCase useCase;

    private static final UUID ESCROW_ID = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
    private static final UUID ESCROW_ID_2 = UUID.fromString("4a9c2b6c-1234-4abc-9def-0123456789ab");

    @BeforeEach
    void setUp() {
        useCase = mock(EscrowUseCase.class);
        controller = new EscrowController(useCase);
    }

    private EscrowTransaction escrowFixture() {
        EscrowTransaction escrow = new EscrowTransaction();
        escrow.setId(ESCROW_ID);
        escrow.setBuyerAccountId("buyer-acct-1");
        escrow.setSellerAccountId("seller-acct-2");
        escrow.setPartnerId("partner-3");
        escrow.setAmount(new BigDecimal("100000.00"));
        escrow.setFeeAmount(new BigDecimal("2500.00"));
        escrow.setCurrency("USD");
        escrow.setStatus(EscrowStatus.HELD);
        escrow.setExternalReferenceId("ext-ref-9");
        escrow.setDescription("marketplace order");
        escrow.setReservationId("reservation-not-in-response");
        escrow.setExpiresAt(LocalDateTime.of(2026, 3, 3, 8, 0));
        escrow.setHeldAt(LocalDateTime.of(2026, 3, 1, 8, 0));
        escrow.setReleasedAt(LocalDateTime.of(2026, 3, 1, 9, 0));
        escrow.setSettledAt(LocalDateTime.of(2026, 3, 1, 10, 0));
        escrow.setRefundedAt(LocalDateTime.of(2026, 3, 1, 11, 0));
        escrow.setRefundReason("refund-reason-x");
        escrow.setCreatedAt(LocalDateTime.of(2026, 3, 1, 7, 0));
        escrow.setUpdatedAt(LocalDateTime.of(2026, 3, 1, 12, 0));
        return escrow;
    }

    private void assertEnvelope(ApiResponse<?> body) {
        assertTrue(body.isSuccess());
        assertNull(body.getError());
        assertNull(body.getPagination());
        assertNotNull(body.getMeta());
        assertTrue(body.getMeta().getRequestId().startsWith("req-"));
    }

    private void assertEscrowMapping(EscrowResponse r) {
        assertEquals(ESCROW_ID, r.getId());
        assertEquals("buyer-acct-1", r.getBuyerAccountId());
        assertEquals("seller-acct-2", r.getSellerAccountId());
        assertEquals("partner-3", r.getPartnerId());
        assertEquals(new BigDecimal("100000.00"), r.getAmount());
        assertEquals(new BigDecimal("2500.00"), r.getFeeAmount());
        // independently computed literal: 100000.00 - 2500.00
        assertEquals(new BigDecimal("97500.00"), r.getNetAmount());
        assertEquals("USD", r.getCurrency());
        assertEquals("HELD", r.getStatus());
        assertEquals("ext-ref-9", r.getExternalReferenceId());
        assertEquals("marketplace order", r.getDescription());
        assertEquals(LocalDateTime.of(2026, 3, 3, 8, 0), r.getExpiresAt());
        assertEquals(LocalDateTime.of(2026, 3, 1, 8, 0), r.getHeldAt());
        assertEquals(LocalDateTime.of(2026, 3, 1, 9, 0), r.getReleasedAt());
        assertEquals(LocalDateTime.of(2026, 3, 1, 10, 0), r.getSettledAt());
        assertEquals(LocalDateTime.of(2026, 3, 1, 11, 0), r.getRefundedAt());
        assertEquals("refund-reason-x", r.getRefundReason());
        assertEquals(LocalDateTime.of(2026, 3, 1, 7, 0), r.getCreatedAt());
    }

    @Test
    void createHappy9ArgsEqStub201LocationAndMapping() {
        CreateEscrowRequest request = new CreateEscrowRequest("buyer-acct-1", "seller-acct-2", "partner-3",
                new BigDecimal("100000.00"), new BigDecimal("2500.00"), "USD", "ext-ref-9",
                "marketplace order", 48);
        when(useCase.createAndHoldEscrow(eq("buyer-acct-1"), eq("seller-acct-2"), eq("partner-3"),
                eq(new BigDecimal("100000.00")), eq(new BigDecimal("2500.00")), eq("USD"),
                eq("ext-ref-9"), eq("marketplace order"), eq(48)))
                .thenReturn(escrowFixture());

        ResponseEntity<ApiResponse<EscrowResponse>> r = controller.createEscrow(request);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals("/api/v1/escrow/" + ESCROW_ID, r.getHeaders().getLocation().getPath());
        assertEnvelope(r.getBody());
        assertEscrowMapping(r.getBody().getData());
        verify(useCase).createAndHoldEscrow(eq("buyer-acct-1"), eq("seller-acct-2"), eq("partner-3"),
                eq(new BigDecimal("100000.00")), eq(new BigDecimal("2500.00")), eq("USD"),
                eq("ext-ref-9"), eq("marketplace order"), eq(48));
    }

    @Test
    void releaseOkMapping() {
        when(useCase.releaseEscrow(ESCROW_ID)).thenReturn(escrowFixture());

        ResponseEntity<ApiResponse<EscrowResponse>> r = controller.releaseEscrow(ESCROW_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEnvelope(r.getBody());
        assertEscrowMapping(r.getBody().getData());
        verify(useCase).releaseEscrow(ESCROW_ID);
    }

    @Test
    void settleOkEnvelopeAndMapping() {
        when(useCase.settleEscrow(ESCROW_ID)).thenReturn(escrowFixture());

        ResponseEntity<ApiResponse<EscrowResponse>> r = controller.settleEscrow(ESCROW_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEnvelope(r.getBody());
        assertEscrowMapping(r.getBody().getData());
        verify(useCase).settleEscrow(ESCROW_ID);
    }

    @Test
    void refundReasonVerbatimEnvelopeAndMapping() {
        when(useCase.refundEscrow(ESCROW_ID, "buyer cancelled")).thenReturn(escrowFixture());

        ResponseEntity<ApiResponse<EscrowResponse>> r =
                controller.refundEscrow(ESCROW_ID, new RefundEscrowRequest("buyer cancelled"));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEnvelope(r.getBody());
        assertEscrowMapping(r.getBody().getData());
        verify(useCase).refundEscrow(ESCROW_ID, "buyer cancelled");
    }

    @Test
    void getOkMapping() {
        when(useCase.getEscrow(ESCROW_ID)).thenReturn(escrowFixture());

        ResponseEntity<ApiResponse<EscrowResponse>> r = controller.getEscrow(ESCROW_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEscrowMapping(r.getBody().getData());
        verify(useCase).getEscrow(ESCROW_ID);
    }

    @Test
    void getNullFeeNetAmountEqualsAmount() {
        EscrowTransaction fixture = escrowFixture();
        fixture.setFeeAmount(null);
        fixture.setAmount(new BigDecimal("80000.00"));
        when(useCase.getEscrow(ESCROW_ID)).thenReturn(fixture);

        EscrowResponse data = controller.getEscrow(ESCROW_ID).getBody().getData();

        assertNull(data.getFeeAmount());
        assertEquals(new BigDecimal("80000.00"), data.getNetAmount());
    }

    @Test
    void getNullStatusNpesAtFromName() {
        EscrowTransaction fixture = escrowFixture();
        fixture.setStatus(null);
        when(useCase.getEscrow(ESCROW_ID)).thenReturn(fixture);

        assertThrows(NullPointerException.class, () -> controller.getEscrow(ESCROW_ID));
    }

    @Test
    void byBuyerListMappingOkListSemantics() {
        EscrowTransaction second = escrowFixture();
        second.setId(ESCROW_ID_2);
        when(useCase.getEscrowsByBuyer("buyer-acct-1")).thenReturn(List.of(escrowFixture(), second));

        ResponseEntity<ApiResponse<List<EscrowResponse>>> r = controller.getEscrowsByBuyer("buyer-acct-1");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEnvelope(r.getBody());
        assertEquals(2, r.getBody().getData().size());
        assertEscrowMapping(r.getBody().getData().get(0));
        assertEquals(ESCROW_ID_2, r.getBody().getData().get(1).getId());
        verify(useCase).getEscrowsByBuyer("buyer-acct-1");
    }

    @Test
    void bySellerPerSite() {
        when(useCase.getEscrowsBySeller("seller-acct-2")).thenReturn(List.of(escrowFixture()));

        ResponseEntity<ApiResponse<List<EscrowResponse>>> r = controller.getEscrowsBySeller("seller-acct-2");

        assertEquals(1, r.getBody().getData().size());
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEnvelope(r.getBody());
        assertEscrowMapping(r.getBody().getData().get(0));
        verify(useCase).getEscrowsBySeller("seller-acct-2");
        verify(useCase, never()).getEscrowsByBuyer(any());
    }

    @Test
    void byPartnerPerSite() {
        when(useCase.getEscrowsByPartner("partner-3")).thenReturn(List.of());

        ResponseEntity<ApiResponse<List<EscrowResponse>>> r = controller.getEscrowsByPartner("partner-3");

        assertEquals(0, r.getBody().getData().size());
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEnvelope(r.getBody());
        assertNotNull(r.getBody().getData());
        verify(useCase).getEscrowsByPartner("partner-3");
    }

    @Test
    void byBuyerNullListFromUseCaseNpesAtStream() {
        when(useCase.getEscrowsByBuyer("buyer-acct-1")).thenReturn(null);

        assertThrows(NullPointerException.class, () -> controller.getEscrowsByBuyer("buyer-acct-1"));
    }

    @Test
    void useCaseExceptionPropagatesSameInstanceGet() {
        RuntimeException boom = new RuntimeException("db down");
        doThrow(boom).when(useCase).getEscrow(any());

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> controller.getEscrow(ESCROW_ID));
        assertSame(boom, thrown);
    }
}
