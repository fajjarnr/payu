package id.payu.transaction.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.transaction.adapter.persistence.entity.DisbursementEntity;
import id.payu.transaction.application.service.AsyncDisbursementProcessorService;
import id.payu.transaction.application.service.AuthorizationService;
import id.payu.transaction.domain.model.DisbursementStatus;
import id.payu.transaction.domain.model.Money;
import id.payu.transaction.domain.port.in.DisbursementUseCase;
import id.payu.transaction.interfaces.dto.CreateDisbursementRequest;
import id.payu.transaction.interfaces.dto.DisbursementCallbackRequest;
import id.payu.transaction.interfaces.dto.DisbursementResponse;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Characterization of DisbursementController (transaction-service).
 *
 * <p>Plain instantiation with manual mocks; real Jwt fixtures in a
 * JwtAuthenticationToken-equivalent UsernamePasswordAuthenticationToken
 * (controller only checks principal instanceof Jwt), context cleared on both
 * sides. Not a BaseController: raw ResponseEntity&lt;DisbursementResponse&gt;.
 * Bypassed: @PreAuthorize, @Idempotent, @Valid, required-header binding.
 *
 * <p>Pinned asymmetries: getCurrentAccountId parses account_id claim via
 * UUID.fromString with NO fallback on parse failure (valid subject does not
 * rescue a garbage claim), while extractUserId returns the claim string
 * verbatim and passes null through when both claim and subject are absent;
 * a present X-Account-Id header short-circuits getCurrentAccountId but
 * extractUserId still runs. Ownership verification precedes the use case on
 * create/list and follows the fetch on get/by-key. The async dispatch after
 * create is verified in order; its throw-after-create pin is mock-level only
 * (the real processor swallows internally). Null trusted-client ctor arg and
 * null request bodies are excluded as plain-harness-only (MVC-required).
 */
class DisbursementControllerTest {

    private DisbursementController controller;
    private DisbursementUseCase useCase;
    private AsyncDisbursementProcessorService asyncProcessor;
    private AuthorizationService authorizationService;

    private static final UUID HEADER_ACCOUNT = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
    private static final UUID CLAIM_ACCOUNT = UUID.fromString("7a1c9e24-5678-4def-abcd-0123456789ab");
    private static final UUID SUBJECT_UUID = UUID.fromString("1b2c3d4e-5678-4abc-9def-0123456789ab");
    private static final UUID DISB_ID = UUID.fromString("9e8d7c6b-5432-4fed-cba9-876543210fed");

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        useCase = mock(DisbursementUseCase.class);
        asyncProcessor = mock(AsyncDisbursementProcessorService.class);
        authorizationService = mock(AuthorizationService.class);
        controller = new DisbursementController(useCase, asyncProcessor, authorizationService);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private Jwt jwt(String subject, String accountIdClaim) {
        Jwt.Builder builder = Jwt.withTokenValue("token-value")
                .header("alg", "none")
                .claim("iss", "https://idp.example/payu");
        if (subject != null) {
            builder.subject(subject);
        }
        if (accountIdClaim != null) {
            builder.claim("account_id", accountIdClaim);
        }
        return builder.build();
    }

    private void authenticate(Jwt jwt) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(jwt, null,
                        List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }

    private CreateDisbursementRequest createRequest() {
        CreateDisbursementRequest request = new CreateDisbursementRequest();
        request.setAmount(new BigDecimal("150000.00"));
        request.setCurrency("IDR");
        request.setBankCode("014");
        request.setAccountNumber("1234567890");
        request.setAccountName("Recipient");
        request.setDescription("vendor payment");
        request.setIdempotencyKey("body-key");
        return request;
    }

    private DisbursementEntity entityFixture() {
        DisbursementEntity entity = new DisbursementEntity();
        entity.setId(DISB_ID);
        entity.setIdempotencyKey("idem-1");
        entity.setSourceAccountId(HEADER_ACCOUNT);
        entity.setAmount(Money.of(new BigDecimal("150000.00"), "IDR"));
        entity.setBankCode("014");
        entity.setAccountNumber("1234567890");
        entity.setAccountName("Recipient");
        entity.setDescription("vendor payment");
        entity.setStatus(DisbursementStatus.COMPLETED);
        entity.setBankReference("bank-ref-1");
        entity.setFailureReason("none-reason");
        entity.setCreatedAt(Instant.parse("2026-03-01T01:00:00Z"));
        entity.setProcessedAt(Instant.parse("2026-03-01T01:01:00Z"));
        entity.setCompletedAt(Instant.parse("2026-03-01T01:02:00Z"));
        return entity;
    }

    private void assertMapping(DisbursementResponse r) {
        assertEquals(DISB_ID, r.getId());
        assertEquals("idem-1", r.getIdempotencyKey());
        assertEquals(HEADER_ACCOUNT, r.getSourceAccountId());
        assertEquals(new BigDecimal("150000.0000"), r.getAmount());
        assertEquals("IDR", r.getCurrency());
        assertEquals("014", r.getBankCode());
        assertEquals("1234567890", r.getAccountNumber());
        assertEquals("Recipient", r.getAccountName());
        assertEquals("vendor payment", r.getDescription());
        assertEquals(DisbursementStatus.COMPLETED, r.getStatus());
        assertEquals("bank-ref-1", r.getBankReference());
        assertEquals("none-reason", r.getFailureReason());
        assertEquals(Instant.parse("2026-03-01T01:00:00Z"), r.getCreatedAt());
        assertEquals(Instant.parse("2026-03-01T01:01:00Z"), r.getProcessedAt());
        assertEquals(Instant.parse("2026-03-01T01:02:00Z"), r.getCompletedAt());
    }

    // ---------- create ----------

    @Test
    void createHeaderWinsGarbageClaimsOwnershipThenCreateThenAsyncOrder() {
        authenticate(jwt(SUBJECT_UUID.toString(), "garbage-claim"));
        when(useCase.createDisbursement(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(entityFixture());

        ResponseEntity<DisbursementResponse> r =
                controller.createDisbursement(createRequest(), HEADER_ACCOUNT, "header-key");

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertMapping(r.getBody());
        InOrder inOrder = org.mockito.Mockito.inOrder(authorizationService, useCase, asyncProcessor);
        inOrder.verify(authorizationService).verifyAccountOwnership(eq(HEADER_ACCOUNT), eq("garbage-claim"));
        inOrder.verify(useCase).createDisbursement(eq(HEADER_ACCOUNT),
                eq(Money.of(new BigDecimal("150000.00"), "IDR")), eq("014"), eq("1234567890"),
                eq("Recipient"), eq("vendor payment"), eq("header-key"));
        inOrder.verify(asyncProcessor).processDisbursementAsync(DISB_ID);
    }

    @Test
    void createIdempotencyFallsBackToBodyKeyWhenHeaderNull() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        when(useCase.createDisbursement(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(entityFixture());

        controller.createDisbursement(createRequest(), null, null);

        verify(useCase).createDisbursement(eq(CLAIM_ACCOUNT),
                any(Money.class), any(), any(), any(), any(), eq("body-key"));
        verify(authorizationService).verifyAccountOwnership(CLAIM_ACCOUNT, CLAIM_ACCOUNT.toString());
    }

    @Test
    void createHeaderAbsentNonUuidClaimIAENoFallbackToValidSubject() {
        authenticate(jwt(SUBJECT_UUID.toString(), "not-a-uuid"));

        assertThrows(IllegalArgumentException.class,
                () -> controller.createDisbursement(createRequest(), null, "k"));
        verifyNoInteractions(useCase, authorizationService, asyncProcessor);
    }

    @Test
    void createHeaderAbsentBothNullJwtISE() {
        authenticate(jwt(null, null));

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> controller.createDisbursement(createRequest(), null, "k"));
        assertEquals("No valid JWT authentication found", thrown.getMessage());
        verifyNoInteractions(useCase, authorizationService, asyncProcessor);
    }

    @Test
    void createHeaderPresentBothNullJwtUserIdNullPassthroughToOwnership() {
        authenticate(jwt(null, null));
        when(useCase.createDisbursement(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(entityFixture());

        controller.createDisbursement(createRequest(), HEADER_ACCOUNT, "k");

        verify(authorizationService).verifyAccountOwnership(eq(HEADER_ACCOUNT), isNull());
    }

    @Test
    void createOwnershipDeniedPropagatesUseCaseAndAsyncNever() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        AccessDeniedException denied = new AccessDeniedException("not yours");
        doThrow(denied).when(authorizationService).verifyAccountOwnership(any(), any());

        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.createDisbursement(createRequest(), null, "k"));
        assertSame(denied, thrown);
        verify(useCase, never()).createDisbursement(any(), any(), any(), any(), any(), any(), any());
        verify(asyncProcessor, never()).processDisbursementAsync(any());
    }

    @Test
    void createNullAmountIAEFromMoneyOfAfterOwnership() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        CreateDisbursementRequest request = createRequest();
        request.setAmount(null);

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> controller.createDisbursement(request, null, "k"));
        assertEquals("Amount cannot be null", thrown.getMessage());
        verify(authorizationService).verifyAccountOwnership(CLAIM_ACCOUNT, CLAIM_ACCOUNT.toString());
        verify(useCase, never()).createDisbursement(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void createZeroAmountAcceptedByMoneyOf() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        CreateDisbursementRequest request = createRequest();
        request.setAmount(BigDecimal.ZERO);
        when(useCase.createDisbursement(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(entityFixture());

        controller.createDisbursement(request, null, "k");

        verify(useCase).createDisbursement(eq(CLAIM_ACCOUNT),
                eq(Money.of(BigDecimal.ZERO, "IDR")), any(), any(), any(), any(), any());
    }

    @Test
    void createAsyncThrowsAfterCreatePropagatesMockLevel() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        when(useCase.createDisbursement(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(entityFixture());
        RuntimeException boom = new RuntimeException("dispatch failed");
        doThrow(boom).when(asyncProcessor).processDisbursementAsync(DISB_ID);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> controller.createDisbursement(createRequest(), null, "k"));
        assertSame(boom, thrown);
        verify(useCase).createDisbursement(any(), any(), any(), any(), any(), any(), any());
    }

    // ---------- get by id / by key ----------

    @Test
    void getHappyOwnershipAfterFetchCaptor() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        when(useCase.getDisbursement(DISB_ID)).thenReturn(Optional.of(entityFixture()));

        ResponseEntity<DisbursementResponse> r = controller.getDisbursement(DISB_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertMapping(r.getBody());
        verify(authorizationService).verifyAccountOwnership(HEADER_ACCOUNT, CLAIM_ACCOUNT.toString());
    }

    @Test
    void getAbsentIAEExactBeforeOwnershipEvenWithoutAuth() {
        when(useCase.getDisbursement(DISB_ID)).thenReturn(Optional.empty());

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> controller.getDisbursement(DISB_ID));
        assertEquals("DisbursementEntity not found: " + DISB_ID, thrown.getMessage());
        verify(authorizationService, never()).verifyAccountOwnership(any(), any());
    }

    @Test
    void getOwnershipDeniedPropagates() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        when(useCase.getDisbursement(DISB_ID)).thenReturn(Optional.of(entityFixture()));
        AccessDeniedException denied = new AccessDeniedException("not yours");
        doThrow(denied).when(authorizationService).verifyAccountOwnership(any(), any());

        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.getDisbursement(DISB_ID));
        assertSame(denied, thrown);
    }

    @Test
    void byKeyAbsentIAEExactAndHappy() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        when(useCase.findByIdempotencyKey("missing-key")).thenReturn(Optional.empty());

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> controller.getDisbursementByIdempotencyKey("missing-key"));
        assertEquals("DisbursementEntity not found for key: missing-key", thrown.getMessage());
        verify(authorizationService, never()).verifyAccountOwnership(any(), any());

        when(useCase.findByIdempotencyKey("key-1")).thenReturn(Optional.of(entityFixture()));
        ResponseEntity<DisbursementResponse> r = controller.getDisbursementByIdempotencyKey("key-1");
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertMapping(r.getBody());
        verify(authorizationService).verifyAccountOwnership(HEADER_ACCOUNT, CLAIM_ACCOUNT.toString());
    }

    @Test
    void mappingNullAmountGuardFreshEntityNeverSet() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        DisbursementEntity entity = new DisbursementEntity();
        entity.setId(DISB_ID);
        entity.setSourceAccountId(HEADER_ACCOUNT);
        entity.setStatus(DisbursementStatus.PENDING);
        when(useCase.getDisbursement(DISB_ID)).thenReturn(Optional.of(entity));

        DisbursementResponse body = controller.getDisbursement(DISB_ID).getBody();

        assertNull(body.getAmount());
        assertNull(body.getCurrency());
        assertEquals(DisbursementStatus.PENDING, body.getStatus());
    }

    // ---------- list ----------

    @Test
    void listHeaderWinsGarbageClaimPassedVerbatimToOwnership() {
        authenticate(jwt(SUBJECT_UUID.toString(), "garbage-claim"));
        when(useCase.listDisbursementsByAccount(HEADER_ACCOUNT, -1, 0)).thenReturn(List.of(entityFixture()));

        ResponseEntity<List<DisbursementResponse>> r =
                controller.listDisbursements(-1, 0, HEADER_ACCOUNT);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(1, r.getBody().size());
        InOrder inOrder = org.mockito.Mockito.inOrder(authorizationService, useCase);
        inOrder.verify(authorizationService).verifyAccountOwnership(HEADER_ACCOUNT, "garbage-claim");
        inOrder.verify(useCase).listDisbursementsByAccount(HEADER_ACCOUNT, -1, 0);
    }

    @Test
    void listNoHeaderUsesClaimAccountAndSubjectScope() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        when(useCase.listDisbursementsByAccount(CLAIM_ACCOUNT, 20, 0)).thenReturn(List.of());

        controller.listDisbursements(20, 0, null);

        verify(authorizationService).verifyAccountOwnership(CLAIM_ACCOUNT, CLAIM_ACCOUNT.toString());
        verify(useCase).listDisbursementsByAccount(CLAIM_ACCOUNT, 20, 0);
    }

    @Test
    void listNoAuthNoHeaderISEUseCaseNever() {
        assertThrows(IllegalStateException.class, () -> controller.listDisbursements(20, 0, null));
        verify(useCase, never()).listDisbursementsByAccount(any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
    }

    // ---------- callback / process ----------

    private DisbursementCallbackRequest callbackRequest(String status, String failureReason) {
        DisbursementCallbackRequest request = new DisbursementCallbackRequest();
        request.setDisbursementId(DISB_ID);
        request.setStatus(status);
        request.setBankReference("bank-ref-9");
        request.setFailureReason(failureReason);
        return request;
    }

    @Test
    void callbackCompletedLowercaseCompletesWithBankReferenceNoAuth() {
        when(useCase.completeDisbursement(DISB_ID, "bank-ref-9")).thenReturn(entityFixture());

        ResponseEntity<DisbursementResponse> r =
                controller.handleCallback(callbackRequest("completed", null));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertMapping(r.getBody());
        verify(useCase).completeDisbursement(DISB_ID, "bank-ref-9");
        verify(useCase, never()).failDisbursement(any(), any());
    }

    @Test
    void callbackNullStatusFailsWithDefaultReason() {
        when(useCase.failDisbursement(DISB_ID, "Transfer failed")).thenReturn(entityFixture());

        controller.handleCallback(callbackRequest(null, null));

        verify(useCase).failDisbursement(DISB_ID, "Transfer failed");
        verify(useCase, never()).completeDisbursement(any(), any());
    }

    @Test
    void callbackBlankReasonPassthroughAndExplicitReason() {
        when(useCase.failDisbursement(any(), any())).thenReturn(entityFixture());

        controller.handleCallback(callbackRequest("FAILED", ""));
        verify(useCase).failDisbursement(DISB_ID, "");

        controller.handleCallback(callbackRequest("FAILED", "insufficient funds"));
        verify(useCase).failDisbursement(DISB_ID, "insufficient funds");
    }

    @Test
    void processAdminCaptorNoExtraction() {
        when(useCase.processDisbursement(DISB_ID)).thenReturn(entityFixture());

        ResponseEntity<DisbursementResponse> r = controller.processDisbursement(DISB_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertMapping(r.getBody());
        verify(useCase).processDisbursement(DISB_ID);
        verifyNoInteractions(authorizationService, asyncProcessor);
    }
}
