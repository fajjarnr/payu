package id.payu.lending.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.api.common.response.ApiResponse;
import id.payu.lending.application.service.InstallmentService;
import id.payu.lending.application.service.LendingApplicationService;
 import id.payu.lending.application.security.LendingSecurityService;
import id.payu.lending.application.service.LoanManagementService;
import id.payu.lending.application.service.LoanPreApprovalService;
import id.payu.lending.application.service.PayLaterTransactionService;
import id.payu.lending.domain.model.CheckoutStatus;
import id.payu.lending.domain.model.CreditScore;
import id.payu.lending.domain.model.InstallmentCheckout;
import id.payu.lending.domain.model.InstallmentOption;
import id.payu.lending.domain.model.Loan;
import id.payu.lending.domain.model.LoanPreApproval;
import id.payu.lending.domain.model.LoanType;
import id.payu.lending.domain.model.PayLater;
import id.payu.lending.domain.model.PayLaterTransaction;
import id.payu.lending.domain.model.RepaymentSchedule;
import id.payu.lending.interfaces.dto.InstallmentCheckoutRequest;
import id.payu.lending.interfaces.dto.InstallmentCheckoutResponse;
import id.payu.lending.interfaces.dto.LoanApplicationCommand;
import id.payu.lending.interfaces.dto.LoanApplicationRequest;
import id.payu.lending.interfaces.dto.LoanPreApprovalRequest;
import id.payu.lending.interfaces.dto.LoanPreApprovalResponse;
import id.payu.lending.interfaces.dto.PayLaterLimitRequest;
import id.payu.lending.interfaces.dto.PayLaterPaymentRequest;
import id.payu.lending.interfaces.dto.PayLaterPurchaseRequest;
import id.payu.lending.interfaces.dto.RepaymentRequest;
import id.payu.lending.interfaces.dto.TenorOptionResponse;
import id.payu.lending.interfaces.dto.TenorOptionsRequest;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Characterization of LendingController (lending-service, 521L).
 *
 * <p>Plain instantiation with six mocked services; identity arrives as a
 * {@link Principal} parameter (UUID.fromString(name) at seven sites).
 * Bypassed container surface (not claimed): @PreAuthorize SpEL ownership
 * checks (bean lendingSecurityService is never referenced in the body),
 * @Idempotent, @Audited, @Valid, parameter binding.
 *
 * <p>Pinned quirks: (1) all seven Optional endpoints return a RAW empty-body
 * 404 (ResponseEntity.notFound().build()), not the BaseController envelope.
 * (2) applyLoan is async: a failed future — or a successful future whose
 * thenApply hits ServletUriComponentsBuilder without a bound request —
 * becomes 500 LENDING_001 via exceptionally; the 30s orTimeout is not
 * pinned (would cost 30s). (3) Identity substitution: tenor/checkout/
 * pre-approval requests CARRY a client userId that the controller discards
 * in favor of the parsed principal (competing fixtures pin this);
 * LoanApplicationCommand carries none. (4) activate/calculate mismatch
 * throws AccessDeniedException with exact messages; uppercase-UUID
 * principal names are accepted (UUID.fromString is case-insensitive).
 * Request context is bound per-test only for the six builder sites.
 */
class LendingControllerTest {

    private LendingController controller;
    private LendingApplicationService lendingService;
    private LoanManagementService loanManagementService;
    private PayLaterTransactionService payLaterService;
    private LoanPreApprovalService preApprovalService;
    private InstallmentService installmentService;

    private static final UUID AUTH = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
    private static final UUID OTHER = UUID.fromString("7a1c9e24-5678-4def-abcd-0123456789ab");
    private static final UUID LOAN_ID = UUID.fromString("1b2c3d4e-5678-4abc-9def-0123456789ab");
    private static final UUID SCHEDULE_ID = UUID.fromString("9e8d7c6b-5432-4fed-cba9-876543210fed");

    @BeforeEach
    void setUp() {
        lendingService = mock(LendingApplicationService.class);
        loanManagementService = mock(LoanManagementService.class);
        payLaterService = mock(PayLaterTransactionService.class);
        preApprovalService = mock(LoanPreApprovalService.class);
        LendingSecurityService securityService = mock(LendingSecurityService.class);
        installmentService = mock(InstallmentService.class);
        controller = new LendingController(lendingService, loanManagementService, payLaterService,
                preApprovalService, securityService, installmentService);
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    private Principal principal(UUID userId) {
        return () -> userId.toString();
    }

    private void bind(String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", uri);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    private Loan loanFixture() {
        Loan loan = new Loan();
        loan.setId(LOAN_ID);
        return loan;
    }

    // ---------- status ----------

    @Test
    void lendingStatusLiteralMap() {
        ResponseEntity<ApiResponse<Map<String, Object>>> r = controller.getLendingStatus();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(Map.of("service", "lending-service", "status", "UP", "version", "1.0.0"),
                r.getBody().getData());
    }

    // ---------- applyLoan ----------

    private LoanApplicationCommand loanCommand() {
        return new LoanApplicationCommand("EXT-1", LoanType.PERSONAL_LOAN,
                new BigDecimal("5000000.00"), 12, "renovation");
    }

    @Test
    void applyLoanBoundHappy201LocationSecuredRequestEquality() {
        bind("/api/v1/lending/loans");
        LoanApplicationCommand command = loanCommand();
        Loan loan = loanFixture();
        when(lendingService.applyLoan(any(LoanApplicationRequest.class)))
                .thenReturn(CompletableFuture.completedFuture(loan));

        ResponseEntity<ApiResponse<Loan>> r = controller.applyLoan(command, principal(AUTH)).join();

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertSame(loan, r.getBody().getData());
        assertEquals("/api/v1/lending/loans/" + LOAN_ID, r.getHeaders().getLocation().getPath());
        ArgumentCaptor<LoanApplicationRequest> captor = ArgumentCaptor.forClass(LoanApplicationRequest.class);
        verify(lendingService).applyLoan(captor.capture());
        assertEquals(new LoanApplicationRequest(AUTH, "EXT-1", LoanType.PERSONAL_LOAN,
                new BigDecimal("5000000.00"), 12, "renovation"), captor.getValue());
    }

    @Test
    void applyLoanUnboundContextBecomes500Lending001() {
        Loan loan = loanFixture();
        when(lendingService.applyLoan(any(LoanApplicationRequest.class)))
                .thenReturn(CompletableFuture.completedFuture(loan));

        ResponseEntity<ApiResponse<Loan>> r = controller.applyLoan(loanCommand(), principal(AUTH)).join();

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, r.getStatusCode());
        assertEquals("LENDING_001", r.getBody().getError().getCode());
        assertEquals("Error processing loan application", r.getBody().getError().getMessage());
    }

    @Test
    void applyLoanFailedFutureBecomes500Lending001() {
        bind("/api/v1/lending/loans");
        when(lendingService.applyLoan(any(LoanApplicationRequest.class)))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("db down")));

        ResponseEntity<ApiResponse<Loan>> r = controller.applyLoan(loanCommand(), principal(AUTH)).join();

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, r.getStatusCode());
        assertEquals("LENDING_001", r.getBody().getError().getCode());
    }

    @Test
    void applyLoanNullPrincipalNpeServiceNever() {
        assertThrows(NullPointerException.class, () -> controller.applyLoan(loanCommand(), null));
        verify(lendingService, never()).applyLoan(any());
    }

    @Test
    void applyLoanNonUuidPrincipalIAEServiceNever() {
        assertThrows(IllegalArgumentException.class,
                () -> controller.applyLoan(loanCommand(), () -> "not-a-uuid"));
        verify(lendingService, never()).applyLoan(any());
    }

    // ---------- Optional present/absent (raw empty 404) ----------

    @Test
    void getLoanPresentSameAbsentRawEmpty404() {
        Loan loan = loanFixture();
        when(lendingService.getLoanById(LOAN_ID)).thenReturn(Optional.of(loan));
        ResponseEntity<ApiResponse<Loan>> present = controller.getLoan(LOAN_ID);
        assertEquals(HttpStatus.OK, present.getStatusCode());
        assertSame(loan, present.getBody().getData());

        when(lendingService.getLoanById(LOAN_ID)).thenReturn(Optional.empty());
        ResponseEntity<ApiResponse<Loan>> absent = controller.getLoan(LOAN_ID);
        assertEquals(HttpStatus.NOT_FOUND, absent.getStatusCode());
        assertNull(absent.getBody());
    }

    @Test
    void getRepaymentSchedulePresentSameAbsentRawEmpty404() {
        RepaymentSchedule schedule = new RepaymentSchedule();
        when(loanManagementService.getRepaymentSchedule(SCHEDULE_ID)).thenReturn(Optional.of(schedule));
        assertSame(schedule, controller.getRepaymentSchedule(SCHEDULE_ID).getBody().getData());

        when(loanManagementService.getRepaymentSchedule(SCHEDULE_ID)).thenReturn(Optional.empty());
        ResponseEntity<ApiResponse<RepaymentSchedule>> absent = controller.getRepaymentSchedule(SCHEDULE_ID);
        assertEquals(HttpStatus.NOT_FOUND, absent.getStatusCode());
        assertNull(absent.getBody());
    }

    @Test
    void getPayLaterPresentSameAbsentRawEmpty404() {
        PayLater payLater = new PayLater();
        when(lendingService.getPayLaterByUserId(AUTH)).thenReturn(Optional.of(payLater));
        assertSame(payLater, controller.getPayLater(AUTH).getBody().getData());

        when(lendingService.getPayLaterByUserId(AUTH)).thenReturn(Optional.empty());
        ResponseEntity<ApiResponse<PayLater>> absent = controller.getPayLater(AUTH);
        assertEquals(HttpStatus.NOT_FOUND, absent.getStatusCode());
        assertNull(absent.getBody());
    }

    @Test
    void getMyCreditScoreParsesPrincipalPresentAndAbsent() {
        CreditScore score = new CreditScore();
        when(lendingService.getCreditScoreByUserId(AUTH)).thenReturn(Optional.of(score));
        assertSame(score, controller.getMyCreditScore(principal(AUTH)).getBody().getData());
        verify(lendingService).getCreditScoreByUserId(AUTH);

        when(lendingService.getCreditScoreByUserId(AUTH)).thenReturn(Optional.empty());
        ResponseEntity<ApiResponse<CreditScore>> absent = controller.getMyCreditScore(principal(AUTH));
        assertEquals(HttpStatus.NOT_FOUND, absent.getStatusCode());
        assertNull(absent.getBody());
    }

    @Test
    void getCreditScoreByUserIdPresentAndAbsent() {
        CreditScore score = new CreditScore();
        when(lendingService.getCreditScoreByUserId(OTHER)).thenReturn(Optional.of(score));
        assertSame(score, controller.getCreditScore(OTHER).getBody().getData());

        when(lendingService.getCreditScoreByUserId(OTHER)).thenReturn(Optional.empty());
        ResponseEntity<ApiResponse<CreditScore>> absent = controller.getCreditScore(OTHER);
        assertEquals(HttpStatus.NOT_FOUND, absent.getStatusCode());
        assertNull(absent.getBody());
    }

    @Test
    void getPreApprovalPresentAndAbsent() {
        LoanPreApproval preApproval = new LoanPreApproval();
        when(preApprovalService.getPreApprovalById(AUTH)).thenReturn(Optional.of(preApproval));
        assertSame(preApproval, controller.getPreApproval(AUTH).getBody().getData());

        when(preApprovalService.getPreApprovalById(AUTH)).thenReturn(Optional.empty());
        ResponseEntity<ApiResponse<LoanPreApproval>> absent = controller.getPreApproval(AUTH);
        assertEquals(HttpStatus.NOT_FOUND, absent.getStatusCode());
        assertNull(absent.getBody());
    }

    @Test
    void getActivePreApprovalPresentAndAbsent() {
        LoanPreApproval preApproval = new LoanPreApproval();
        when(preApprovalService.getActivePreApprovalByUserId(AUTH)).thenReturn(Optional.of(preApproval));
        assertSame(preApproval, controller.getActivePreApproval(AUTH).getBody().getData());

        when(preApprovalService.getActivePreApprovalByUserId(AUTH)).thenReturn(Optional.empty());
        ResponseEntity<ApiResponse<LoanPreApproval>> absent = controller.getActivePreApproval(AUTH);
        assertEquals(HttpStatus.NOT_FOUND, absent.getStatusCode());
        assertNull(absent.getBody());
    }

    // ---------- repayment schedule ----------

    @Test
    void createRepaymentScheduleBound201Location() {
        bind("/api/v1/lending/loans/" + LOAN_ID + "/repayment-schedule");
        RepaymentSchedule schedule = new RepaymentSchedule();
        List<RepaymentSchedule> schedules = List.of(schedule);
        when(loanManagementService.createRepaymentSchedule(LOAN_ID)).thenReturn(schedules);

        ResponseEntity<ApiResponse<List<RepaymentSchedule>>> r = controller.createRepaymentSchedule(LOAN_ID);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertSame(schedules, r.getBody().getData());
        assertEquals("/api/v1/lending/loans/" + LOAN_ID + "/repayment-schedule",
                r.getHeaders().getLocation().getPath());
    }

    @Test
    void getRepaymentScheduleByLoanId200SameList() {
        List<RepaymentSchedule> schedules = List.of(new RepaymentSchedule());
        when(loanManagementService.getRepaymentScheduleByLoanId(LOAN_ID)).thenReturn(schedules);

        ResponseEntity<ApiResponse<List<RepaymentSchedule>>> r = controller.getRepaymentScheduleByLoanId(LOAN_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(schedules, r.getBody().getData());
    }

    @Test
    void processRepaymentCaptorAmountAndKeyVerbatimInclNull() {
        RepaymentSchedule schedule = new RepaymentSchedule();
        when(loanManagementService.processRepayment(eq(SCHEDULE_ID), eq(new BigDecimal("75000.00")), any()))
                .thenReturn(schedule);

        ResponseEntity<ApiResponse<RepaymentSchedule>> r = controller.processRepayment(
                SCHEDULE_ID, "idem-key-1", new RepaymentRequest(new BigDecimal("75000.00")));
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(schedule, r.getBody().getData());
        verify(loanManagementService).processRepayment(SCHEDULE_ID, new BigDecimal("75000.00"), "idem-key-1");

        controller.processRepayment(SCHEDULE_ID, null, new RepaymentRequest(new BigDecimal("75000.00")));
        verify(loanManagementService, times(1)).processRepayment(SCHEDULE_ID, new BigDecimal("75000.00"), null);
    }

    // ---------- paylater activate / calculate gates ----------

    @Test
    void activateMismatchAccessDeniedExactServiceNever() {
        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.activatePayLater(OTHER, new PayLaterLimitRequest(new BigDecimal("1000"), 1), principal(AUTH)));

        assertEquals("Cannot activate PayLater for another user", thrown.getMessage());
        verify(lendingService, never()).activatePayLater(any(), any());
    }

    @Test
    void activateHappyBound201SameRequest() {
        bind("/api/v1/lending/paylater/activate");
        PayLater payLater = new PayLater();
        PayLaterLimitRequest request = new PayLaterLimitRequest(new BigDecimal("2000000.00"), 1);
        when(lendingService.activatePayLater(AUTH, request)).thenReturn(payLater);

        ResponseEntity<ApiResponse<PayLater>> r = controller.activatePayLater(AUTH, request, principal(AUTH));

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertSame(payLater, r.getBody().getData());
        assertEquals("/api/v1/lending/paylater/" + AUTH, r.getHeaders().getLocation().getPath());
        verify(lendingService).activatePayLater(AUTH, request);
    }

    @Test
    void activateUppercasePrincipalNameAllowed() {
        bind("/api/v1/lending/paylater/activate");
        PayLater payLater = new PayLater();
        PayLaterLimitRequest request = new PayLaterLimitRequest(new BigDecimal("2000000.00"), 1);
        when(lendingService.activatePayLater(AUTH, request)).thenReturn(payLater);

        ResponseEntity<ApiResponse<PayLater>> r = controller.activatePayLater(
                AUTH, request, () -> AUTH.toString().toUpperCase());

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        verify(lendingService).activatePayLater(AUTH, request);
    }

    @Test
    void calculateMismatchAccessDeniedExactServiceNever() {
        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.calculateCreditScore(OTHER, principal(AUTH)));

        assertEquals("Cannot calculate credit score for another user", thrown.getMessage());
        verify(lendingService, never()).calculateCreditScore(any());
    }

    @Test
    void calculateHappy200UsesAuthenticatedId() {
        CreditScore score = new CreditScore();
        when(lendingService.calculateCreditScore(AUTH)).thenReturn(score);

        ResponseEntity<ApiResponse<CreditScore>> r = controller.calculateCreditScore(AUTH, principal(AUTH));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(score, r.getBody().getData());
    }

    // ---------- paylater purchase / payment / history ----------

    @Test
    void recordPurchaseBound201Captors() {
        bind("/api/v1/lending/paylater/" + AUTH + "/purchase");
        UUID txId = UUID.fromString("5d5d5d5d-1111-4abc-9def-0123456789ab");
        PayLaterTransaction tx = new PayLaterTransaction();
        tx.setId(txId);
        when(payLaterService.recordPurchase(AUTH, "Merchant", new BigDecimal("250000.00"), "desc", "key-1"))
                .thenReturn(tx);

        ResponseEntity<ApiResponse<PayLaterTransaction>> r = controller.recordPurchase(AUTH,
                new PayLaterPurchaseRequest("Merchant", new BigDecimal("250000.00"), "desc"), "key-1");

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertSame(tx, r.getBody().getData());
        assertEquals("/api/v1/lending/paylater/" + AUTH + "/transactions/" + txId,
                r.getHeaders().getLocation().getPath());
        verify(payLaterService).recordPurchase(AUTH, "Merchant", new BigDecimal("250000.00"), "desc", "key-1");
    }

    @Test
    void recordPaymentBound201Captors() {
        bind("/api/v1/lending/paylater/" + AUTH + "/payment");
        UUID txId = UUID.randomUUID();
        PayLaterTransaction tx = new PayLaterTransaction();
        tx.setId(txId);
        when(payLaterService.recordPayment(AUTH, new BigDecimal("100000.00"), "key-2")).thenReturn(tx);

        ResponseEntity<ApiResponse<PayLaterTransaction>> r = controller.recordPayment(AUTH,
                new PayLaterPaymentRequest(new BigDecimal("100000.00")), "key-2");

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertSame(tx, r.getBody().getData());
        assertEquals("/api/v1/lending/paylater/" + AUTH + "/transactions/" + txId,
                r.getHeaders().getLocation().getPath());
        verify(payLaterService).recordPayment(AUTH, new BigDecimal("100000.00"), "key-2");
    }

    @Test
    void getTransactionHistory200SameList() {
        List<PayLaterTransaction> history = List.of(new PayLaterTransaction());
        when(payLaterService.getTransactionHistory(AUTH)).thenReturn(history);

        ResponseEntity<ApiResponse<List<PayLaterTransaction>>> r = controller.getTransactionHistory(AUTH);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(history, r.getBody().getData());
    }

    // ---------- pre-approval check ----------

    @Test
    void checkPreApprovalBound201SecuredRecordDiscardsClientUserId() {
        bind("/api/v1/lending/pre-approval/check");
        UUID preId = UUID.fromString("2a2a2a2a-2222-4abc-9def-0123456789ab");
        LoanPreApprovalResponse response = new LoanPreApprovalResponse(
                preId, AUTH, LoanType.PERSONAL_LOAN, new BigDecimal("5000000.00"),
                new BigDecimal("4000000.00"), new BigDecimal("0.015"), 24,
                new BigDecimal("190000.00"), null, new BigDecimal("720"), null,
                "ok", LocalDateTime.of(2026, 12, 31, 0, 0), LocalDateTime.of(2026, 3, 1, 0, 0));
        when(preApprovalService.checkPreApproval(any(LoanPreApprovalRequest.class))).thenReturn(response);

        LoanPreApprovalRequest clientRequest = new LoanPreApprovalRequest(OTHER, LoanType.PERSONAL_LOAN,
                new BigDecimal("5000000.00"), 12, "purpose-x");
        ResponseEntity<ApiResponse<LoanPreApprovalResponse>> r =
                controller.checkPreApproval(clientRequest, principal(AUTH));

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertSame(response, r.getBody().getData());
        assertEquals("/api/v1/lending/pre-approval/" + preId, r.getHeaders().getLocation().getPath());
        ArgumentCaptor<LoanPreApprovalRequest> captor = ArgumentCaptor.forClass(LoanPreApprovalRequest.class);
        verify(preApprovalService).checkPreApproval(captor.capture());
        assertEquals(new LoanPreApprovalRequest(AUTH, LoanType.PERSONAL_LOAN,
                new BigDecimal("5000000.00"), 12, "purpose-x"), captor.getValue());
    }

    // ---------- installments ----------

    @Test
    void getTenorOptionsAuthWinsOverClientUserIdMapping() {
        BigDecimal m1 = new BigDecimal("101.00");
        BigDecimal t1 = new BigDecimal("303.00");
        BigDecimal i1 = new BigDecimal("3.00");
        BigDecimal r1 = new BigDecimal("0.010");
        BigDecimal m2 = new BigDecimal("55.00");
        BigDecimal t2 = new BigDecimal("330.00");
        BigDecimal i2 = new BigDecimal("30.00");
        BigDecimal r2 = new BigDecimal("0.020");
        InstallmentOption o1 = new InstallmentOption(3, m1, t1, i1, r1);
        InstallmentOption o2 = new InstallmentOption(6, m2, t2, i2, r2);
        when(installmentService.getTenorOptions(AUTH, new BigDecimal("300.00")))
                .thenReturn(List.of(o1, o2));

        ResponseEntity<ApiResponse<List<TenorOptionResponse>>> r = controller.getTenorOptions(
                new TenorOptionsRequest(OTHER, new BigDecimal("300.00")), principal(AUTH));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(List.of(
                new TenorOptionResponse(3, m1, t1, i1, r1),
                new TenorOptionResponse(6, m2, t2, i2, r2)), r.getBody().getData());
        verify(installmentService).getTenorOptions(AUTH, new BigDecimal("300.00"));
        verify(installmentService, never()).getTenorOptions(eq(OTHER), any());
    }

    private InstallmentCheckout checkoutFixture() {
        InstallmentCheckout checkout = new InstallmentCheckout();
        checkout.setId(UUID.fromString("aa11aa11-1111-4abc-9def-0123456789ab"));
        checkout.setUserId(AUTH);
        checkout.setPayLaterId(UUID.fromString("bb22bb22-2222-4abc-9def-0123456789ab"));
        checkout.setLoanId(UUID.fromString("cc33cc33-3333-4abc-9def-0123456789ab"));
        checkout.setPartnerId("partner-x");
        checkout.setExternalOrderId("order-77");
        checkout.setPurchaseAmount(new BigDecimal("1200000.00"));
        checkout.setCurrency("IDR");
        checkout.setTenor(12);
        checkout.setMonthlyPayment(new BigDecimal("108000.00"));
        checkout.setInterestRate(new BigDecimal("0.018"));
        checkout.setStatus(CheckoutStatus.DISBURSED);
        checkout.setFailureReason("none-reason");
        checkout.setCreatedAt(LocalDateTime.of(2026, 3, 1, 9, 0));
        checkout.setUpdatedAt(LocalDateTime.of(2026, 3, 1, 9, 5));
        return checkout;
    }

    private InstallmentCheckoutResponse expectedCheckoutResponse(InstallmentCheckout c) {
        return new InstallmentCheckoutResponse(
                c.getId(), c.getUserId(), c.getPayLaterId(), c.getLoanId(), c.getPartnerId(),
                c.getExternalOrderId(), c.getPurchaseAmount(), c.getCurrency(), c.getTenor(),
                c.getMonthlyPayment(), c.getInterestRate(), "DISBURSED", c.getFailureReason(),
                c.getCreatedAt(), c.getUpdatedAt());
    }

    @Test
    void checkoutAuthWins201StringLocationMapping() {
        InstallmentCheckout result = checkoutFixture();
        when(installmentService.checkout(AUTH, "partner-x", "order-77", new BigDecimal("1200000.00"), 12))
                .thenReturn(result);

        ResponseEntity<ApiResponse<InstallmentCheckoutResponse>> r = controller.checkout(
                new InstallmentCheckoutRequest(OTHER, "partner-x", "order-77", new BigDecimal("1200000.00"), 12),
                principal(AUTH));

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals("/api/v1/lending/installments/" + result.getId(),
                r.getHeaders().getLocation().toString());
        assertEquals(expectedCheckoutResponse(result), r.getBody().getData());
        verify(installmentService).checkout(AUTH, "partner-x", "order-77", new BigDecimal("1200000.00"), 12);
        verify(installmentService, never()).checkout(eq(OTHER), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void getCheckoutMapsFrom() {
        InstallmentCheckout fixture = checkoutFixture();
        when(installmentService.getCheckout(fixture.getId())).thenReturn(fixture);

        ResponseEntity<ApiResponse<InstallmentCheckoutResponse>> r = controller.getCheckout(fixture.getId());

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(expectedCheckoutResponse(fixture), r.getBody().getData());
    }

    @Test
    void getCheckoutsByUserMapsList() {
        InstallmentCheckout fixture = checkoutFixture();
        when(installmentService.getCheckoutsByUser(AUTH)).thenReturn(List.of(fixture));

        ResponseEntity<ApiResponse<List<InstallmentCheckoutResponse>>> r = controller.getCheckoutsByUser(AUTH);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(List.of(expectedCheckoutResponse(fixture)), r.getBody().getData());
    }
}
