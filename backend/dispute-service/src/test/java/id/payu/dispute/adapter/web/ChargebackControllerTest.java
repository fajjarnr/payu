package id.payu.dispute.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.dispute.domain.model.Chargeback;
import id.payu.dispute.domain.model.ChargebackStatus;
import id.payu.dispute.domain.port.in.ChargebackUseCase;
import id.payu.dispute.interfaces.dto.ChargebackResponse;
import id.payu.dispute.interfaces.dto.CreateChargebackRequest;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Plain-instantiation characterization of ChargebackController (dispute-service).
 *
 * <p>No prior controller test exists (domain ChargebackTest covers the
 * aggregate). Raw ResponseEntity bodies (no envelope, no BaseController).
 * Fixtures are builder-built with ALL ten mapped fields set to distinct
 * literals (from() NPEs on null status — fixture-reachable only, domain
 * create/transitions always set it). Null-body submit/reject NPE before the
 * useCase calls are DIRECT-CALL pins: missing bodies are rejected by Spring
 * @RequestBody handling over HTTP, and the domain layer itself rejects
 * null/blank schemeCaseId/rejectionReason behind the mock — production
 * acceptance of null is NOT claimed. getByCustomer port method has no
 * endpoint (bypassed). BYPASSED: @PreAuthorize, @Valid, binding.
 */
class ChargebackControllerTest {

    private ChargebackController controller;
    private ChargebackUseCase useCase;

    private static final UUID CB_ID = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
    private static final UUID TX_ID = UUID.fromString("7a1c9e24-5678-4def-abcd-0123456789ab");
    private static final UUID CUSTOMER_ID = UUID.fromString("1b2c3d4e-5678-4abc-9def-0123456789ab");
    private static final UUID MERCHANT_ID = UUID.fromString("6f6f6f6f-6666-4abc-9def-0123456789ab");

    @BeforeEach
    void setUp() {
        useCase = mock(ChargebackUseCase.class);
        controller = new ChargebackController(useCase);
    }

    private Chargeback chargebackFixture() {
        return Chargeback.builder()
                .id(CB_ID)
                .transactionId(TX_ID)
                .customerId(CUSTOMER_ID)
                .merchantId(MERCHANT_ID)
                .amount(new BigDecimal("150000.00"))
                .currency("USD")
                .reason("fraudulent transaction")
                .status(ChargebackStatus.SUBMITTED)
                .schemeCaseId("scheme-42")
                .rejectionReason("rejection-not-mapped")
                .createdAt(Instant.parse("2026-03-01T08:00:00Z"))
                .build();
    }

    private void assertMapping(ChargebackResponse r) {
        assertEquals(CB_ID, r.getId());
        assertEquals(TX_ID, r.getTransactionId());
        assertEquals(CUSTOMER_ID, r.getCustomerId());
        assertEquals(MERCHANT_ID, r.getMerchantId());
        assertEquals(new BigDecimal("150000.00"), r.getAmount());
        assertEquals("USD", r.getCurrency());
        assertEquals("fraudulent transaction", r.getReason());
        assertEquals("SUBMITTED", r.getStatus());
        assertEquals("scheme-42", r.getSchemeCaseId());
        assertEquals(Instant.parse("2026-03-01T08:00:00Z"), r.getCreatedAt());
    }

    @Test
    void create201Eq6MappingNoLocation() {
        CreateChargebackRequest req = new CreateChargebackRequest();
        req.setTransactionId(TX_ID);
        req.setCustomerId(CUSTOMER_ID);
        req.setMerchantId(MERCHANT_ID);
        req.setAmount(new BigDecimal("150000.00"));
        req.setCurrency("USD");
        req.setReason("fraudulent transaction");
        when(useCase.create(eq(TX_ID), eq(CUSTOMER_ID), eq(MERCHANT_ID),
                eq(new BigDecimal("150000.00")), eq("USD"), eq("fraudulent transaction")))
                .thenReturn(chargebackFixture());

        ResponseEntity<ChargebackResponse> r = controller.create(req);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertNull(r.getHeaders().getLocation());
        assertMapping(r.getBody());
    }

    @Test
    void submitSchemeCaseIdVerbatimEq() {
        when(useCase.submit(CB_ID, "scheme-99")).thenReturn(chargebackFixture());

        ResponseEntity<ChargebackResponse> r = controller.submit(CB_ID, Map.of("schemeCaseId", "scheme-99"));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertMapping(r.getBody());
        verify(useCase).submit(CB_ID, "scheme-99");
    }

    @Test
    void submitMissingKeyForwardsNull() {
        when(useCase.submit(eq(CB_ID), eq(null))).thenReturn(chargebackFixture());

        controller.submit(CB_ID, Map.of("other", "x"));

        verify(useCase).submit(eq(CB_ID), eq(null));
    }

    @Test
    void submitNullBodyNpeBeforeUseCaseDirectCallOnly() {
        assertThrows(NullPointerException.class, () -> controller.submit(CB_ID, null));
        verifyNoInteractions(useCase);
    }

    @Test
    void rejectReasonVerbatimEq() {
        when(useCase.reject(CB_ID, "insufficient evidence")).thenReturn(chargebackFixture());

        ResponseEntity<ChargebackResponse> r =
                controller.reject(CB_ID, Map.of("rejectionReason", "insufficient evidence"));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        // rejectionReason itself is unmapped on the response; captor is the only proof
        assertMapping(r.getBody());
        verify(useCase).reject(CB_ID, "insufficient evidence");
    }

    @Test
    void rejectMissingKeyForwardsNull() {
        when(useCase.reject(eq(CB_ID), eq(null))).thenReturn(chargebackFixture());

        controller.reject(CB_ID, Map.of());

        verify(useCase).reject(eq(CB_ID), eq(null));
    }

    @Test
    void rejectNullBodyNpeBeforeUseCaseDirectCallOnly() {
        assertThrows(NullPointerException.class, () -> controller.reject(CB_ID, null));
        verifyNoInteractions(useCase);
    }

    @Test
    void lifecycleVerbatimEqOk200Each() {
        when(useCase.startReview(CB_ID)).thenReturn(chargebackFixture());
        ResponseEntity<ChargebackResponse> review = controller.startReview(CB_ID);
        assertEquals(HttpStatus.OK, review.getStatusCode());
        assertMapping(review.getBody());
        verify(useCase).startReview(CB_ID);

        when(useCase.accept(CB_ID)).thenReturn(chargebackFixture());
        ResponseEntity<ChargebackResponse> accept = controller.accept(CB_ID);
        assertEquals(HttpStatus.OK, accept.getStatusCode());
        assertMapping(accept.getBody());
        verify(useCase).accept(CB_ID);

        when(useCase.reverse(CB_ID)).thenReturn(chargebackFixture());
        ResponseEntity<ChargebackResponse> reverse = controller.reverse(CB_ID);
        assertEquals(HttpStatus.OK, reverse.getStatusCode());
        assertMapping(reverse.getBody());
        verify(useCase).reverse(CB_ID);

        when(useCase.close(CB_ID)).thenReturn(chargebackFixture());
        ResponseEntity<ChargebackResponse> close = controller.close(CB_ID);
        assertEquals(HttpStatus.OK, close.getStatusCode());
        assertMapping(close.getBody());
        verify(useCase).close(CB_ID);
    }

    @Test
    void getPresentOkMapping() {
        when(useCase.getById(CB_ID)).thenReturn(Optional.of(chargebackFixture()));

        ResponseEntity<ChargebackResponse> r = controller.getById(CB_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertMapping(r.getBody());
    }

    @Test
    void getAbsentRaw404NullBody() {
        when(useCase.getById(CB_ID)).thenReturn(Optional.empty());

        ResponseEntity<ChargebackResponse> r = controller.getById(CB_ID);

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertNull(r.getBody());
    }

    @Test
    void getAllNullStatusUsesGetAllBranch() {
        when(useCase.getAll()).thenReturn(List.of(chargebackFixture()));

        ResponseEntity<List<ChargebackResponse>> r = controller.getAll(null);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(1, r.getBody().size());
        assertMapping(r.getBody().get(0));
        verify(useCase).getAll();
        verify(useCase, never()).getByStatus(any());
    }

    @Test
    void getAllEmptyStatusVerbatimToGetByStatus() {
        when(useCase.getByStatus("")).thenReturn(List.of());

        ResponseEntity<List<ChargebackResponse>> r = controller.getAll("");

        assertEquals(0, r.getBody().size());
        verify(useCase).getByStatus("");
        verify(useCase, never()).getAll();
    }

    @Test
    void getAllBlankStatusVerbatimNoTrim() {
        when(useCase.getByStatus(" ")).thenReturn(List.of());

        controller.getAll(" ");

        verify(useCase).getByStatus(" ");
        verify(useCase, never()).getAll();
    }

    @Test
    void getAllNormalStatusMappingTwoDistinct() {
        Chargeback second = chargebackFixture();
        second.setId(UUID.fromString("4a9c2b6c-1234-4abc-9def-0123456789ab"));
        second.setStatus(ChargebackStatus.REJECTED);
        when(useCase.getByStatus("REJECTED")).thenReturn(List.of(chargebackFixture(), second));

        ResponseEntity<List<ChargebackResponse>> r = controller.getAll("REJECTED");

        assertEquals(2, r.getBody().size());
        assertMapping(r.getBody().get(0));
        assertEquals("REJECTED", r.getBody().get(1).getStatus());
        assertEquals(second.getId(), r.getBody().get(1).getId());
        verify(useCase, never()).getAll();
    }
}
