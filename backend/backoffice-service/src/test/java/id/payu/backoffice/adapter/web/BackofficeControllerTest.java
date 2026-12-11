package id.payu.backoffice.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.backoffice.application.service.CustomerCaseService;
import id.payu.backoffice.application.service.FraudCaseService;
import id.payu.backoffice.application.service.KycReviewService;
import id.payu.backoffice.application.service.UniversalSearchService;
import id.payu.backoffice.domain.CaseType;
import id.payu.backoffice.domain.CustomerCase;
import id.payu.backoffice.domain.CustomerCaseStatus;
import id.payu.backoffice.domain.FraudCase;
import id.payu.backoffice.domain.FraudCaseStatus;
import id.payu.backoffice.domain.KycReview;
import id.payu.backoffice.domain.KycStatus;
import id.payu.backoffice.domain.Priority;
import id.payu.backoffice.domain.RiskLevel;
import id.payu.backoffice.interfaces.dto.ApiResponse;
import id.payu.backoffice.interfaces.dto.CreateFraudCaseRequest;
import id.payu.backoffice.interfaces.dto.CustomerCaseRequest;
import id.payu.backoffice.interfaces.dto.CustomerCaseResponse;
import id.payu.backoffice.interfaces.dto.CustomerCaseUpdateRequest;
import id.payu.backoffice.interfaces.dto.FraudCaseDecisionRequest;
import id.payu.backoffice.interfaces.dto.FraudCaseResponse;
import id.payu.backoffice.interfaces.dto.KycReviewDecisionRequest;
import id.payu.backoffice.interfaces.dto.KycReviewRequest;
import id.payu.backoffice.interfaces.dto.KycReviewResponse;
import id.payu.backoffice.interfaces.dto.UniversalSearchRequest;
import id.payu.backoffice.interfaces.dto.UniversalSearchResponse;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Characterization of BackofficeController (backoffice-service).
 *
 * <p>Plain instantiation with manual mocks; existing
 * UniversalSearchResourceTest search happy paths are NOT duplicated — search
 * coverage here is delta only (null/blank query passthrough, POST clamp
 * observation, GET negative paging, exact GET-empty error). Local
 * BaseController + record ApiResponse (success/data/error/meta accessors);
 * meta carries a random request id — pinned by prefix/non-null only.
 * Bypassed: @PreAuthorize, @Audited, @Valid, form-consumes binding,
 * @RequestParam defaults.
 *
 * <p>Pinned quirks: resolveAdminUser takes a non-empty header VERBATIM
 * (blank " " passes; only "" falls through) else auth name else
 * "unknown-admin"; KYC list 400 uses the RAW status param in its message
 * while fraud/customer lists use the exception message; fraud/customer list
 * precedence is risk/priority BEFORE status (invalid status string is never
 * parsed when the higher-precedence filter is present); createFraudCase
 * valueOf failures PROPAGATE (no catch) unlike the lists; response mappers
 * mask PII (lastFour/first-char/redact, documentUrl/evidence hardcoded null,
 * address hardcoded "****") — asserted as literals, never via PiiMasking.
 */
class BackofficeControllerTest {

    private BackofficeController controller;
    private KycReviewService kycService;
    private FraudCaseService fraudService;
    private CustomerCaseService customerService;
    private UniversalSearchService searchService;

    private static final UUID ID = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        kycService = mock(KycReviewService.class);
        fraudService = mock(FraudCaseService.class);
        customerService = mock(CustomerCaseService.class);
        searchService = mock(UniversalSearchService.class);
        controller = new BackofficeController(kycService, fraudService, customerService, searchService);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateAs(String name) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(name, null, List.of()));
    }

    private KycReview kycFixture() {
        return KycReview.reconstitute(ID, "user-987654", "acct-12345678", "PASSPORT", "doc-5555",
                "http://doc.example/x", "Alice Smith", "Jl. Merdeka 1", "081234567890",
                KycStatus.UNDER_REVIEW, "secret notes", "reviewer-1",
                LocalDateTime.of(2026, 3, 1, 11, 0), LocalDateTime.of(2026, 3, 1, 9, 0), 3L);
    }

    private void assertKycMasked(KycReviewResponse r) {
        assertEquals(ID, r.id());
        assertEquals("****7654", r.userId());
        assertEquals("****5678", r.accountNumber());
        assertEquals("PASSPORT", r.documentType());
        assertEquals("****5555", r.documentNumber());
        assertNull(r.documentUrl());
        assertEquals("A****", r.fullName());
        assertEquals("****", r.address());
        assertEquals("****7890", r.phoneNumber());
        assertEquals(KycStatus.UNDER_REVIEW, r.status());
        assertEquals("[REDACTED]", r.notes());
        assertEquals("reviewer-1", r.reviewedBy());
        assertEquals(LocalDateTime.of(2026, 3, 1, 11, 0), r.reviewedAt());
        assertEquals(LocalDateTime.of(2026, 3, 1, 9, 0), r.createdAt());
    }

    private FraudCase fraudFixture() {
        return FraudCase.reconstitute(ID, "user-77", "acct-99998888",
                UUID.fromString("7a1c9e24-5678-4def-abcd-0123456789ab"), "TRANSFER",
                new BigDecimal("250000.00"), "CARD_FRAUD", RiskLevel.HIGH,
                FraudCaseStatus.UNDER_INVESTIGATION, "desc-x", "ev-secret", "notes-x",
                "agent-1", null, null, LocalDateTime.of(2026, 3, 2, 8, 0), 1L);
    }

    private CustomerCase customerFixture() {
        return CustomerCase.reconstitute(ID, "user-77", "acct-77776666", "CASE-001",
                CaseType.TRANSACTION_DISPUTE, Priority.HIGH, "Charged twice", "desc x",
                CustomerCaseStatus.IN_PROGRESS, "notes y", "agent-2", null, null,
                LocalDateTime.of(2026, 3, 3, 8, 0), 1L);
    }

    // ---------- status ----------

    @Test
    void statusLiteralMapMetaShape() {
        ResponseEntity<ApiResponse<Map<String, Object>>> r = controller.getBackofficeStatus();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().success());
        assertEquals(Map.of("service", "backoffice-service", "status", "UP", "version", "1.0.0"), r.getBody().data());
        assertNull(r.getBody().error());
        assertTrue(r.getBody().meta().requestId().startsWith("req-"));
    }

    // ---------- resolveAdminUser matrix (via reviewKyc) ----------

    private String resolvedAdminFor(String header, Authentication auth) {
        SecurityContextHolder.getContext().setAuthentication(auth);
        KycReviewDecisionRequest decision = new KycReviewDecisionRequest(
                id.payu.backoffice.interfaces.dto.KycReviewStatus.APPROVED, "ok");
        when(kycService.review(any(), any(), any())).thenReturn(kycFixture());
        controller.reviewKyc(ID, decision, header);
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(kycService).review(eq(ID), eq(decision), captor.capture());
        return captor.getValue();
    }

    @Test
    void adminHeaderWinsCompetingOverAuthName() {
        String resolved = resolvedAdminFor("header-admin",
                new UsernamePasswordAuthenticationToken("auth-admin", null, List.of()));
        assertEquals("header-admin", resolved);
    }

    @Test
    void adminEmptyHeaderFallsThroughToAuthName() {
        String resolved = resolvedAdminFor("",
                new UsernamePasswordAuthenticationToken("auth-admin", null, List.of()));
        assertEquals("auth-admin", resolved);
    }

    @Test
    void adminNullHeaderFallsThroughToAuthName() {
        String resolved = resolvedAdminFor(null,
                new UsernamePasswordAuthenticationToken("auth-admin", null, List.of()));
        assertEquals("auth-admin", resolved);
    }

    @Test
    void adminBlankSpaceHeaderVerbatim() {
        String resolved = resolvedAdminFor(" ",
                new UsernamePasswordAuthenticationToken("auth-admin", null, List.of()));
        assertEquals(" ", resolved);
    }

    @Test
    void adminNullHeaderNullAuthNameUnknownAdmin() {
        Authentication mockAuth = mock(Authentication.class);
        when(mockAuth.getName()).thenReturn(null);
        String resolved = resolvedAdminFor(null, mockAuth);
        assertEquals("unknown-admin", resolved);
    }

    @Test
    void adminNoAuthenticationUnknownAdmin() {
        String resolved = resolvedAdminFor(null, null);
        assertEquals("unknown-admin", resolved);
    }

    @Test
    void adminHeaderWinsAtFraudResolveSite() {
        authenticateAs("auth-admin");
        FraudCaseDecisionRequest decision = new FraudCaseDecisionRequest(
                id.payu.backoffice.interfaces.dto.FraudCaseStatus.RESOLVED, "done");
        when(fraudService.resolve(any(), any(), any())).thenReturn(fraudFixture());

        controller.resolveFraudCase(ID, decision, "fraud-header-admin");

        verify(fraudService).resolve(eq(ID), eq(decision), eq("fraud-header-admin"));
    }

    @Test
    void adminNoAuthUnknownAtCustomerUpdateSite() {
        CustomerCaseUpdateRequest update = new CustomerCaseUpdateRequest(
                CustomerCaseStatus.RESOLVED, "fixed");
        when(customerService.update(any(), any(), any())).thenReturn(customerFixture());

        controller.updateCustomerCase(ID, update, null);

        verify(customerService).update(eq(ID), eq(update), eq("unknown-admin"));
    }

    // ---------- KYC ----------

    @Test
    void createKyc201LocationSameRequestMaskedMapping() {
        KycReviewRequest request = new KycReviewRequest("user-987654", "acct-12345678", "PASSPORT",
                "doc-5555", "http://doc.example/x", "Alice Smith", "Jl. Merdeka 1", "081234567890", "notes");
        when(kycService.create(any())).thenReturn(kycFixture());

        ResponseEntity<ApiResponse<KycReviewResponse>> r = controller.createKycReview(request);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals("/api/v1/backoffice/kyc-reviews/" + ID, r.getHeaders().getLocation().getPath());
        assertTrue(r.getBody().success());
        assertKycMasked(r.getBody().data());
        verify(kycService).create(org.mockito.ArgumentMatchers.same(request));
    }

    @Test
    void kycMaskingNullAndShortPassthrough() {
        KycReview sparse = KycReview.reconstitute(ID, "user-1", "", null, null, null, null, null, "ab",
                KycStatus.PENDING, "", null, null, LocalDateTime.of(2026, 3, 1, 9, 0), null);
        when(kycService.getById(ID)).thenReturn(Optional.of(sparse));

        KycReviewResponse body = controller.getKycReview(ID).getBody().data();

        assertEquals("", body.accountNumber());
        assertNull(body.documentNumber());
        assertNull(body.fullName());
        assertEquals("****ab", body.phoneNumber());
        assertEquals("", body.notes());
    }

    @Test
    void getKycPresentAndAbsent404NotFoundCode() {
        when(kycService.getById(ID)).thenReturn(Optional.of(kycFixture()));
        ResponseEntity<ApiResponse<KycReviewResponse>> present = controller.getKycReview(ID);
        assertEquals(HttpStatus.OK, present.getStatusCode());
        assertKycMasked(present.getBody().data());

        when(kycService.getById(ID)).thenReturn(Optional.empty());
        ResponseEntity<ApiResponse<KycReviewResponse>> absent = controller.getKycReview(ID);
        assertEquals(HttpStatus.NOT_FOUND, absent.getStatusCode());
        assertEquals("NOT_FOUND", absent.getBody().error().code());
        assertEquals("KYC review not found", absent.getBody().error().message());
        assertNull(absent.getBody().data());
    }

    @Test
    void listKycLowercaseStatusAcceptedCaptor() {
        when(kycService.listByStatus(KycStatus.PENDING, 0, 20)).thenReturn(List.of(kycFixture()));

        ResponseEntity<ApiResponse<List<KycReviewResponse>>> r =
                controller.listKycReviews("pending", 0, 20);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(1, r.getBody().data().size());
        assertKycMasked(r.getBody().data().get(0));
        verify(kycService).listByStatus(KycStatus.PENDING, 0, 20);
        verify(kycService, never()).listAll(org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void listKycEmptyStatusUsesListAllNegativePagingVerbatim() {
        when(kycService.listAll(-1, 0)).thenReturn(List.of());

        controller.listKycReviews("", -1, 0);

        verify(kycService).listAll(-1, 0);
        verify(kycService, never()).listByStatus(any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void listKycInvalidStatus400RawParamMessageServiceNever() {
        ResponseEntity<ApiResponse<List<KycReviewResponse>>> r =
                controller.listKycReviews("bogus", 0, 20);

        assertEquals(HttpStatus.BAD_REQUEST, r.getStatusCode());
        assertEquals("BAD_REQUEST", r.getBody().error().code());
        assertEquals("Invalid status value: bogus", r.getBody().error().message());
        verifyNoInteractions(kycService);
    }

    @Test
    void listKycBlankSpaceStatus400AndServiceIAEUsesRawParam() {
        ResponseEntity<ApiResponse<List<KycReviewResponse>>> blank =
                controller.listKycReviews(" ", 0, 20);
        assertEquals(HttpStatus.BAD_REQUEST, blank.getStatusCode());
        assertEquals("Invalid status value:  ", blank.getBody().error().message());

        when(kycService.listAll(0, 20)).thenThrow(new IllegalArgumentException("service-boom"));
        ResponseEntity<ApiResponse<List<KycReviewResponse>>> fromService =
                controller.listKycReviews(null, 0, 20);
        assertEquals(HttpStatus.BAD_REQUEST, fromService.getStatusCode());
        assertEquals("Invalid status value: null", fromService.getBody().error().message());
    }

    @Test
    void deleteKyc204NoContent() {
        ResponseEntity<Void> r = controller.deleteKycReview(ID);

        assertEquals(HttpStatus.NO_CONTENT, r.getStatusCode());
        assertNull(r.getBody());
        verify(kycService).delete(ID);
    }

    // ---------- fraud ----------

    private CreateFraudCaseRequest fraudRequest(String riskLevel) {
        return new CreateFraudCaseRequest("user-77", "acct-99998888",
                UUID.fromString("7a1c9e24-5678-4def-abcd-0123456789ab"), "TRANSFER",
                new BigDecimal("250000.00"), "CARD_FRAUD", riskLevel, "desc-x", "ev-secret");
    }

    @Test
    void createFraudNullRiskDefaultsMediumNineArgs201() {
        when(fraudService.create(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(fraudFixture());

        ResponseEntity<ApiResponse<FraudCaseResponse>> r = controller.createFraudCase(fraudRequest(null));

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals("/api/v1/backoffice/fraud-cases/" + ID, r.getHeaders().getLocation().getPath());
        verify(fraudService).create(eq("user-77"), eq("acct-99998888"),
                eq(UUID.fromString("7a1c9e24-5678-4def-abcd-0123456789ab")), eq("TRANSFER"),
                eq(new BigDecimal("250000.00")), eq("CARD_FRAUD"), eq(RiskLevel.MEDIUM),
                eq("desc-x"), eq("ev-secret"));
        FraudCaseResponse body = r.getBody().data();
        assertEquals("****8888", body.accountNumber());
        assertNull(body.evidence());
        assertEquals("notes-x", body.notes());
        assertEquals("agent-1", body.assignedTo());
    }

    @Test
    void createFraudLowercaseRiskAcceptedInvalidAndEmptyPropagateIAE() {
        when(fraudService.create(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(fraudFixture());
        controller.createFraudCase(fraudRequest("high"));
        verify(fraudService).create(any(), any(), any(), any(), any(), any(), eq(RiskLevel.HIGH), any(), any());

        assertThrows(IllegalArgumentException.class, () -> controller.createFraudCase(fraudRequest("MEGA")));
        assertThrows(IllegalArgumentException.class, () -> controller.createFraudCase(fraudRequest("")));
        verify(fraudService, org.mockito.Mockito.times(1))
                .create(any(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void getFraudAbsent404Label() {
        when(fraudService.getById(ID)).thenReturn(Optional.empty());

        ResponseEntity<ApiResponse<FraudCaseResponse>> r = controller.getFraudCase(ID);

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals("NOT_FOUND", r.getBody().error().code());
        assertEquals("Fraud case not found", r.getBody().error().message());
    }

    @Test
    void listFraudRiskPrecedenceBogusStatusIgnored() {
        when(fraudService.listByRiskLevel(RiskLevel.HIGH, 0, 20)).thenReturn(List.of(fraudFixture()));

        ResponseEntity<ApiResponse<List<FraudCaseResponse>>> r =
                controller.listFraudCases("BOGUS", "high", 0, 20);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(1, r.getBody().data().size());
        verify(fraudService).listByRiskLevel(RiskLevel.HIGH, 0, 20);
        verify(fraudService, never()).listByStatus(any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void listFraudStatusBranchAndListAllBranch() {
        when(fraudService.listByStatus(FraudCaseStatus.OPEN, 1, 5)).thenReturn(List.of(fraudFixture()));
        controller.listFraudCases("open", null, 1, 5);
        verify(fraudService).listByStatus(FraudCaseStatus.OPEN, 1, 5);

        when(fraudService.listAll(0, 20)).thenReturn(List.of());
        controller.listFraudCases(null, "", 0, 20);
        verify(fraudService).listAll(0, 20);
    }

    @Test
    void listFraudInvalidRisk400WithExceptionMessageServiceNever() {
        ResponseEntity<ApiResponse<List<FraudCaseResponse>>> r =
                controller.listFraudCases(null, "MEGA", 0, 20);

        assertEquals(HttpStatus.BAD_REQUEST, r.getStatusCode());
        assertEquals("BAD_REQUEST", r.getBody().error().code());
        assertTrue(r.getBody().error().message().startsWith("Invalid filter value: "));
        assertTrue(r.getBody().error().message().contains("MEGA"));
        verifyNoInteractions(fraudService);
    }

    @Test
    void listFraudServiceIAE400ExactFilterMessage() {
        doThrow(new IllegalArgumentException("db boom")).when(fraudService).listAll(org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());

        ResponseEntity<ApiResponse<List<FraudCaseResponse>>> r =
                controller.listFraudCases(null, null, 0, 20);

        assertEquals(HttpStatus.BAD_REQUEST, r.getStatusCode());
        assertEquals("Invalid filter value: db boom", r.getBody().error().message());
    }

    @Test
    void assignFraudCaptorVerbatimEmpty() {
        when(fraudService.assign(any(), any())).thenReturn(fraudFixture());

        controller.assignFraudCase(ID, "");
        verify(fraudService).assign(ID, "");

        controller.assignFraudCase(ID, "agent-9");
        verify(fraudService).assign(ID, "agent-9");
    }

    @Test
    void deleteFraud204() {
        assertEquals(HttpStatus.NO_CONTENT, controller.deleteFraudCase(ID).getStatusCode());
        verify(fraudService).delete(ID);
    }

    // ---------- customer cases ----------

    @Test
    void createCustomer201SameRequestMaskedAccount() {
        CustomerCaseRequest request = new CustomerCaseRequest("user-77", "acct-77776666",
                CaseType.TRANSACTION_DISPUTE, Priority.HIGH, "Charged twice", "desc x", "notes y");
        when(customerService.create(any())).thenReturn(customerFixture());

        ResponseEntity<ApiResponse<CustomerCaseResponse>> r = controller.createCustomerCase(request);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals("/api/v1/backoffice/customer-cases/" + ID, r.getHeaders().getLocation().getPath());
        verify(customerService).create(org.mockito.ArgumentMatchers.same(request));
        assertEquals("****6666", r.getBody().data().accountNumber());
        assertEquals("CASE-001", r.getBody().data().caseNumber());
    }

    @Test
    void getCustomerAbsent404Label() {
        when(customerService.getById(ID)).thenReturn(Optional.empty());

        ResponseEntity<ApiResponse<CustomerCaseResponse>> r = controller.getCustomerCase(ID);

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals("NOT_FOUND", r.getBody().error().code());
        assertEquals("Customer case not found", r.getBody().error().message());
    }

    @Test
    void listCustomerPriorityPrecedenceBogusStatusIgnored() {
        when(customerService.listByPriority(Priority.HIGH, 0, 20)).thenReturn(List.of(customerFixture()));

        ResponseEntity<ApiResponse<List<CustomerCaseResponse>>> r =
                controller.listCustomerCases("BOGUS", "high", 0, 20);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        verify(customerService).listByPriority(Priority.HIGH, 0, 20);
        verify(customerService, never()).listByStatus(any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void listCustomerStatusBranchAndInvalidPriority400() {
        when(customerService.listByStatus(CustomerCaseStatus.OPEN, 0, 20)).thenReturn(List.of(customerFixture()));
        controller.listCustomerCases("open", null, 0, 20);
        verify(customerService).listByStatus(CustomerCaseStatus.OPEN, 0, 20);

        ResponseEntity<ApiResponse<List<CustomerCaseResponse>>> bad =
                controller.listCustomerCases(null, "MEGA", 0, 20);
        assertEquals(HttpStatus.BAD_REQUEST, bad.getStatusCode());
        assertTrue(bad.getBody().error().message().contains("MEGA"));
    }

    @Test
    void assignCustomerCaptorAndDelete204() {
        when(customerService.assign(any(), any())).thenReturn(customerFixture());
        controller.assignCustomerCase(ID, "agent-5");
        verify(customerService).assign(ID, "agent-5");

        assertEquals(HttpStatus.NO_CONTENT, controller.deleteCustomerCase(ID).getStatusCode());
        verify(customerService).delete(ID);
    }

    // ---------- search (delta only; happy paths covered elsewhere) ----------

    @Test
    void searchPostNullQueryPassesAndRecordClampsPaging() {
        UniversalSearchResponse fixture = mock(UniversalSearchResponse.class);
        when(searchService.search(any(), any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(fixture);
        UniversalSearchRequest request = new UniversalSearchRequest(null, "ALL", null, -1, 500);

        ResponseEntity<ApiResponse<UniversalSearchResponse>> r = controller.search(request);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(fixture, r.getBody().data());
        // compact ctor clamps page<0 -> 0 and size out of [1,100] -> 20 before the controller sees them
        verify(searchService).search(eq(null), eq("ALL"), eq(0), eq(20));
    }

    @Test
    void searchGetBlankSpacePassesVerbatimNegativePagingVerbatim() {
        UniversalSearchResponse fixture = mock(UniversalSearchResponse.class);
        when(searchService.search(any(), any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(fixture);

        controller.searchGet(" ", null, -1, 200);

        verify(searchService).search(eq(" "), eq(null), eq(-1), eq(200));
    }

    @Test
    void searchGetEmptyQuery400ExactCodeMessageServiceNever() {
        ResponseEntity<ApiResponse<UniversalSearchResponse>> empty = controller.searchGet("", null, 0, 20);
        assertEquals(HttpStatus.BAD_REQUEST, empty.getStatusCode());
        assertEquals("BAD_REQUEST", empty.getBody().error().code());
        assertEquals("Query parameter 'q' is required", empty.getBody().error().message());

        ResponseEntity<ApiResponse<UniversalSearchResponse>> nul = controller.searchGet(null, null, 0, 20);
        assertEquals("Query parameter 'q' is required", nul.getBody().error().message());
        verifyNoInteractions(searchService);
    }
}
