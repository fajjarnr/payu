package id.payu.billing.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.billing.application.service.PaymentService;
import id.payu.billing.domain.model.BillPayment;
import id.payu.billing.domain.model.BillerType;
import id.payu.billing.domain.model.PaymentStatus;
import id.payu.billing.exception.TopUpNotFoundException;
import id.payu.billing.interfaces.dto.TopUpRequest;
import id.payu.billing.interfaces.dto.TopUpResponse;
import id.payu.api.common.response.ApiResponse;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Plain-instantiation characterization of TopUpController body logic.
 *
 * <p>Delta over TopUpResourceTest (MockMvc @SpringBootTest: create-GOPAY
 * fields, validation, absent-404, providers list via HTTP) and
 * PaymentControllerTest twins in this loop (helpers are copy-pasted per
 * controller, so each site is pinned here in its own right): exact exception
 * messages/codes, mismatch ordering before idempotency extraction, blank
 * X-header quirk, per-site ownership (getTopUp delegates to
 * paymentService.getPayment), full TopUpResponse.from mapping incl. the
 * walletNumber <- customerId trap, direct-call bypasses. BYPASSED and NOT
 * claimed: @PreAuthorize, @Idempotent aspect, @Audited, @Valid, mocked
 * PaymentService surface (@CircuitBreaker/@Retry, @Transactional).
 */
class TopUpControllerTest {

    private TopUpController controller;
    private PaymentService service;

    private static final UUID TOPUP_ID = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");

    @BeforeEach
    void setUp() {
        service = mock(PaymentService.class);
        controller = new TopUpController(service);
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    private void setJwtUser(String accountIdClaim, String subject) {
        Jwt.Builder builder = Jwt.withTokenValue("token-value").header("alg", "none");
        if (subject != null) {
            builder.subject(subject);
        }
        if (accountIdClaim != null) {
            builder.claim("account_id", accountIdClaim);
        }
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(builder.build()));
    }

    private void setHeader(String name, String value) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(name, value);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    private BillPayment topupFixture(String accountId) {
        BillPayment payment = new BillPayment();
        payment.setId(TOPUP_ID);
        payment.setAccountId(accountId);
        payment.setReferenceNumber("REF-TOPUP-001");
        payment.setIdempotencyKey("idem-stored");
        payment.setBillerType(BillerType.GOPAY);
        payment.setCustomerId("wallet-distinct-0812");
        payment.setAmount(new BigDecimal("100000.00"));
        payment.setAdminFee(new BigDecimal("1000.00"));
        payment.setTotalAmount(new BigDecimal("101000.00"));
        payment.setStatus(PaymentStatus.COMPLETED);
        payment.setFailureReason("fail-detail");
        payment.setCreatedAt(LocalDateTime.of(2026, 3, 1, 8, 0));
        payment.setCompletedAt(LocalDateTime.of(2026, 3, 1, 9, 0));
        return payment;
    }

    private void assertTopupMapping(TopUpResponse r, String accountId) {
        assertEquals(TOPUP_ID, r.id());
        assertEquals("REF-TOPUP-001", r.referenceNumber());
        assertEquals(accountId, r.accountId());
        assertEquals("GOPAY", r.provider());
        assertEquals("Top-up GoPay", r.providerName());
        // trap: walletNumber is mapped from BillPayment.customerId, not a wallet field
        assertEquals("wallet-distinct-0812", r.walletNumber());
        assertEquals(new BigDecimal("100000.00"), r.amount());
        assertEquals(new BigDecimal("1000.00"), r.adminFee());
        assertEquals(new BigDecimal("101000.00"), r.totalAmount());
        assertEquals("COMPLETED", r.status());
        assertEquals("fail-detail", r.failureReason());
        assertEquals(LocalDateTime.of(2026, 3, 1, 8, 0), r.createdAt());
        assertEquals(LocalDateTime.of(2026, 3, 1, 9, 0), r.completedAt());
    }

    private TopUpRequest createRequest(String accountId) {
        return new TopUpRequest(accountId, "GOPAY", "081212345678", new BigDecimal("100000.00"));
    }

    // ---------- createTopUp ----------

    @Test
    void createMismatchNotFoundBeforeIdempotencyExtraction() {
        setJwtUser("acct-A", "acct-A");
        // NO request attributes: mismatch must win over missing-header IAE
        TopUpNotFoundException thrown = assertThrows(TopUpNotFoundException.class,
                () -> controller.createTopUp(createRequest("acct-B")));
        assertEquals("Unauthorized top-up attempt: account ownership mismatch", thrown.getMessage());
        assertEquals("BILL_TOPUP_404", thrown.getCode());
        verifyNoInteractions(service);
    }

    @Test
    void createHappyCaptorSameRequestAndXHeaderMapping() {
        setJwtUser("acct-A", "acct-A");
        setHeader("X-Idempotency-Key", "key-x1");
        TopUpRequest request = createRequest("acct-A");
        when(service.createTopUp(any(), eq("key-x1"))).thenReturn(topupFixture("acct-A"));

        ApiResponse<TopUpResponse> r = controller.createTopUp(request);

        assertTrue(r.isSuccess());
        assertTopupMapping(r.getData(), "acct-A");
        ArgumentCaptor<TopUpRequest> captor = ArgumentCaptor.forClass(TopUpRequest.class);
        verify(service).createTopUp(captor.capture(), eq("key-x1"));
        assertSame(request, captor.getValue());
    }

    @Test
    void createFallbackHeaderOnlyUsed() {
        setJwtUser("acct-A", "acct-A");
        setHeader("Idempotency-Key", "key-fb");
        when(service.createTopUp(any(), eq("key-fb"))).thenReturn(topupFixture("acct-A"));

        controller.createTopUp(createRequest("acct-A"));

        verify(service).createTopUp(any(), eq("key-fb"));
    }
    @Test
    void createBlankXHeaderWithFallbackPresentIAEQuirk() {
        setJwtUser("acct-A", "acct-A");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Idempotency-Key", " ");
        request.addHeader("Idempotency-Key", "key-fb");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> controller.createTopUp(createRequest("acct-A")));
        assertEquals("X-Idempotency-Key header is required", thrown.getMessage());
        verifyNoInteractions(service);
    }

    @Test
    void createNoRequestAttributesIAE() {
        setJwtUser("acct-A", "acct-A");

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> controller.createTopUp(createRequest("acct-A")));
        assertEquals("X-Idempotency-Key header is required", thrown.getMessage());
        verifyNoInteractions(service);
    }

    @Test
    void createNoAuthProceedsAnyAccountDirectCall() {
        setHeader("X-Idempotency-Key", "key-x1");
        when(service.createTopUp(any(), eq("key-x1"))).thenReturn(topupFixture("acct-B"));

        ApiResponse<TopUpResponse> r = controller.createTopUp(createRequest("acct-B"));

        assertTopupMapping(r.getData(), "acct-B");
        verify(service).createTopUp(any(), eq("key-x1"));
    }

    // ---------- getTopUp (delegates to getPayment) ----------

    @Test
    void getOwnedSuccessFullMappingUsesGetPaymentPort() {
        setJwtUser("acct-A", "acct-A");
        when(service.getPayment(TOPUP_ID)).thenReturn(Optional.of(topupFixture("acct-A")));

        ApiResponse<TopUpResponse> r = controller.getTopUp(TOPUP_ID);

        assertTrue(r.isSuccess());
        assertTopupMapping(r.getData(), "acct-A");
        verify(service).getPayment(TOPUP_ID);
    }

    @Test
    void getOtherOwnerTopUpNotFoundSameAsAbsent() {
        setJwtUser("acct-A", "acct-A");
        when(service.getPayment(TOPUP_ID)).thenReturn(Optional.of(topupFixture("acct-B")));

        TopUpNotFoundException thrown = assertThrows(TopUpNotFoundException.class,
                () -> controller.getTopUp(TOPUP_ID));
        assertEquals("Top-up not found", thrown.getMessage());
        assertEquals("BILL_TOPUP_404", thrown.getCode());
    }

    @Test
    void getAbsentTopUpNotFound() {
        setJwtUser("acct-A", "acct-A");
        when(service.getPayment(TOPUP_ID)).thenReturn(Optional.empty());

        TopUpNotFoundException thrown = assertThrows(TopUpNotFoundException.class,
                () -> controller.getTopUp(TOPUP_ID));
        assertEquals("Top-up not found", thrown.getMessage());
        assertEquals("BILL_TOPUP_404", thrown.getCode());
    }

    @Test
    void getNoAuthSkipsOwnershipSuccessOtherOwner() {
        when(service.getPayment(TOPUP_ID)).thenReturn(Optional.of(topupFixture("acct-B")));

        ApiResponse<TopUpResponse> r = controller.getTopUp(TOPUP_ID);

        assertTopupMapping(r.getData(), "acct-B");
    }

    @Test
    void getBlankClaimCompetingProvesNoSubjectFallback() {
        setJwtUser("", "acct-A");
        when(service.getPayment(TOPUP_ID)).thenReturn(Optional.of(topupFixture("acct-A")));

        assertThrows(TopUpNotFoundException.class, () -> controller.getTopUp(TOPUP_ID));
    }

    @Test
    void getNullAccountIdSkipsOwnershipSuccess() {
        setJwtUser("acct-A", "acct-A");
        when(service.getPayment(TOPUP_ID)).thenReturn(Optional.of(topupFixture(null)));

        ApiResponse<TopUpResponse> r = controller.getTopUp(TOPUP_ID);

        assertTrue(r.isSuccess());
        assertEquals(null, r.getData().accountId());
    }

    @Test
    void byReferenceOwnedSuccessAndOtherOwnerNotFound() {
        setJwtUser("acct-A", "acct-A");
        when(service.getPaymentByReference("REF-TOPUP-001"))
                .thenReturn(Optional.of(topupFixture("acct-A")));
        ApiResponse<TopUpResponse> ok = controller.getTopUpByReference("REF-TOPUP-001");
        assertTopupMapping(ok.getData(), "acct-A");

        when(service.getPaymentByReference("REF-TOPUP-002"))
                .thenReturn(Optional.of(topupFixture("acct-B")));
        TopUpNotFoundException thrown = assertThrows(TopUpNotFoundException.class,
                () -> controller.getTopUpByReference("REF-TOPUP-002"));
        assertEquals("Top-up not found", thrown.getMessage());
        assertEquals("BILL_TOPUP_404", thrown.getCode());
    }
}
