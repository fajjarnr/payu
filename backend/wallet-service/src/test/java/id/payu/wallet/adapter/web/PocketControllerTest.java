package id.payu.wallet.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.api.common.exception.BusinessException;
import id.payu.api.common.response.ApiResponse;
 import id.payu.wallet.domain.port.in.PocketUseCase;
import id.payu.wallet.domain.model.Pocket;
import id.payu.wallet.domain.model.PocketStatus;
import id.payu.wallet.interfaces.dto.CreatePocketRequest;
import id.payu.wallet.interfaces.dto.PocketResponse;
import id.payu.wallet.interfaces.dto.PocketTransactionRequest;
import id.payu.wallet.interfaces.dto.TotalBalanceResponse;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Characterization of PocketController (wallet-service).
 *
 * <p>Plain instantiation with a mocked Jwt passed as the @AuthenticationPrincipal
 * parameter (no SecurityContext involved). Bypassed container surface (not
 * claimed): @Idempotent, @Audited, @Valid, parameter binding.
 *
 * <p>POCKET-REVERSED-EQUALS-NPE-001 FIXED (loop 155): extractAccountId fails
 * closed (ISE) on a null/degenerate Jwt before any fetch or persistence, and
 * ownership sites use Objects.equals(authenticated, pocketOwner) — a null
 * pocket owner with a present user remains a plain 403 PKT_403.
 */
class PocketControllerTest {

    private PocketController controller;
    private PocketUseCase useCase;

    private static final String OWNER = "acc-owner-1";
    private static final UUID POCKET_ID = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");

    @BeforeEach
    void setUp() {
        useCase = mock(PocketUseCase.class);
        controller = new PocketController(useCase);
    }

    private Jwt jwt(String accountIdClaim, String subject) {
        Jwt mock = mock(Jwt.class);
        when(mock.getClaimAsString("account_id")).thenReturn(accountIdClaim);
        when(mock.getSubject()).thenReturn(subject);
        return mock;
    }

    private Pocket pocket(String accountId) {
        return Pocket.builder()
                .id(POCKET_ID)
                .accountId(accountId)
                .name("Savings")
                .description("Trip fund")
                .currency("IDR")
                .balance(new BigDecimal("75000.00"))
                .status(PocketStatus.ACTIVE)
                .createdAt(LocalDateTime.of(2026, 1, 1, 9, 0))
                .updatedAt(LocalDateTime.of(2026, 1, 2, 9, 0))
                .build();
    }

    private void assertPocketResponse(PocketResponse r, String accountId) {
        assertEquals(POCKET_ID, r.getId());
        assertEquals(accountId, r.getAccountId());
        assertEquals("Savings", r.getName());
        assertEquals("Trip fund", r.getDescription());
        assertEquals("IDR", r.getCurrency());
        assertEquals(new BigDecimal("75000.00"), r.getBalance());
        assertEquals("ACTIVE", r.getStatus());
        assertEquals(LocalDateTime.of(2026, 1, 1, 9, 0), r.getCreatedAt());
        assertEquals(LocalDateTime.of(2026, 1, 2, 9, 0), r.getUpdatedAt());
    }

    // ---------- create / lists / total ----------

    @Test
    void createPocket200ForwardsExtractedAccount() {
        Jwt jwt = jwt(OWNER, "subject-other");
        when(useCase.createPocket(eq(OWNER), eq("Savings"), eq("Trip fund"), eq("IDR")))
                .thenReturn(pocket(OWNER));
        CreatePocketRequest request = new CreatePocketRequest();
        request.setName("Savings");
        request.setDescription("Trip fund");
        request.setCurrency("IDR");

        ResponseEntity<ApiResponse<PocketResponse>> r = controller.createPocket(request, jwt);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertPocketResponse(r.getBody().getData(), OWNER);
    }

    @Test
    void createPocketSubjectFallbackWhenClaimAbsent() {
        Jwt jwt = jwt(null, "subject-42");
        when(useCase.createPocket(eq("subject-42"), any(), any(), any())).thenReturn(pocket("subject-42"));
        CreatePocketRequest request = new CreatePocketRequest();

        controller.createPocket(request, jwt);

        verify(useCase).createPocket(eq("subject-42"), any(), any(), any());
    }

    @Test
    void getPocketsAndByCurrencyMapInOrder() {
        Jwt jwt = jwt(OWNER, null);
        Pocket other = Pocket.builder().id(UUID.fromString("9e8d7c6b-5432-4fed-cba9-876543210fed")).accountId(OWNER).name("Backup").description("Trip fund").currency("IDR").balance(new BigDecimal("75000.00")).status(PocketStatus.FROZEN).createdAt(LocalDateTime.of(2026, 1, 1, 9, 0)).updatedAt(LocalDateTime.of(2026, 1, 2, 9, 0)).build();
        when(useCase.getPocketsByAccountId(OWNER)).thenReturn(List.of(pocket(OWNER), other));
        ResponseEntity<ApiResponse<List<PocketResponse>>> r = controller.getPockets(jwt);
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(2, r.getBody().getData().size());
        assertPocketResponse(r.getBody().getData().get(0), OWNER);
        assertEquals(UUID.fromString("9e8d7c6b-5432-4fed-cba9-876543210fed"), r.getBody().getData().get(1).getId());
        assertEquals("FROZEN", r.getBody().getData().get(1).getStatus());
        assertEquals("Backup", r.getBody().getData().get(1).getName());

        when(useCase.getPocketsByAccountIdAndCurrency(OWNER, "IDR")).thenReturn(List.of(pocket(OWNER)));
        ResponseEntity<ApiResponse<List<PocketResponse>>> byCurrency =
                controller.getPocketsByCurrency("IDR", jwt);
        assertEquals(1, byCurrency.getBody().getData().size());
        verify(useCase).getPocketsByAccountIdAndCurrency(OWNER, "IDR");
    }

    @Test
    void totalBalanceFieldsFromExtractedAccountAndService() {
        Jwt jwt = jwt(OWNER, null);
        when(useCase.getTotalBalanceInCurrency(OWNER, "USD")).thenReturn(new BigDecimal("123.45"));

        ResponseEntity<ApiResponse<TotalBalanceResponse>> r = controller.getTotalBalance("USD", jwt);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        TotalBalanceResponse data = r.getBody().getData();
        assertEquals(OWNER, data.getAccountId());
        assertEquals("USD", data.getTargetCurrency());
        assertEquals(new BigDecimal("123.45"), data.getTotalBalance());
    }

    // ---------- getPocket ownership ----------

    @Test
    void getPocketOwner200() {
        Jwt jwt = jwt(OWNER, null);
        Pocket owned = pocket(OWNER);
        when(useCase.getPocketById(POCKET_ID)).thenReturn(Optional.of(owned));

        ResponseEntity<ApiResponse<PocketResponse>> r = controller.getPocket(POCKET_ID, jwt);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertPocketResponse(r.getBody().getData(), OWNER);
    }

    @Test
    void getPocketOtherOwner403Exact() {
        Jwt jwt = jwt("acc-other", null);
        when(useCase.getPocketById(POCKET_ID)).thenReturn(Optional.of(pocket(OWNER)));

        ResponseEntity<ApiResponse<PocketResponse>> r = controller.getPocket(POCKET_ID, jwt);

        assertEquals(HttpStatus.FORBIDDEN, r.getStatusCode());
        assertFalse(r.getBody().isSuccess());
        assertEquals("PKT_403", r.getBody().getError().getCode());
        assertEquals("Not authorized to access this pocket", r.getBody().getError().getMessage());
    }

    @Test
    void getPocketNullOwnerWithPresentUser403NotPass() {
        Jwt jwt = jwt(OWNER, null);
        when(useCase.getPocketById(POCKET_ID)).thenReturn(Optional.of(pocket(null)));

        ResponseEntity<ApiResponse<PocketResponse>> r = controller.getPocket(POCKET_ID, jwt);

        assertEquals(HttpStatus.FORBIDDEN, r.getStatusCode());
        assertEquals("PKT_403", r.getBody().getError().getCode());
    }

    @Test
    void getPocketNullUserFailsClosedIseBeforeFetch() {
        // Loop 155 flip: extraction precedes the fetch, so the former stub is
        // dead — assert ISE + zero use-case interaction instead of NPE.
        Jwt jwt = jwt(null, null);

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> controller.getPocket(POCKET_ID, jwt));

        assertEquals("No valid JWT authentication found", thrown.getMessage());
        verifyNoInteractions(useCase);
    }

    @Test
    void getPocketNullJwtFailsClosedIse() {
        // F2 (loop 155): a null @AuthenticationPrincipal must not NPE inside
        // the extractor dereference.
        assertThrows(IllegalStateException.class, () -> controller.getPocket(POCKET_ID, null));
        verifyNoInteractions(useCase);
    }

    @Test
    void getPocketAbsentThrowsPocketNotFoundWithCodeWAL007() {
        Jwt jwt = jwt(OWNER, null);
        when(useCase.getPocketById(POCKET_ID)).thenReturn(Optional.empty());

        BusinessException thrown = assertThrows(BusinessException.class,
                () -> controller.getPocket(POCKET_ID, jwt));

        assertEquals("WAL_007", thrown.getCode());
        assertEquals(POCKET_ID.toString(), thrown.getMessage());
    }

    // ---------- mutations ----------

    private PocketTransactionRequest txRequest() {
        PocketTransactionRequest request = new PocketTransactionRequest();
        request.setAmount(new BigDecimal("250.00"));
        request.setReferenceId("ref-1");
        return request;
    }

    @Test
    void creditHappy200NullDataCaptorArgs() {
        Jwt jwt = jwt(OWNER, null);
        when(useCase.getPocketById(POCKET_ID)).thenReturn(Optional.of(pocket(OWNER)));

        ResponseEntity<ApiResponse<Void>> r = controller.creditPocket(POCKET_ID, txRequest(), jwt);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());
        assertNull(r.getBody().getData());
        verify(useCase).creditPocket(POCKET_ID, new BigDecimal("250.00"), "ref-1");
    }

    @Test
    void creditOtherOwner403ExactAndMutatorNever() {
        Jwt jwt = jwt("acc-other", null);
        when(useCase.getPocketById(POCKET_ID)).thenReturn(Optional.of(pocket(OWNER)));

        ResponseEntity<ApiResponse<Void>> r = controller.creditPocket(POCKET_ID, txRequest(), jwt);

        assertEquals(HttpStatus.FORBIDDEN, r.getStatusCode());
        assertEquals("PKT_403", r.getBody().getError().getCode());
        assertEquals("Not authorized to credit this pocket", r.getBody().getError().getMessage());
        verify(useCase, never()).creditPocket(any(), any(), any());
    }

    @Test
    void creditNullUserIseAndMutatorNever() {
        Jwt jwt = jwt(null, null);

        assertThrows(IllegalStateException.class, () -> controller.creditPocket(POCKET_ID, txRequest(), jwt));
        verifyNoInteractions(useCase);
    }

    @Test
    void debitNullUserIseAndMutatorNever() {
        // Representative pin for the remaining mutation sites (freeze /
        // unfreeze / close share the single extractor; no null-user pins
        // existed for them pre-loop-155).
        Jwt jwt = jwt(null, null);

        assertThrows(IllegalStateException.class, () -> controller.debitPocket(POCKET_ID, txRequest(), jwt));
        verifyNoInteractions(useCase);
    }

    @Test
    void degenerateTokenFailsClosedOnCreateListAndTotal() {
        // F4 (loop 155): non-ownership extractor callers formerly propagated
        // a null accountId into createPocket persistence / findByAccountId
        // list+total queries; now fail-fast ISE with no use-case call.
        Jwt jwt = jwt(null, null);
        CreatePocketRequest request = new CreatePocketRequest();
        request.setName("Savings");
        request.setDescription("Trip fund");
        request.setCurrency("IDR");

        assertThrows(IllegalStateException.class, () -> controller.createPocket(request, jwt));
        assertThrows(IllegalStateException.class, () -> controller.getPockets(jwt));
        assertThrows(IllegalStateException.class, () -> controller.getPocketsByCurrency("IDR", jwt));
        assertThrows(IllegalStateException.class, () -> controller.getTotalBalance("IDR", jwt));
        verifyNoInteractions(useCase);
    }

    @Test
    void debitHappyAndDeniedMessage() {
        Jwt jwt = jwt(OWNER, null);
        when(useCase.getPocketById(POCKET_ID)).thenReturn(Optional.of(pocket(OWNER)));

        ResponseEntity<ApiResponse<Void>> ok = controller.debitPocket(POCKET_ID, txRequest(), jwt);
        assertEquals(HttpStatus.OK, ok.getStatusCode());
        verify(useCase).debitPocket(POCKET_ID, new BigDecimal("250.00"), "ref-1");

        Jwt other = jwt("acc-other", null);
        ResponseEntity<ApiResponse<Void>> denied = controller.debitPocket(POCKET_ID, txRequest(), other);
        assertEquals(HttpStatus.FORBIDDEN, denied.getStatusCode());
        assertEquals("Not authorized to debit this pocket", denied.getBody().getError().getMessage());
        verify(useCase, org.mockito.Mockito.times(1)).debitPocket(any(), any(), any());
    }

    @Test
    void freezeUnfreezeCloseHappyPathsDelegation() {
        Jwt jwt = jwt(OWNER, null);
        when(useCase.getPocketById(POCKET_ID)).thenReturn(Optional.of(pocket(OWNER)));

        assertEquals(HttpStatus.OK, controller.freezePocket(POCKET_ID, jwt).getStatusCode());
        assertEquals(HttpStatus.OK, controller.unfreezePocket(POCKET_ID, jwt).getStatusCode());
        assertEquals(HttpStatus.OK, controller.closePocket(POCKET_ID, jwt).getStatusCode());
        verify(useCase).freezePocket(POCKET_ID);
        verify(useCase).unfreezePocket(POCKET_ID);
        verify(useCase).closePocket(POCKET_ID);
    }

    @Test
    void freezeUnfreezeCloseDeniedMessagesPerOperation() {
        Jwt other = jwt("acc-other", null);
        when(useCase.getPocketById(POCKET_ID)).thenReturn(Optional.of(pocket(OWNER)));

        assertEquals("Not authorized to freeze this pocket",
                controller.freezePocket(POCKET_ID, other).getBody().getError().getMessage());
        assertEquals("Not authorized to unfreeze this pocket",
                controller.unfreezePocket(POCKET_ID, other).getBody().getError().getMessage());
        assertEquals("Not authorized to close this pocket",
                controller.closePocket(POCKET_ID, other).getBody().getError().getMessage());
        verify(useCase, never()).freezePocket(any());
        verify(useCase, never()).unfreezePocket(any());
        verify(useCase, never()).closePocket(any());
    }

    @Test
    void mutationAbsentPocketThrowsPocketNotFoundBeforeMutator() {
        Jwt jwt = jwt(OWNER, null);
        when(useCase.getPocketById(POCKET_ID)).thenReturn(Optional.empty());

        BusinessException thrown = assertThrows(BusinessException.class,
                () -> controller.freezePocket(POCKET_ID, jwt));

        assertEquals("WAL_007", thrown.getCode());
        verify(useCase, never()).freezePocket(any());
    }
}
