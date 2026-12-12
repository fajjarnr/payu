package id.payu.transaction.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
 import org.mockito.InOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

 import id.payu.transaction.domain.port.in.ScheduledTransferUseCase;
 import id.payu.transaction.adapter.persistence.entity.ScheduledTransferEntity;
 import id.payu.transaction.interfaces.dto.CreateScheduledTransferRequest;
import id.payu.transaction.interfaces.dto.ScheduledTransferResponse;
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
 * Characterization of ScheduledTransferController (transaction-service).
 *
 * <p>Plain instantiation; bypassed container surface (not claimed):
 * @PreAuthorize (none on this controller — manual checks only), @Valid,
 * @Idempotent on create, parameter binding. Jwt helpers follow the
 * TransactionControllerConcurrencyIdempotencyTest shape (real Jwt builder,
 * iss filler claim because Spring rejects an empty claims map).
 *
 * <p>Pinned quirks (gate loop 107):
 * <ul>
 *   <li>SCHEDTRANSFER-OWNERSHIP-NULLNULL-001: verifyOwnership compares
 *       sender.toString() to userId with Objects.equals — a null sender AND
 *       a degenerate Jwt (no account_id, no sub) PASS ownership. Reachability
 *       is narrow (sender column nullable=false) but the pass-through is
 *       pinned with its competing fixture (non-null sender + degenerate Jwt
 *       -> denied). Ticketed P3.</li>
 *   <li>Case sensitivity splits by mechanism: create parses UUID.fromString
 *       (case-insensitive, uppercase subject ALLOWED) while verifyOwnership
 *       and the account list compare strings (uppercase subject DENIED).</li>
 *   <li>UUID.fromString failures are type-only pins (NPE messages vary by JVM).</li>
 * </ul>
 */
class ScheduledTransferControllerTest {

    private ScheduledTransferController controller;
    private ScheduledTransferUseCase useCase;

    private static final UUID OWNER = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
    private static final UUID OTHER = UUID.fromString("9e8d7c6b-5555-4abc-9def-0123456789ab");
    private static final UUID TRANSFER_ID = UUID.fromString("11111111-2222-4333-8444-555555555555");

    @BeforeEach
    void setUp() {
        useCase = mock(ScheduledTransferUseCase.class);
        controller = new ScheduledTransferController(useCase);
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

    private ScheduledTransferResponse responseWithSender(UUID senderAccountId) {
        return ScheduledTransferResponse.builder()
                .id(TRANSFER_ID)
                .senderAccountId(senderAccountId)
                .build();
    }

    private CreateScheduledTransferRequest createRequest(UUID senderAccountId) {
        return CreateScheduledTransferRequest.builder().senderAccountId(senderAccountId).build();
    }

    // ---------- create ----------

    @Test
    void createHappy201SameRequestAndResponseInstances() {
        authenticate(jwt(OWNER.toString(), "subject-distinct"));
        ScheduledTransferResponse created = responseWithSender(OWNER);
        when(useCase.createScheduledTransfer(any())).thenReturn(created);
        CreateScheduledTransferRequest request = createRequest(OWNER);

        ResponseEntity<ScheduledTransferResponse> r = controller.createScheduledTransfer(request);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertSame(created, r.getBody());
        verify(useCase).createScheduledTransfer(request);
    }

    @Test
    void createUppercaseSubjectAllowedParseSite() {
        authenticate(jwt(null, OWNER.toString().toUpperCase()));
        when(useCase.createScheduledTransfer(any())).thenReturn(responseWithSender(OWNER));

        ResponseEntity<ScheduledTransferResponse> r =
                controller.createScheduledTransfer(createRequest(OWNER));

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
    }

    @Test
    void createClaimWinsOverSubject() {
        authenticate(jwt(OWNER.toString(), OTHER.toString()));
        when(useCase.createScheduledTransfer(any())).thenReturn(responseWithSender(OWNER));

        assertEquals(HttpStatus.CREATED,
                controller.createScheduledTransfer(createRequest(OWNER)).getStatusCode());
    }

    @Test
    void createSubjectWinsWhenClaimIsOtherDenied() {
        authenticate(jwt(OTHER.toString(), OWNER.toString()));

        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.createScheduledTransfer(createRequest(OWNER)));

        assertEquals("Access denied: you don't own this resource", thrown.getMessage());
        verifyNoInteractions(useCase);
    }

    @Test
    void createNullSenderAccountDeniedNotSkipped() {
        authenticate(jwt(OWNER.toString(), null));

        assertThrows(AccessDeniedException.class,
                () -> controller.createScheduledTransfer(createRequest(null)));
        verifyNoInteractions(useCase);
    }

    @Test
    void createNullUserIdIseAndNonUuidIaeBeforeService() {
        authenticate(jwt(null, null));
        // SCHEDTRANSFER-OWNERSHIP-NULLNULL-001 fixed (loop 155): degenerate token
        // (neither account_id nor sub) fails closed in extractUserId (ISE) before
        // UUID.fromString — previously NPE on the null userId.
        assertThrows(IllegalStateException.class,
                () -> controller.createScheduledTransfer(createRequest(OWNER)));

        authenticate(jwt("not-a-uuid", null));
        assertThrows(IllegalArgumentException.class,
                () -> controller.createScheduledTransfer(createRequest(OWNER)));

        verifyNoInteractions(useCase);
    }

    @Test
    void createNoAuthenticationIseExactMessage() {
        SecurityContextHolder.clearContext();

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> controller.createScheduledTransfer(createRequest(OWNER)));

        assertEquals("No valid JWT authentication found", thrown.getMessage());
        verifyNoInteractions(useCase);
    }

    // ---------- get / ownership ----------

    @Test
    void getOwner200SameInstanceSingleFetch() {
        authenticate(jwt(OWNER.toString(), null));
        ScheduledTransferResponse owned = responseWithSender(OWNER);
        when(useCase.getScheduledTransfer(TRANSFER_ID)).thenReturn(owned);

        ResponseEntity<ScheduledTransferResponse> r = controller.getScheduledTransfer(TRANSFER_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(owned, r.getBody());
        verify(useCase, times(1)).getScheduledTransfer(TRANSFER_ID);
    }

    @Test
    void getOtherOwnerDenied() {
        authenticate(jwt(OTHER.toString(), null));
        when(useCase.getScheduledTransfer(TRANSFER_ID)).thenReturn(responseWithSender(OWNER));

        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.getScheduledTransfer(TRANSFER_ID));

        assertEquals("Access denied: you don't own this resource", thrown.getMessage());
    }

    @Test
    void getUppercaseSubjectDeniedStringCompareSite() {
        authenticate(jwt(null, OWNER.toString().toUpperCase()));
        when(useCase.getScheduledTransfer(TRANSFER_ID)).thenReturn(responseWithSender(OWNER));

        assertThrows(AccessDeniedException.class, () -> controller.getScheduledTransfer(TRANSFER_ID));
    }

    @Test
    void getBothNullOwnershipFailsClosedIseBeforeFetch() {
        // SCHEDTRANSFER-OWNERSHIP-NULLNULL-001 fixed (loop 155): both-null formerly
        // granted access (Objects.equals(null,null)); extractor now throws ISE
        // before any fetch.
        authenticate(jwt(null, null));

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> controller.getScheduledTransfer(TRANSFER_ID));

        assertEquals("No valid JWT authentication found", thrown.getMessage());
        verifyNoInteractions(useCase);
    }

    @Test
    void getNonNullSenderDegenerateJwtIseBeforeFetch() {
        // Loop 155 flip: degenerate token now ISE in extractUserId, before fetch
        // (was AccessDenied after fetch).
        authenticate(jwt(null, null));

        assertThrows(IllegalStateException.class, () -> controller.getScheduledTransfer(TRANSFER_ID));
        verifyNoInteractions(useCase);
    }

    @Test
    void getNoAuthenticationIseBeforeAnyServiceCall() {
        SecurityContextHolder.clearContext();

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> controller.getScheduledTransfer(TRANSFER_ID));

        assertEquals("No valid JWT authentication found", thrown.getMessage());
        verifyNoInteractions(useCase);
    }

    @Test
    void getNonJwtPrincipalIseBeforeAnyServiceCall() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("plain-principal", null, List.of()));

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> controller.getScheduledTransfer(TRANSFER_ID));

        assertEquals("No valid JWT authentication found", thrown.getMessage());
        verifyNoInteractions(useCase);
    }

    // ---------- account list ----------

    @Test
    void getAccountTransfersOwner200SameList() {
        authenticate(jwt(OWNER.toString(), null));
        List<ScheduledTransferEntity> transfers = List.of(ScheduledTransferEntity.builder().id(TRANSFER_ID).build());
        when(useCase.getAccountScheduledTransfers(OWNER)).thenReturn(transfers);

        ResponseEntity<List<ScheduledTransferEntity>> r = controller.getAccountScheduledTransfers(OWNER);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(transfers, r.getBody());
    }

    @Test
    void getAccountTransfersMismatchAndUppercaseDenied() {
        authenticate(jwt(OTHER.toString(), null));
        assertThrows(AccessDeniedException.class, () -> controller.getAccountScheduledTransfers(OWNER));

        authenticate(jwt(null, OWNER.toString().toUpperCase()));
        assertThrows(AccessDeniedException.class, () -> controller.getAccountScheduledTransfers(OWNER));

        verify(useCase, never()).getAccountScheduledTransfers(any());
    }

    // ---------- mutators behind verifyOwnership ----------

    @Test
    void updateHappyInOrderFetchThenUpdate() {
        authenticate(jwt(OWNER.toString(), null));
        ScheduledTransferResponse owned = responseWithSender(OWNER);
        ScheduledTransferResponse updated = responseWithSender(OWNER);
        when(useCase.getScheduledTransfer(TRANSFER_ID)).thenReturn(owned);
        CreateScheduledTransferRequest request = createRequest(OWNER);
        when(useCase.updateScheduledTransfer(TRANSFER_ID, request)).thenReturn(updated);

        ResponseEntity<ScheduledTransferResponse> r = controller.updateScheduledTransfer(TRANSFER_ID, request);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(updated, r.getBody());
        InOrder ord = org.mockito.Mockito.inOrder(useCase);
        ord.verify(useCase).getScheduledTransfer(TRANSFER_ID);
        ord.verify(useCase).updateScheduledTransfer(TRANSFER_ID, request);
    }

    @Test
    void cancelDeniedNeverCallsMutator() {
        authenticate(jwt(OTHER.toString(), null));
        when(useCase.getScheduledTransfer(TRANSFER_ID)).thenReturn(responseWithSender(OWNER));

        assertThrows(AccessDeniedException.class, () -> controller.cancelScheduledTransfer(TRANSFER_ID));

        verify(useCase, times(1)).getScheduledTransfer(TRANSFER_ID);
        verify(useCase, never()).cancelScheduledTransfer(any());
    }

    @Test
    void pauseHappyInOrder() {
        authenticate(jwt(OWNER.toString(), null));
        when(useCase.getScheduledTransfer(TRANSFER_ID)).thenReturn(responseWithSender(OWNER));
        ScheduledTransferResponse paused = responseWithSender(OWNER);
        when(useCase.pauseScheduledTransfer(TRANSFER_ID)).thenReturn(paused);

        ResponseEntity<ScheduledTransferResponse> r = controller.pauseScheduledTransfer(TRANSFER_ID);

        assertSame(paused, r.getBody());
        InOrder ord = org.mockito.Mockito.inOrder(useCase);
        ord.verify(useCase).getScheduledTransfer(TRANSFER_ID);
        ord.verify(useCase).pauseScheduledTransfer(TRANSFER_ID);
    }

    @Test
    void resumeHappyInOrder() {
        authenticate(jwt(OWNER.toString(), null));
        when(useCase.getScheduledTransfer(TRANSFER_ID)).thenReturn(responseWithSender(OWNER));
        ScheduledTransferResponse resumed = responseWithSender(OWNER);
        when(useCase.resumeScheduledTransfer(TRANSFER_ID)).thenReturn(resumed);

        ResponseEntity<ScheduledTransferResponse> r = controller.resumeScheduledTransfer(TRANSFER_ID);

        assertSame(resumed, r.getBody());
        InOrder ord = org.mockito.Mockito.inOrder(useCase);
        ord.verify(useCase).getScheduledTransfer(TRANSFER_ID);
        ord.verify(useCase).resumeScheduledTransfer(TRANSFER_ID);
    }

    @Test
    void cancelHappyReturnsMutatorResultNotOwnershipFetch() {
        authenticate(jwt(OWNER.toString(), null));
        when(useCase.getScheduledTransfer(TRANSFER_ID)).thenReturn(responseWithSender(OWNER));
        ScheduledTransferResponse cancelled = responseWithSender(OWNER);
        when(useCase.cancelScheduledTransfer(TRANSFER_ID)).thenReturn(cancelled);

        ResponseEntity<ScheduledTransferResponse> r = controller.cancelScheduledTransfer(TRANSFER_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(cancelled, r.getBody());
 InOrder cord = org.mockito.Mockito.inOrder(useCase);
 cord.verify(useCase).getScheduledTransfer(TRANSFER_ID);
 cord.verify(useCase).cancelScheduledTransfer(TRANSFER_ID);
    }
}
