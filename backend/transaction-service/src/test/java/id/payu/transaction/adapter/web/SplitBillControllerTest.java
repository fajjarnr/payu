package id.payu.transaction.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
 import org.mockito.InOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.transaction.adapter.persistence.entity.SplitBillEntity;
import id.payu.transaction.application.security.SplitBillSecurityService;
import id.payu.transaction.domain.port.in.SplitBillUseCase;
import id.payu.transaction.interfaces.dto.AddParticipantRequest;
import id.payu.transaction.interfaces.dto.CreateSplitBillRequest;
import id.payu.transaction.interfaces.dto.MakePaymentRequest;
import id.payu.transaction.interfaces.dto.SplitBillResponse;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Characterization of SplitBillController (transaction-service).
 *
 * <p>Plain instantiation; bypassed container surface (not claimed):
 * @PreAuthorize, @Valid (incl. @NotNull creatorAccountId), @Idempotent,
 * @RequestParam defaults. Bodies are raw responses (no envelope).
 *
 * <p>Pinned quirks (gate loop 107): createSplitBill returns actual 200 (not
 * the documented 201) and a null creatorAccountId SKIPS the ownership check
 * entirely; gated endpoints parse UUID.fromString(userId) before the security
 * call (null -> NPE, non-UUID -> IAE, both type-only, security+useCase
 * untouched) while the two string-compare sites (create, account list) deny
 * non-UUID identities with AccessDeniedException instead. Uppercase UUID
 * subjects are DENIED on string sites and ALLOWED on parse sites.
 * The real SplitBillSecurityService swallows exceptions to false internally —
 * not claimed here; only the controller's gate calls are pinned.
 */
class SplitBillControllerTest {

    private SplitBillController controller;
    private SplitBillUseCase useCase;
    private SplitBillSecurityService security;

    private static final UUID OWNER = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
    private static final UUID BILL_ID = UUID.fromString("aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee");
    private static final UUID PARTICIPANT_ID = UUID.fromString("12121212-3434-4565-8787-909090909090");

    @BeforeEach
    void setUp() {
        useCase = mock(SplitBillUseCase.class);
        security = mock(SplitBillSecurityService.class);
        controller = new SplitBillController(useCase, security);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private Jwt jwt(String accountIdClaim, String subject) {
        Jwt.Builder builder = Jwt.withTokenValue("test-token").header("alg", "none").claim("iss", "payu-test");
        if (accountIdClaim != null) {
            builder.claim("account_id", accountIdClaim);
        }
        if (subject != null) {
            builder.subject(subject);
        }
        return builder.build();
    }

    private void authenticate(Jwt jwt) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(jwt, null, List.of()));
    }

    private SplitBillResponse response() {
        return SplitBillResponse.builder().id(BILL_ID).creatorAccountId(OWNER).build();
    }

    private CreateSplitBillRequest createRequest(UUID creatorAccountId) {
        return CreateSplitBillRequest.builder().creatorAccountId(creatorAccountId).build();
    }

    // ---------- create ----------

    @Test
    void createHappyReturnsActual200NotDocumented201() {
        authenticate(jwt(OWNER.toString(), null));
        SplitBillResponse created = response();
        when(useCase.createSplitBill(any())).thenReturn(created);
        CreateSplitBillRequest request = createRequest(OWNER);

        ResponseEntity<SplitBillResponse> r = controller.createSplitBill(request);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(created, r.getBody());
        verify(useCase).createSplitBill(request);
    }

    @Test
    void createNullCreatorSkipsOwnershipCheckEntirely() {
        authenticate(jwt(OWNER.toString(), null));
        SplitBillResponse created = response();
        when(useCase.createSplitBill(any())).thenReturn(created);

        ResponseEntity<SplitBillResponse> r = controller.createSplitBill(createRequest(null));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(created, r.getBody());
    }

    @Test
    void createOtherCreatorDeniedDistinctMessage() {
        authenticate(jwt(OWNER.toString(), null));

        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.createSplitBill(createRequest(UUID.randomUUID())));

        assertEquals("User is not authorized to create split bill for another account", thrown.getMessage());
        verifyNoInteractions(useCase);
    }

    @Test
    void createNonNullCreatorWithNullUserIdIseNoNpe() {
        // Loop 155 flip: extractor ISE precedes the creator ownership check
        // (was AccessDenied after extraction returned null).
        authenticate(jwt(null, null));

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> controller.createSplitBill(createRequest(OWNER)));

        assertEquals("No valid JWT authentication found", thrown.getMessage());
        verifyNoInteractions(useCase);
    }

    @Test
    void createUppercaseSubjectDeniedStringCompareSite() {
        authenticate(jwt(null, OWNER.toString().toUpperCase()));

        assertThrows(AccessDeniedException.class, () -> controller.createSplitBill(createRequest(OWNER)));
        verifyNoInteractions(useCase);
    }

    // ---------- get / account list ----------

    @Test
    void getParticipant200InOrderSecurityBeforeUseCase() {
        authenticate(jwt(OWNER.toString(), null));
        when(security.isParticipant(BILL_ID, OWNER)).thenReturn(true);
        SplitBillResponse found = response();
        when(useCase.getSplitBill(BILL_ID)).thenReturn(found);

        ResponseEntity<SplitBillResponse> r = controller.getSplitBill(BILL_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(found, r.getBody());
        InOrder ord = org.mockito.Mockito.inOrder(security, useCase);
        ord.verify(security).isParticipant(BILL_ID, OWNER);
        ord.verify(useCase).getSplitBill(BILL_ID);
    }

    @Test
    void getNonParticipantDeniedSharedMessage() {
        authenticate(jwt(OWNER.toString(), null));
        when(security.isParticipant(BILL_ID, OWNER)).thenReturn(false);

        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.getSplitBill(BILL_ID));

        assertEquals("Access denied: you don't own this resource", thrown.getMessage());
        verify(useCase, never()).getSplitBill(any());
    }

    @Test
    void getUppercaseSubjectAllowedParseSiteCanonicalUuidToSecurity() {
        authenticate(jwt(null, OWNER.toString().toUpperCase()));
        when(security.isParticipant(eq(BILL_ID), eq(OWNER))).thenReturn(true);
        when(useCase.getSplitBill(BILL_ID)).thenReturn(response());

        ResponseEntity<SplitBillResponse> r = controller.getSplitBill(BILL_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        verify(security).isParticipant(BILL_ID, OWNER);
    }

    @Test
    void accountListPassthroughIncludingNegativePagingVerbatim() {
        authenticate(jwt(OWNER.toString(), null));
        List<SplitBillEntity> bills = List.of(SplitBillEntity.builder().id(BILL_ID).build());
        when(useCase.getAccountSplitBills(OWNER, 2, 7)).thenReturn(bills);

        ResponseEntity<List<SplitBillEntity>> r = controller.getAccountSplitBills(OWNER, 2, 7);

        assertSame(bills, r.getBody());
        verify(useCase).getAccountSplitBills(OWNER, 2, 7);

        when(useCase.getAccountSplitBills(OWNER, -1, -5)).thenReturn(List.of());
        controller.getAccountSplitBills(OWNER, -1, -5);
        verify(useCase).getAccountSplitBills(OWNER, -1, -5);
    }

    @Test
    void accountListMismatchDeniedBeforeUseCase() {
        authenticate(jwt(UUID.randomUUID().toString(), null));

        assertThrows(AccessDeniedException.class, () -> controller.getAccountSplitBills(OWNER, 0, 20));
        verify(useCase, never()).getAccountSplitBills(any(), any(Integer.class), any(Integer.class));
    }

    // ---------- owner-gated mutations ----------

    @Test
    void updateOwnerGateInOrderAndDeniedPaths() {
        authenticate(jwt(OWNER.toString(), null));
        CreateSplitBillRequest request = createRequest(OWNER);
        when(security.isOwner(BILL_ID, OWNER)).thenReturn(true);
        SplitBillResponse updated = response();
        when(useCase.updateSplitBill(BILL_ID, request)).thenReturn(updated);

        ResponseEntity<SplitBillResponse> r = controller.updateSplitBill(BILL_ID, request);

        assertSame(updated, r.getBody());
        InOrder ord = org.mockito.Mockito.inOrder(security, useCase);
        ord.verify(security).isOwner(BILL_ID, OWNER);
        ord.verify(useCase).updateSplitBill(BILL_ID, request);

        org.mockito.Mockito.reset(useCase);
        when(security.isOwner(BILL_ID, OWNER)).thenReturn(false);
        assertThrows(AccessDeniedException.class, () -> controller.updateSplitBill(BILL_ID, request));
        verify(useCase, never()).updateSplitBill(any(), any());
    }

    @Test
 void cancelActivateSettleOwnerGatedHappyAndDenied() {
 authenticate(jwt(OWNER.toString(), null));
 when(security.isOwner(BILL_ID, OWNER)).thenReturn(true);
 SplitBillResponse cancelled = response();
 SplitBillResponse activated = response();
 SplitBillResponse settled = response();
 when(useCase.cancelSplitBill(BILL_ID)).thenReturn(cancelled);
 when(useCase.activateSplitBill(BILL_ID)).thenReturn(activated);
 when(useCase.settleSplitBill(BILL_ID)).thenReturn(settled);

 assertSame(cancelled, controller.cancelSplitBill(BILL_ID).getBody());
 assertSame(activated, controller.activateSplitBill(BILL_ID).getBody());
 assertSame(settled, controller.settleSplitBill(BILL_ID).getBody());
 verify(security, org.mockito.Mockito.times(3)).isOwner(BILL_ID, OWNER);
 verify(useCase).cancelSplitBill(BILL_ID);
 verify(useCase).activateSplitBill(BILL_ID);
 verify(useCase).settleSplitBill(BILL_ID);

 when(security.isOwner(BILL_ID, OWNER)).thenReturn(false);
 assertThrows(AccessDeniedException.class, () -> controller.cancelSplitBill(BILL_ID));
 assertThrows(AccessDeniedException.class, () -> controller.activateSplitBill(BILL_ID));
 assertThrows(AccessDeniedException.class, () -> controller.settleSplitBill(BILL_ID));
 verify(useCase, org.mockito.Mockito.times(1)).cancelSplitBill(BILL_ID);
 verify(useCase, org.mockito.Mockito.times(1)).activateSplitBill(BILL_ID);
 verify(useCase, org.mockito.Mockito.times(1)).settleSplitBill(BILL_ID);
 }

    @Test
    void addParticipantOwnerGateAndRequestPassthrough() {
        authenticate(jwt(OWNER.toString(), null));
        when(security.isOwner(BILL_ID, OWNER)).thenReturn(true);
        SplitBillResponse resp = response();
        when(useCase.addParticipant(eq(BILL_ID), any())).thenReturn(resp);
        AddParticipantRequest request = AddParticipantRequest.builder().build();

        assertSame(resp, controller.addParticipant(BILL_ID, request).getBody());
        verify(useCase).addParticipant(BILL_ID, request);
    }

    @Test
    void acceptDeclineCanRespondGateBothBranches() {
        authenticate(jwt(OWNER.toString(), null));
        SplitBillResponse resp = response();
        when(security.canRespondToInvitation(BILL_ID, PARTICIPANT_ID, OWNER)).thenReturn(true);
        when(useCase.acceptSplitBill(BILL_ID, PARTICIPANT_ID)).thenReturn(resp);
        when(useCase.declineSplitBill(BILL_ID, PARTICIPANT_ID)).thenReturn(resp);

        assertSame(resp, controller.acceptSplitBill(BILL_ID, PARTICIPANT_ID).getBody());
        assertSame(resp, controller.declineSplitBill(BILL_ID, PARTICIPANT_ID).getBody());

        when(security.canRespondToInvitation(BILL_ID, PARTICIPANT_ID, OWNER)).thenReturn(false);
        assertThrows(AccessDeniedException.class, () -> controller.acceptSplitBill(BILL_ID, PARTICIPANT_ID));
        assertThrows(AccessDeniedException.class, () -> controller.declineSplitBill(BILL_ID, PARTICIPANT_ID));
 verify(useCase, org.mockito.Mockito.times(1)).acceptSplitBill(BILL_ID, PARTICIPANT_ID);
 verify(useCase, org.mockito.Mockito.times(1)).declineSplitBill(BILL_ID, PARTICIPANT_ID);
    }

    @Test
    void makePaymentCanMakePaymentGateAndRequestPassthrough() {
        authenticate(jwt(OWNER.toString(), null));
        when(security.canMakePayment(BILL_ID, PARTICIPANT_ID, OWNER)).thenReturn(true);
        SplitBillResponse resp = response();
        when(useCase.makePayment(eq(BILL_ID), eq(PARTICIPANT_ID), any())).thenReturn(resp);
        MakePaymentRequest request = MakePaymentRequest.builder().amount(new BigDecimal("10.00")).build();

        assertSame(resp, controller.makePayment(BILL_ID, PARTICIPANT_ID, request).getBody());
        verify(useCase).makePayment(BILL_ID, PARTICIPANT_ID, request);

        when(security.canMakePayment(BILL_ID, PARTICIPANT_ID, OWNER)).thenReturn(false);
        assertThrows(AccessDeniedException.class,
                () -> controller.makePayment(BILL_ID, PARTICIPANT_ID, request));
 verify(useCase, org.mockito.Mockito.times(1)).makePayment(eq(BILL_ID), eq(PARTICIPANT_ID), any());
    }

    // ---------- UUID.fromString failure sites ----------

    @Test
    void gatedSitesNullUserIdIseBeforeAnyInteraction() {
        // SCHEDTRANSFER-OWNERSHIP-NULLNULL-001 symmetric site fixed (loop 155):
        // degenerate token fails closed in extractUserId (ISE) — was NPE at
        // UUID.fromString(userId) on all nine gated sites.
        authenticate(jwt(null, null));
        CreateSplitBillRequest createReq = createRequest(OWNER);

        assertThrows(IllegalStateException.class, () -> controller.getSplitBill(BILL_ID));
        assertThrows(IllegalStateException.class, () -> controller.updateSplitBill(BILL_ID, createReq));
        assertThrows(IllegalStateException.class, () -> controller.cancelSplitBill(BILL_ID));
        assertThrows(IllegalStateException.class, () -> controller.activateSplitBill(BILL_ID));
        assertThrows(IllegalStateException.class, () -> controller.settleSplitBill(BILL_ID));
        assertThrows(IllegalStateException.class, () -> controller.acceptSplitBill(BILL_ID, PARTICIPANT_ID));
        assertThrows(IllegalStateException.class, () -> controller.declineSplitBill(BILL_ID, PARTICIPANT_ID));
 assertThrows(IllegalStateException.class, () -> controller.addParticipant(BILL_ID, AddParticipantRequest.builder().build()));
 assertThrows(IllegalStateException.class, () -> controller.makePayment(BILL_ID, PARTICIPANT_ID, MakePaymentRequest.builder().amount(BigDecimal.ONE).build()));

        verifyNoInteractions(security, useCase);
    }

    @Test
    void gatedSitesNonUuidUserIdIaeBeforeAnyInteraction() {
        authenticate(jwt("not-a-uuid", null));

        assertThrows(IllegalArgumentException.class, () -> controller.getSplitBill(BILL_ID));
        assertThrows(IllegalArgumentException.class, () -> controller.cancelSplitBill(BILL_ID));
        assertThrows(IllegalArgumentException.class, () -> controller.makePayment(
                BILL_ID, PARTICIPANT_ID, MakePaymentRequest.builder().amount(BigDecimal.ONE).build()));
 assertThrows(IllegalArgumentException.class, () -> controller.updateSplitBill(BILL_ID, createRequest(OWNER)));
 assertThrows(IllegalArgumentException.class, () -> controller.activateSplitBill(BILL_ID));
 assertThrows(IllegalArgumentException.class, () -> controller.settleSplitBill(BILL_ID));
 assertThrows(IllegalArgumentException.class, () -> controller.addParticipant(BILL_ID, AddParticipantRequest.builder().build()));
 assertThrows(IllegalArgumentException.class, () -> controller.acceptSplitBill(BILL_ID, PARTICIPANT_ID));
 assertThrows(IllegalArgumentException.class, () -> controller.declineSplitBill(BILL_ID, PARTICIPANT_ID));

        verifyNoInteractions(security, useCase);
    }

    @Test
    void noAuthenticationIseExactMessageRepresentative() {
        SecurityContextHolder.clearContext();

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> controller.getSplitBill(BILL_ID));

        assertEquals("No valid JWT authentication found", thrown.getMessage());
        verifyNoInteractions(security, useCase);
    }
}
