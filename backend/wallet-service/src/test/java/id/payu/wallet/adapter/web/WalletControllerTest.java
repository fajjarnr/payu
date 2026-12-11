package id.payu.wallet.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.api.common.response.ApiResponse;
import id.payu.wallet.application.exception.WalletNotFoundException;
import id.payu.wallet.domain.model.LedgerEntry;
import id.payu.wallet.domain.model.Wallet;
import id.payu.wallet.domain.model.WalletTransaction;
import id.payu.wallet.domain.port.in.WalletUseCase;
import id.payu.wallet.interfaces.dto.BalanceResponse;
import id.payu.wallet.interfaces.dto.CreditRequest;
import id.payu.wallet.interfaces.dto.ReserveBalanceRequest;
import id.payu.wallet.interfaces.dto.ReserveBalanceResponse;
import id.payu.wallet.interfaces.dto.ReverseTransferRequest;
import id.payu.wallet.interfaces.dto.TransferRequest;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Characterization of WalletController (wallet-service) controller-body logic.
 *
 * <p>Plain instantiation with manual mocks; existing MockMvc suites
 * (WalletSecurityTest, concurrency/idempotency) and the two thin plain tests
 * (ownership trusted-bypass on getBalance, transfer happy/denied) are NOT
 * duplicated — this class pins what they leave open: the full
 * isTrustedServiceRequest matrix, per-gate exact messages, reservation
 * ownership wrap semantics, and ledger cross-account filtering. Real Jwt
 * fixtures via builder (absent claims read null naturally); context cleared
 * in BOTH setup and teardown.
 *
 * <p>Declared exclusions (plain-harness-only, MVC-unreachable): null
 * trustedServiceClientId ctor arg (production @Value defaults), null
 * accountId path param reaching ownership (both-null Objects.equals pass),
 * null request bodies. Bypassed: @PreAuthorize, @Idempotent, @Audited,
 * @Valid, @RequestParam defaults.
 */
class WalletControllerTest {

    private WalletController controller;
    private WalletUseCase useCase;

    private static final String TRUSTED_CLIENT = "payu-backend";
    private static final String OWNER = "acc-owner-1";
    private static final String ACCOUNT = "ACC-001";

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        useCase = mock(WalletUseCase.class);
        controller = new WalletController(useCase, TRUSTED_CLIENT);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private Jwt jwt(String subject, String accountId, String azp, String preferredUsername) {
        Jwt.Builder builder = Jwt.withTokenValue("token-value")
                .header("alg", "none")
                .claim("iss", "https://idp.example/payu");
        if (subject != null) {
            builder.subject(subject);
        }
        if (accountId != null) {
            builder.claim("account_id", accountId);
        }
        if (azp != null) {
            builder.claim("azp", azp);
        }
        if (preferredUsername != null) {
            builder.claim("preferred_username", preferredUsername);
        }
        return builder.build();
    }

    private void authenticate(Jwt jwt) {
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }

    private void authenticateOwner() {
        authenticate(jwt(OWNER, OWNER, null, null));
    }

    private CreditRequest creditRequest() {
        CreditRequest request = new CreditRequest();
        request.setAmount(new BigDecimal("5000.00"));
        request.setReferenceId("ref-c1");
        request.setDescription("topup");
        return request;
    }

    // ---------- status ----------

    @Test
    void walletStatusLiteralMapWithoutAuth() {
        ResponseEntity<ApiResponse<Map<String, Object>>> r = controller.getWalletStatus();

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(Map.of("service", "wallet-service", "status", "UP", "version", "1.0.0"),
                r.getBody().getData());
    }

    // ---------- trusted-service matrix via credit gate ----------

    private void assertCreditOutcome(boolean trusted, Jwt jwt) {
        authenticate(jwt);
        CreditRequest request = creditRequest();
        if (trusted) {
            ResponseEntity<ApiResponse<Map<String, String>>> r = controller.credit(ACCOUNT, request);
            assertEquals(HttpStatus.OK, r.getStatusCode());
            assertEquals(Map.of("status", "CREDITED", "accountId", ACCOUNT), r.getBody().getData());
            verify(useCase).credit(eq(ACCOUNT), eq(new BigDecimal("5000.00")), eq("ref-c1"), eq("topup"));
        } else {
            AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                    () -> controller.credit(ACCOUNT, request));
            assertEquals("Only trusted services may credit wallets", thrown.getMessage());
            verify(useCase, never()).credit(any(), any(), any(), any());
        }
    }

    @Test
    void trustedMatrixAzpMatchNoAccountClaimTrusted() {
        assertCreditOutcome(true, jwt("svc-subject", null, TRUSTED_CLIENT, null));
    }

    @Test
    void trustedMatrixAzpMatchAccountClaimPlusServiceAccountTrusted() {
        assertCreditOutcome(true, jwt("svc-subject", "acc-x", TRUSTED_CLIENT, "service-account-billing"));
    }

    @Test
    void trustedMatrixShortCircuitNoAccountClaimEvenWithNonServiceUsername() {
        // !hasUserAccountId alone satisfies the OR branch — preferred_username is irrelevant
        assertCreditOutcome(true, jwt("svc-subject", null, TRUSTED_CLIENT, "alice"));
    }

    @Test
    void trustedMatrixServiceAccountPrefixOnlyTrusted() {
        assertCreditOutcome(true, jwt("svc-subject", "acc-x", TRUSTED_CLIENT, "service-account-"));
    }

    @Test
    void trustedMatrixAzpMismatchDeniedEvenWithServiceAccountName() {
        assertCreditOutcome(false, jwt("svc-subject", "acc-x", "other-client", "service-account-x"));
    }

    @Test
    void trustedMatrixAzpMatchAccountClaimNoServiceNameDenied() {
        assertCreditOutcome(false, jwt("svc-subject", "acc-x", TRUSTED_CLIENT, null));
        assertCreditOutcome(false, jwt("svc-subject", "acc-x", TRUSTED_CLIENT, "alice"));
    }

    @Test
    void creditNoAuthIsAccessDeniedNotISE() {
        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.credit(ACCOUNT, creditRequest()));
        assertEquals("Only trusted services may credit wallets", thrown.getMessage());
        verify(useCase, never()).credit(any(), any(), any(), any());
    }

    // ---------- reverse / transfer gates ----------

    private ReverseTransferRequest reverseRequest(UUID refundId) {
        ReverseTransferRequest request = new ReverseTransferRequest();
        request.setSenderAccountId("sender-1");
        request.setRecipientAccountId("recipient-2");
        request.setAmount(new BigDecimal("77000.00"));
        request.setCurrency("IDR");
        request.setRefundId(refundId);
        request.setDescription("chargeback");
        return request;
    }

    @Test
    void reverseUntrustedExactMessageUseCaseNever() {
        authenticateOwner();
        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.reverseTransfer(reverseRequest(UUID.randomUUID())));
        assertEquals("Only trusted services may reverse wallet transfers", thrown.getMessage());
        verify(useCase, never()).reverseTransfer(any(), any(), any(), any(), any(), any());
    }

    @Test
    void reverseHappyCaptorAndBody() {
        authenticate(jwt("svc-subject", null, TRUSTED_CLIENT, null));
        UUID refundId = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");

        ResponseEntity<ApiResponse<Map<String, String>>> r =
                controller.reverseTransfer(reverseRequest(refundId));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(Map.of("status", "REVERSED", "refundId", refundId.toString()), r.getBody().getData());
        verify(useCase).reverseTransfer(eq("sender-1"), eq("recipient-2"),
                eq(new BigDecimal("77000.00")), eq("IDR"), eq(refundId), eq("chargeback"));
    }

    @Test
    void reverseNullRefundIdNpesAfterUseCaseMutation() {
        authenticate(jwt("svc-subject", null, TRUSTED_CLIENT, null));

        assertThrows(NullPointerException.class,
                () -> controller.reverseTransfer(reverseRequest(null)));
        verify(useCase).reverseTransfer(any(), any(), any(), any(), any(), any());
    }

    private TransferRequest transferRequest() {
        TransferRequest request = new TransferRequest();
        request.setSenderAccountId("sender-1");
        request.setRecipientAccountId("recipient-2");
        request.setAmount(new BigDecimal("88000.00"));
        request.setCurrency("IDR");
        request.setReferenceId("ref-t1");
        request.setDescription("move funds");
        return request;
    }

    @Test
    void transferUntrustedExactMessageNoInteractions() {
        authenticateOwner();
        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.transfer(transferRequest()));
        assertEquals("Only trusted services may transfer between wallets", thrown.getMessage());
        verifyNoInteractions(useCase);
    }

    @Test
    void transferNullTxIdNpesInMapOfAfterUseCase() {
        authenticate(jwt("svc-subject", null, TRUSTED_CLIENT, null));
        when(useCase.transfer(any(), any(), any(), any(), any(), any())).thenReturn(null);

        assertThrows(NullPointerException.class, () -> controller.transfer(transferRequest()));
        verify(useCase).transfer(eq("sender-1"), eq("recipient-2"), eq(new BigDecimal("88000.00")),
                eq("IDR"), eq("ref-t1"), eq("move funds"));
    }

    // ---------- getBalance ----------

    private Wallet walletFixture() {
        Wallet wallet = new Wallet();
        wallet.setAccountId("wallet-other-acc");
        wallet.setBalance(new BigDecimal("700.0000"));
        wallet.setReservedBalance(new BigDecimal("200.0000"));
        wallet.setCurrency("IDR");
        return wallet;
    }

    @Test
    void getBalanceOwnerPathAccountWinsAvailableDerived() {
        authenticateOwner();
        when(useCase.getWalletByAccountId(OWNER)).thenReturn(Optional.of(walletFixture()));

        ResponseEntity<ApiResponse<BalanceResponse>> r = controller.getBalance(OWNER);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        BalanceResponse body = r.getBody().getData();
        assertEquals(OWNER, body.getAccountId());
        assertEquals(new BigDecimal("700.0000"), body.getBalance());
        assertEquals(new BigDecimal("500.0000"), body.getAvailableBalance());
        assertEquals(new BigDecimal("200.0000"), body.getReservedBalance());
        assertEquals("IDR", body.getCurrency());
    }

    @Test
    void getBalanceAbsentOwnerPathExactNotFoundMessage() {
        authenticate(jwt("ACC-001", "ACC-001", null, null));
        when(useCase.getWalletByAccountId("ACC-001")).thenReturn(Optional.empty());

        WalletNotFoundException thrown = assertThrows(WalletNotFoundException.class,
                () -> controller.getBalance("ACC-001"));
        assertEquals("Wallet with id 'ACC-001' not found", thrown.getMessage());
    }

    @Test
    void getBalanceDeniedExactMessageUseCaseUntouched() {
        authenticate(jwt("acc-other", "acc-other", null, null));

        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.getBalance(ACCOUNT));
        assertEquals("Access denied: you don't own this resource", thrown.getMessage());
        verifyNoInteractions(useCase);
    }

    // ---------- reserve ----------

    @Test
    void reserveHappyCaptorAndBody() {
        authenticateOwner();
        ReserveBalanceRequest request = new ReserveBalanceRequest();
        request.setAmount(new BigDecimal("125000.00"));
        request.setReferenceId("ref-r1");
        when(useCase.reserveBalance(OWNER, new BigDecimal("125000.00"), "ref-r1")).thenReturn("res-1");

        ResponseEntity<ApiResponse<ReserveBalanceResponse>> r = controller.reserveBalance(OWNER, request);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        ReserveBalanceResponse body = r.getBody().getData();
        assertEquals("res-1", body.getReservationId());
        assertEquals(OWNER, body.getAccountId());
        assertEquals("ref-r1", body.getReferenceId());
        assertEquals("RESERVED", body.getStatus());
        verify(useCase).reserveBalance(OWNER, new BigDecimal("125000.00"), "ref-r1");
    }

    @Test
    void reserveDeniedNever() {
        authenticate(jwt("acc-other", "acc-other", null, null));
        ReserveBalanceRequest request = new ReserveBalanceRequest();
        request.setAmount(BigDecimal.ONE);
        request.setReferenceId("r");

        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.reserveBalance(ACCOUNT, request));
        assertEquals("Access denied: you don't own this resource", thrown.getMessage());
        verify(useCase, never()).reserveBalance(any(), any(), any());
    }

    // ---------- commit / release reservation ownership ----------

    @Test
    void commitHappyOwnerBody() {
        authenticateOwner();
        when(useCase.getAccountIdByReservationId("res-1")).thenReturn(OWNER);

        ResponseEntity<ApiResponse<Map<String, String>>> r = controller.commitReservation("res-1");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(Map.of("status", "COMMITTED", "reservationId", "res-1"), r.getBody().getData());
        verify(useCase).commitReservation("res-1");
    }

    @Test
    void commitMismatchDeniedCommitNever() {
        authenticateOwner();
        when(useCase.getAccountIdByReservationId("res-1")).thenReturn("acc-other");

        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.commitReservation("res-1"));
        assertEquals("Access denied: you don't own this resource", thrown.getMessage());
        verify(useCase, never()).commitReservation(any());
    }

    @Test
    void commitTrustedBypassesLookupEntirely() {
        authenticate(jwt("service-account-payu-backend", null, TRUSTED_CLIENT, "service-account-payu-backend"));

        ResponseEntity<ApiResponse<Map<String, String>>> r = controller.commitReservation("res-9");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        verify(useCase, never()).getAccountIdByReservationId(any());
        verify(useCase).commitReservation("res-9");
    }

    @Test
    void commitNoAuthISEBeforeLookup() {
        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> controller.commitReservation("res-1"));
        assertEquals("No valid JWT authentication found", thrown.getMessage());
        verify(useCase, never()).getAccountIdByReservationId(any());
    }

    @Test
    void commitLookupThrowsWrappedRuntimeExactCause() {
        authenticateOwner();
        RuntimeException boom = new RuntimeException("db down");
        doThrow(boom).when(useCase).getAccountIdByReservationId("res-1");

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> controller.commitReservation("res-1"));
        assertEquals(RuntimeException.class, thrown.getClass());
        assertEquals("Unable to verify reservation ownership due to internal error", thrown.getMessage());
        assertSame(boom, thrown.getCause());
        verify(useCase, never()).commitReservation(any());
    }

    @Test
    void commitOwnerNullWrappedNpeCause() {
        authenticateOwner();
        when(useCase.getAccountIdByReservationId("res-1")).thenReturn(null);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> controller.commitReservation("res-1"));
        assertEquals("Unable to verify reservation ownership due to internal error", thrown.getMessage());
        assertEquals(NullPointerException.class, thrown.getCause().getClass());
        verify(useCase, never()).commitReservation(any());
    }

    @Test
    void commitNullUserDeniedNotWrapped() {
        authenticate(jwt(null, null, null, null));
        when(useCase.getAccountIdByReservationId("res-1")).thenReturn(OWNER);

        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.commitReservation("res-1"));
        assertEquals("Access denied: you don't own this resource", thrown.getMessage());
        verify(useCase, never()).commitReservation(any());
    }

    @Test
    void releaseHappyOwnerAndMismatchDenied() {
        authenticateOwner();
        when(useCase.getAccountIdByReservationId("res-2")).thenReturn(OWNER);

        ResponseEntity<ApiResponse<Map<String, String>>> r = controller.releaseReservation("res-2");
        assertEquals(Map.of("status", "RELEASED", "reservationId", "res-2"), r.getBody().getData());
        verify(useCase).releaseReservation("res-2");

        when(useCase.getAccountIdByReservationId("res-2")).thenReturn("acc-other");
        AccessDeniedException denied = assertThrows(AccessDeniedException.class,
                () -> controller.releaseReservation("res-2"));
        assertEquals("Access denied: you don't own this resource", denied.getMessage());
        verify(useCase, times(1)).releaseReservation(any());
    }

    @Test
    void releaseLookupThrowsWrapped() {
        authenticateOwner();
        RuntimeException boom = new RuntimeException("db down");
        doThrow(boom).when(useCase).getAccountIdByReservationId("res-2");

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> controller.releaseReservation("res-2"));
        assertEquals(RuntimeException.class, thrown.getClass());
        assertEquals("Unable to verify reservation ownership due to internal error", thrown.getMessage());
        assertSame(boom, thrown.getCause());
        verify(useCase, never()).releaseReservation(any());
    }

@Test
    void releaseTrustedBypassesLookupEntirely() {
        authenticate(jwt("service-account-payu-backend", null, TRUSTED_CLIENT, "service-account-payu-backend"));

        ResponseEntity<ApiResponse<Map<String, String>>> r = controller.releaseReservation("res-9");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        verify(useCase, never()).getAccountIdByReservationId(any());
        verify(useCase).releaseReservation("res-9");
    }

    @Test
    void releaseNoAuthISEBeforeLookup() {
        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> controller.releaseReservation("res-2"));
        assertEquals("No valid JWT authentication found", thrown.getMessage());
        verify(useCase, never()).getAccountIdByReservationId(any());
    }

    @Test
    void releaseOwnerNullWrappedNpeCause() {
        authenticateOwner();
        when(useCase.getAccountIdByReservationId("res-2")).thenReturn(null);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> controller.releaseReservation("res-2"));
        assertEquals("Unable to verify reservation ownership due to internal error", thrown.getMessage());
        assertEquals(NullPointerException.class, thrown.getCause().getClass());
        verify(useCase, never()).releaseReservation(any());
    }

    @Test
    void releaseNullUserDeniedNotWrapped() {
        authenticate(jwt(null, null, null, null));
        when(useCase.getAccountIdByReservationId("res-2")).thenReturn(OWNER);

        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.releaseReservation("res-2"));
        assertEquals("Access denied: you don't own this resource", thrown.getMessage());
        verify(useCase, never()).releaseReservation(any());
    }

    // ---------- ledger ----------

    private LedgerEntry ledgerEntry(String accountId) {
        LedgerEntry entry = new LedgerEntry();
        entry.setAccountId(accountId);
        return entry;
    }

    @Test
    void ledgerHappySameListInstance() {
        authenticateOwner();
        List<LedgerEntry> entries = List.of(ledgerEntry(OWNER));
        when(useCase.getLedgerEntriesByAccountId(OWNER)).thenReturn(entries);

        ResponseEntity<ApiResponse<List<LedgerEntry>>> r = controller.getLedgerEntries(OWNER);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(entries, r.getBody().getData());
    }

    @Test
    void ledgerByTransactionFiltersCrossAccountAndNullAccount() {
        authenticateOwner();
        LedgerEntry own = ledgerEntry(OWNER);
        LedgerEntry other = ledgerEntry("acc-other");
        LedgerEntry nullAccount = ledgerEntry(null);
        UUID txUuid = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
        when(useCase.getLedgerEntriesByTransactionId(txUuid)).thenReturn(List.of(own, other, nullAccount));

        ResponseEntity<ApiResponse<List<LedgerEntry>>> r =
                controller.getLedgerEntriesByTransaction(OWNER, txUuid.toString());

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(List.of(own), r.getBody().getData());
        verify(useCase).getLedgerEntriesByTransactionId(txUuid);
    }

    @Test
    void ledgerByTransactionInvalidUuid400UseCaseNever() {
        authenticateOwner();

        ResponseEntity<ApiResponse<List<LedgerEntry>>> r =
                controller.getLedgerEntriesByTransaction(OWNER, "not-a-uuid");

        assertEquals(HttpStatus.BAD_REQUEST, r.getStatusCode());
        assertEquals("WALLET_001", r.getBody().getError().getCode());
        assertEquals("Invalid transaction ID format", r.getBody().getError().getMessage());
        verify(useCase, never()).getLedgerEntriesByTransactionId(any());
    }

    @Test
    void ledgerByTransactionUseCaseIAEAlso400CalledOnce() {
        authenticateOwner();
        UUID txUuid = UUID.randomUUID();
        doThrow(new IllegalArgumentException("bad query"))
                .when(useCase).getLedgerEntriesByTransactionId(txUuid);

        ResponseEntity<ApiResponse<List<LedgerEntry>>> r =
                controller.getLedgerEntriesByTransaction(OWNER, txUuid.toString());

        assertEquals(HttpStatus.BAD_REQUEST, r.getStatusCode());
        assertEquals("WALLET_001", r.getBody().getError().getCode());
        verify(useCase).getLedgerEntriesByTransactionId(txUuid);
    }

    @Test
    void ledgerByTransactionRuntimePropagates() {
        authenticateOwner();
        UUID txUuid = UUID.randomUUID();
        RuntimeException boom = new RuntimeException("db down");
        doThrow(boom).when(useCase).getLedgerEntriesByTransactionId(txUuid);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> controller.getLedgerEntriesByTransaction(OWNER, txUuid.toString()));
        assertSame(boom, thrown);
    }

    // ---------- transaction history ----------

    @Test
    void historyCaptorVerbatimPageSizeInclNegative() {
        authenticateOwner();
        List<WalletTransaction> history = List.of(mock(WalletTransaction.class));
        when(useCase.getTransactionHistory(OWNER, -1, 0)).thenReturn(history);

        ResponseEntity<ApiResponse<List<WalletTransaction>>> r =
                controller.getTransactionHistory(OWNER, -1, 0);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(history, r.getBody().getData());
        verify(useCase).getTransactionHistory(OWNER, -1, 0);
    }
}
