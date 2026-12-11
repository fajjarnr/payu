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
import id.payu.billing.domain.port.in.PaymentQueryUseCase;
import id.payu.billing.exception.PaymentNotFoundException;
import id.payu.billing.interfaces.dto.CreatePaymentRequest;
import id.payu.billing.interfaces.dto.PaymentResponse;
import id.payu.api.common.response.ApiResponse;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Plain-instantiation characterization of PaymentController body logic.
 *
 * <p>Delta over PaymentControllerContractTest (annotation), PaymentSecurityTest
 * (MockMvc owner-200/401/validation), PaymentControllerConcurrencyIdempotencyTest
 * (standalone MockMvc X-header happy/conflict), PaymentResourceTest (MockMvc
 * create fields + absent-404): exact exception messages/codes, extractor
 * quirks (blank claim verbatim, blank X-header blocks fallback), mismatch
 * ordering before idempotency extraction, history/byReference branches (no
 * prior coverage), full-field PaymentResponse.from mapping, direct-call
 * bypasses. BYPASSED and NOT claimed: @PreAuthorize, @Idempotent aspect,
 * @Audited, @Valid, and the mocked PaymentService surface (@CircuitBreaker/
 * @Retry fallbacks, @Transactional on history).
 */
class PaymentControllerTest {

    private PaymentController controller;
    private PaymentService service;

    private static final UUID PAYMENT_ID = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");

    @BeforeEach
    void setUp() {
        service = mock(PaymentService.class);
        controller = new PaymentController(service);
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    private void setJwtUser(String accountIdClaim, String subject) {
        Jwt.Builder builder = Jwt.withTokenValue("token-value").header("alg", "none").claim("iss", "https://idp.example/payu");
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

    private BillPayment paymentFixture(String accountId) {
        BillPayment payment = new BillPayment();
        payment.setId(PAYMENT_ID);
        payment.setAccountId(accountId);
        payment.setReferenceNumber("REF-PLN-001");
        payment.setIdempotencyKey("idem-stored");
        payment.setBillerType(BillerType.PLN);
        payment.setCustomerId("cust-pln-9001");
        payment.setAmount(new BigDecimal("150000.00"));
        payment.setAdminFee(new BigDecimal("2500.00"));
        payment.setTotalAmount(new BigDecimal("152500.00"));
        payment.setStatus(PaymentStatus.COMPLETED);
        payment.setFailureReason("fail-detail");
        payment.setCreatedAt(LocalDateTime.of(2026, 3, 1, 8, 0));
        payment.setCompletedAt(LocalDateTime.of(2026, 3, 1, 9, 0));
        return payment;
    }

    private void assertPaymentMapping(PaymentResponse r, String accountId) {
        assertEquals(PAYMENT_ID, r.id());
        assertEquals("REF-PLN-001", r.referenceNumber());
        assertEquals(accountId, r.accountId());
        assertEquals("PLN", r.billerCode());
        assertEquals("Listrik PLN", r.billerName());
        assertEquals("cust-pln-9001", r.customerId());
        assertEquals(new BigDecimal("150000.00"), r.amount());
        assertEquals(new BigDecimal("2500.00"), r.adminFee());
        assertEquals(new BigDecimal("152500.00"), r.totalAmount());
        assertEquals("COMPLETED", r.status());
        assertEquals("fail-detail", r.failureReason());
        assertEquals(LocalDateTime.of(2026, 3, 1, 8, 0), r.createdAt());
        assertEquals(LocalDateTime.of(2026, 3, 1, 9, 0), r.completedAt());
    }

    private CreatePaymentRequest createRequest(String accountId) {
        return new CreatePaymentRequest(accountId, "PLN", "cust-pln-9001", new BigDecimal("150000.00"));
    }

    // ---------- getPaymentHistory / extractUserId ----------

    @Test
    void historyNoAuthNotFoundBeforeService() {
        PaymentNotFoundException thrown = assertThrows(PaymentNotFoundException.class,
                () -> controller.getPaymentHistory(0, 20));
        assertEquals("Payment not found", thrown.getMessage());
        assertEquals("BILL_PAY_404", thrown.getCode());
        verifyNoInteractions(service);
    }

    @Test
    void historyNonJwtPrincipalNotFoundBeforeService() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("acct-string", null));

        PaymentNotFoundException thrown = assertThrows(PaymentNotFoundException.class,
                () -> controller.getPaymentHistory(0, 20));
        assertEquals("Payment not found", thrown.getMessage());
        verifyNoInteractions(service);
    }

    @Test
    void historyClaimWinsSubjectCaptorVerbatimAndDiscriminatorTotal() {
        setJwtUser("acct-claim", "acct-subject");
        when(service.getPaymentHistory("acct-claim", -1, 0)).thenReturn(
                new PaymentQueryUseCase.PaymentPage(
                        List.of(paymentFixture("acct-claim"), paymentFixture("acct-claim")), 25L));

        ApiResponse<Map<String, Object>> r = controller.getPaymentHistory(-1, 0);

        assertTrue(r.isSuccess());
        assertEquals(25L, r.getData().get("totalElements"));
        @SuppressWarnings("unchecked")
        List<PaymentResponse> content = (List<PaymentResponse>) r.getData().get("content");
        assertEquals(2, content.size());
        assertPaymentMapping(content.get(0), "acct-claim");
        verify(service).getPaymentHistory(eq("acct-claim"), eq(-1), eq(0));
    }

    @Test
    void historyNullClaimFallsToSubject() {
        setJwtUser(null, "acct-subject");
        when(service.getPaymentHistory("acct-subject", 0, 20)).thenReturn(
                new PaymentQueryUseCase.PaymentPage(List.of(), 0L));

        controller.getPaymentHistory(0, 20);

        verify(service).getPaymentHistory(eq("acct-subject"), eq(0), eq(20));
    }

    @Test
    void historyBlankClaimVerbatimNoSubjectFallback() {
        setJwtUser("", "acct-subject");
        when(service.getPaymentHistory("", 0, 20)).thenReturn(
                new PaymentQueryUseCase.PaymentPage(List.of(), 0L));

        controller.getPaymentHistory(0, 20);

        verify(service).getPaymentHistory(eq(""), eq(0), eq(20));
    }

    @Test
    void historyBothNullClaimAndSubjectNotFoundBeforeService() {
        setJwtUser(null, null);

        assertThrows(PaymentNotFoundException.class, () -> controller.getPaymentHistory(0, 20));
        verifyNoInteractions(service);
    }

    // ---------- createPayment / idempotency key ----------

    @Test
    void createMismatchNotFoundBeforeIdempotencyExtraction() {
        setJwtUser("acct-A", "acct-A");
        // deliberately NO request attributes: mismatch must win over missing-header IAE
        PaymentNotFoundException thrown = assertThrows(PaymentNotFoundException.class,
                () -> controller.createPayment(createRequest("acct-B")));
        assertEquals("Unauthorized payment attempt: account ownership mismatch", thrown.getMessage());
        assertEquals("BILL_PAY_404", thrown.getCode());
        verifyNoInteractions(service);
    }

    @Test
    void createHappyCaptorSameRequestAndXHeaderMapping() {
        setJwtUser("acct-A", "acct-A");
        setHeader("X-Idempotency-Key", "key-x1");
        CreatePaymentRequest request = createRequest("acct-A");
        when(service.createPayment(any(), eq("key-x1"))).thenReturn(paymentFixture("acct-A"));

        ApiResponse<PaymentResponse> r = controller.createPayment(request);

        assertTrue(r.isSuccess());
        assertPaymentMapping(r.getData(), "acct-A");
        ArgumentCaptor<CreatePaymentRequest> captor = ArgumentCaptor.forClass(CreatePaymentRequest.class);
        verify(service).createPayment(captor.capture(), eq("key-x1"));
        assertSame(request, captor.getValue());
    }

    @Test
    void createFallbackHeaderOnlyUsed() {
        setJwtUser("acct-A", "acct-A");
        setHeader("Idempotency-Key", "key-fb");
        when(service.createPayment(any(), eq("key-fb"))).thenReturn(paymentFixture("acct-A"));

        controller.createPayment(createRequest("acct-A"));

        verify(service).createPayment(any(), eq("key-fb"));
    }

    @Test
    void createBothHeadersXWinsCompeting() {
        setJwtUser("acct-A", "acct-A");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Idempotency-Key", "key-x");
        request.addHeader("Idempotency-Key", "key-fb");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        when(service.createPayment(any(), eq("key-x"))).thenReturn(paymentFixture("acct-A"));

        controller.createPayment(createRequest("acct-A"));

        verify(service).createPayment(any(), eq("key-x"));
    }

    @Test
    void createBlankXHeaderWithFallbackPresentIAEQuirk() {
        setJwtUser("acct-A", "acct-A");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Idempotency-Key", " ");
        request.addHeader("Idempotency-Key", "key-fb");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> controller.createPayment(createRequest("acct-A")));
        assertEquals("X-Idempotency-Key header is required", thrown.getMessage());
        verifyNoInteractions(service);
    }

    @Test
    void createNoRequestAttributesIAE() {
        setJwtUser("acct-A", "acct-A");

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> controller.createPayment(createRequest("acct-A")));
        assertEquals("X-Idempotency-Key header is required", thrown.getMessage());
        verifyNoInteractions(service);
    }

    @Test
    void createNoAuthProceedsAnyAccountDirectCall() {
        setHeader("X-Idempotency-Key", "key-x1");
        when(service.createPayment(any(), eq("key-x1"))).thenReturn(paymentFixture("acct-B"));

        ApiResponse<PaymentResponse> r = controller.createPayment(createRequest("acct-B"));

        assertPaymentMapping(r.getData(), "acct-B");
        verify(service).createPayment(any(), eq("key-x1"));
    }

    // ---------- getPayment / getPaymentByReference ownership ----------

    @Test
    void getOwnedSuccessFullMapping() {
        setJwtUser("acct-A", "acct-A");
        when(service.getPayment(PAYMENT_ID)).thenReturn(Optional.of(paymentFixture("acct-A")));

        ApiResponse<PaymentResponse> r = controller.getPayment(PAYMENT_ID);

        assertTrue(r.isSuccess());
        assertPaymentMapping(r.getData(), "acct-A");
    }

    @Test
    void getOtherOwnerNotFoundSameMessageAndCodeAsAbsent() {
        setJwtUser("acct-A", "acct-A");
        when(service.getPayment(PAYMENT_ID)).thenReturn(Optional.of(paymentFixture("acct-B")));

        PaymentNotFoundException thrown = assertThrows(PaymentNotFoundException.class,
                () -> controller.getPayment(PAYMENT_ID));
        assertEquals("Payment not found", thrown.getMessage());
        assertEquals("BILL_PAY_404", thrown.getCode());
    }

    @Test
    void getAbsentNotFound() {
        setJwtUser("acct-A", "acct-A");
        when(service.getPayment(PAYMENT_ID)).thenReturn(Optional.empty());

        PaymentNotFoundException thrown = assertThrows(PaymentNotFoundException.class,
                () -> controller.getPayment(PAYMENT_ID));
        assertEquals("Payment not found", thrown.getMessage());
        assertEquals("BILL_PAY_404", thrown.getCode());
    }

    @Test
    void getNoAuthSkipsOwnershipSuccessOtherOwner() {
        when(service.getPayment(PAYMENT_ID)).thenReturn(Optional.of(paymentFixture("acct-B")));

        ApiResponse<PaymentResponse> r = controller.getPayment(PAYMENT_ID);

        assertPaymentMapping(r.getData(), "acct-B");
    }

    @Test
    void getNullAccountIdSkipsOwnershipSuccess() {
        setJwtUser("acct-A", "acct-A");
        when(service.getPayment(PAYMENT_ID)).thenReturn(Optional.of(paymentFixture(null)));

        ApiResponse<PaymentResponse> r = controller.getPayment(PAYMENT_ID);

        assertTrue(r.isSuccess());
        assertEquals(null, r.getData().accountId());
    }

    @Test
    void getBlankClaimCompetingProvesNoSubjectFallback() {
        setJwtUser("", "acct-A");
        when(service.getPayment(PAYMENT_ID)).thenReturn(Optional.of(paymentFixture("acct-A")));

        assertThrows(PaymentNotFoundException.class, () -> controller.getPayment(PAYMENT_ID));
    }

    @Test
    void byReferenceOwnedSuccessAndOtherOwnerNotFound() {
        setJwtUser("acct-A", "acct-A");
        when(service.getPaymentByReference("REF-PLN-001"))
                .thenReturn(Optional.of(paymentFixture("acct-A")));
        ApiResponse<PaymentResponse> ok = controller.getPaymentByReference("REF-PLN-001");
        assertPaymentMapping(ok.getData(), "acct-A");

        when(service.getPaymentByReference("REF-PLN-002"))
                .thenReturn(Optional.of(paymentFixture("acct-B")));
        PaymentNotFoundException thrown = assertThrows(PaymentNotFoundException.class,
                () -> controller.getPaymentByReference("REF-PLN-002"));
        assertEquals("Payment not found", thrown.getMessage());
        assertEquals("BILL_PAY_404", thrown.getCode());
    }
}
