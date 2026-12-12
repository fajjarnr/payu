package id.payu.transaction.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.api.common.exception.BusinessException;
import id.payu.api.common.response.ApiResponse;
import id.payu.api.common.response.PaginationInfo;
import id.payu.transaction.adapter.persistence.entity.TransactionEntity;
import id.payu.transaction.application.cqrs.query.GetAccountTransactionsQuery;
import id.payu.transaction.application.cqrs.command.InitiateTransferCommand;
import id.payu.transaction.application.cqrs.command.InitiateTransferCommandResult;
import id.payu.transaction.application.service.AccountTransactionSummaryService;
import id.payu.transaction.domain.model.Money;
import id.payu.transaction.domain.model.TransactionStatus;
import id.payu.transaction.domain.model.TransactionType;
import id.payu.transaction.domain.port.in.TransactionUseCase;
import id.payu.transaction.domain.port.out.StepUpVerificationPort;
import id.payu.transaction.interfaces.dto.InitiateTransferRequest;
import id.payu.transaction.interfaces.dto.InitiateTransferResponse;
import id.payu.transaction.interfaces.dto.InterbankTransferCallbackRequest;
import id.payu.transaction.interfaces.dto.ProcessQrisPaymentRequest;
import id.payu.transaction.interfaces.dto.TransactionRefundDetailsResponse;
import id.payu.transaction.interfaces.dto.TransactionResponse;
import id.payu.transaction.interfaces.dto.TransactionSummaryResponse;
import id.payu.transaction.interfaces.dto.UpdateTransactionTagsRequest;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.client.ResourceAccessException;

/**
 * Characterization of TransactionController (transaction-service, 570L).
 *
 * <p>Plain instantiation with manual mocks (no MockitoExtension). Identity
 * is resolved from SecurityContextHolder by two extractors with DIFFERENT
 * null rules: extractUserId (account_id claim ?: subject, both-null passes
 * null through) vs extractUserScopeId (subject required non-blank, else
 * IllegalStateException). Real Jwt via builder. Bypassed (not claimed):
 * @PreAuthorize, @Idempotent, @Audited, @RateLimit, @Valid, @Max binding,
 * and the deprecated default-method delegation inside TransactionUseCase
 * (stubs target the overloads the controller actually invokes).
 *
 * <p>Pinned quirks: pagination totalPages/hasNext derive from the FILTERED
 * totalElements count (loop 159: one query object shared by list and
 * count); status/type/startDate/endDate filters and the parsed,
 * whitelisted sort are forwarded to the useCase
 * (TXN-LIST-FILTER-UNUSED-001 fixed);
 * createPageable clamps size to [1,100] and lets negative page throw from
 * PageRequest.of; initiateTransfer both-null Jwt NPEs inside
 * InitiateTransferCommand's compact constructor before the useCase (the
 * null-userId passthrough split differs per site — prepare/qris DO pass
 * null through); BusinessException maps to 404 on reads and 422 on
 * transfer/qris; refund-details returns the raw DTO unwrapped.
 */
class TransactionControllerTest {

    private TransactionController controller;
    private TransactionUseCase useCase;
    private AccountTransactionSummaryService summaryService;
    private StepUpVerificationPort stepUpPort;

    private static final UUID ACCOUNT_PARAM = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
    private static final UUID SUBJECT_UUID = UUID.fromString("7a1c9e24-5678-4def-abcd-0123456789ab");
    private static final UUID CLAIM_ACCOUNT = UUID.fromString("1b2c3d4e-5678-4abc-9def-0123456789ab");
    private static final UUID TX_ID = UUID.fromString("9e8d7c6b-5432-4fed-cba9-876543210fed");

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        useCase = mock(TransactionUseCase.class);
        summaryService = mock(AccountTransactionSummaryService.class);
        stepUpPort = mock(StepUpVerificationPort.class);
        controller = new TransactionController(useCase, summaryService, stepUpPort);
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

    private TransactionEntity entityFixture() {
        TransactionEntity tx = new TransactionEntity();
        tx.setId(TX_ID);
        tx.setReferenceNumber("REF-1");
        tx.setSenderAccountId(ACCOUNT_PARAM);
        tx.setRecipientAccountId(SUBJECT_UUID);
        tx.setType(TransactionType.INTERNAL_TRANSFER);
        tx.setAmount(Money.of(new BigDecimal("750000.00"), "IDR"));
        tx.setDescription("transfer desc");
        tx.setStatus(TransactionStatus.COMPLETED);
        tx.setFailureReason("none-reason");
        tx.setCreatedAt(Instant.parse("2026-03-01T01:00:00Z"));
        tx.setCompletedAt(Instant.parse("2026-03-01T01:05:00Z"));
        tx.setMemo("memo-1");
        tx.setTags("[\"food\",\"travel\"]");
        return tx;
    }

    private void assertFullMapping(TransactionResponse r) {
        assertEquals(TX_ID, r.getId());
        assertEquals("REF-1", r.getReferenceNumber());
        assertEquals(ACCOUNT_PARAM, r.getSenderAccountId());
        assertEquals(SUBJECT_UUID, r.getRecipientAccountId());
        assertEquals("INTERNAL_TRANSFER", r.getType());
        assertEquals(new BigDecimal("750000.0000"), r.getAmount());
        assertEquals("IDR", r.getCurrency());
        assertEquals("transfer desc", r.getDescription());
        assertEquals("COMPLETED", r.getStatus());
        assertEquals("none-reason", r.getFailureReason());
        assertEquals(Instant.parse("2026-03-01T01:00:00Z"), r.getCreatedAt());
        assertEquals(Instant.parse("2026-03-01T01:05:00Z"), r.getCompletedAt());
        assertEquals("memo-1", r.getMemo());
    }

    private List<TransactionEntity> entities(int n) {
        List<TransactionEntity> list = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            list.add(entityFixture());
        }
        return list;
    }

    // ---------- listTransactions ----------

    @Test
    void listParamPresentNonUuidClaimNeverParsedScopeIsSubject() {
        authenticate(jwt(SUBJECT_UUID.toString(), "acct-001"));
        when(useCase.getAccountTransactions(any(GetAccountTransactionsQuery.class)))
                .thenReturn(entities(2));
        when(useCase.countAccountTransactions(any(GetAccountTransactionsQuery.class))).thenReturn(42L);

        ResponseEntity<ApiResponse<List<TransactionResponse>>> r =
                controller.listTransactions(ACCOUNT_PARAM, 0, 20, null, null, null, null, null);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(2, r.getBody().getData().size());
        assertFullMapping(r.getBody().getData().get(0));
        PaginationInfo p = r.getBody().getPagination();
        assertEquals(0, p.getPage());
        assertEquals(20, p.getSize());
        assertEquals(42L, p.getTotalElements());
        // Loop 159: pagination derives from filtered count (42/20 -> 3 pages),
        // not from the returned list size (was 1).
        assertEquals(3, p.getTotalPages());
        assertTrue(p.isHasNext());
        assertFalse(p.isHasPrevious());
    }

    @Test
    void listParamAbsentClaimIsAccountScopeIsSubjectAsymmetry() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        when(useCase.getAccountTransactions(any(GetAccountTransactionsQuery.class)))
                .thenReturn(entities(1));
        when(useCase.countAccountTransactions(any(GetAccountTransactionsQuery.class))).thenReturn(1L);

        controller.listTransactions(null, 0, 20, null, null, null, null, null);

        var captor = org.mockito.ArgumentCaptor.forClass(GetAccountTransactionsQuery.class);
        verify(useCase).getAccountTransactions(captor.capture());
        assertEquals(CLAIM_ACCOUNT.toString(), captor.getValue().accountId());
        assertEquals(SUBJECT_UUID.toString(), captor.getValue().userId());
    }

    @Test
    void listParamAbsentNonUuidClaimIAEPropagatesUseCaseNever() {
        authenticate(jwt(SUBJECT_UUID.toString(), "not-a-uuid"));
        assertThrows(IllegalArgumentException.class,
                () -> controller.listTransactions(null, 0, 20, null, null, null, null, null));
        verifyNoInteractions(useCase);
    }

    @Test
    void listNoAuthISEPropagatesNotCaughtAs404() {
        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> controller.listTransactions(ACCOUNT_PARAM, 0, 20, null, null, null, null, null));
        assertEquals("No valid JWT authentication found", thrown.getMessage());
        verifyNoInteractions(useCase);
    }

    @Test
    void listBusinessException404CountNeverCalled() {
        authenticate(jwt(SUBJECT_UUID.toString(), null));
        doThrow(new BusinessException("TXN_404", "gone"))
                .when(useCase).getAccountTransactions(any(GetAccountTransactionsQuery.class));

        ResponseEntity<ApiResponse<List<TransactionResponse>>> r =
                controller.listTransactions(ACCOUNT_PARAM, 0, 20, null, null, null, null, null);

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals("TXN_404", r.getBody().getError().getCode());
        assertEquals("gone", r.getBody().getError().getMessage());
        verify(useCase, never()).countAccountTransactions(any(GetAccountTransactionsQuery.class));
    }

    @Test
    void listPaginationFullPageHasNextFalseTotalPagesOne() {
        // Loop 159 flip: full page with count == size is the LAST page.
        authenticate(jwt(SUBJECT_UUID.toString(), null));
        when(useCase.getAccountTransactions(any(GetAccountTransactionsQuery.class)))
                .thenReturn(entities(20));
        when(useCase.countAccountTransactions(any(GetAccountTransactionsQuery.class))).thenReturn(20L);

        ResponseEntity<ApiResponse<List<TransactionResponse>>> r =
                controller.listTransactions(ACCOUNT_PARAM, 0, 20, null, null, null, null, null);

        PaginationInfo p = r.getBody().getPagination();
        assertEquals(1, p.getTotalPages());
        assertFalse(p.isHasNext());
    }

    @Test
    void listPaginationDerivedFromCountAndEmptyList() {
        authenticate(jwt(SUBJECT_UUID.toString(), null));
        when(useCase.getAccountTransactions(any(GetAccountTransactionsQuery.class)))
                .thenReturn(entities(25));
        when(useCase.countAccountTransactions(any(GetAccountTransactionsQuery.class))).thenReturn(25L);

        ResponseEntity<ApiResponse<List<TransactionResponse>>> oversized =
                controller.listTransactions(ACCOUNT_PARAM, 1, 20, null, null, null, null, null);
        // Loop 159: pagination derives from filtered count (25/20 -> 2 pages),
        // PaginationInfo.size stays the requested page size.
        assertEquals(2, oversized.getBody().getPagination().getTotalPages());
        assertEquals(20, oversized.getBody().getPagination().getSize());
        // Page 1 of 2 (25 items, size 20) is the last page: (1+1)*20 !< 25.
        // (Legacy list-size semantics wrongly reported hasNext=true here.)
        assertFalse(oversized.getBody().getPagination().isHasNext());
        assertTrue(oversized.getBody().getPagination().isHasPrevious());

        when(useCase.getAccountTransactions(any(GetAccountTransactionsQuery.class)))
                .thenReturn(List.of());
        when(useCase.countAccountTransactions(any(GetAccountTransactionsQuery.class))).thenReturn(0L);
        ResponseEntity<ApiResponse<List<TransactionResponse>>> empty =
                controller.listTransactions(ACCOUNT_PARAM, 0, 20, null, null, null, null, null);
        assertEquals(1, empty.getBody().getPagination().getTotalPages());
        assertFalse(empty.getBody().getPagination().isHasNext());
    }

    @Test
    void listSizeClampsToOneAndHundredPageNegativeThrows() {
        authenticate(jwt(SUBJECT_UUID.toString(), null));
        when(useCase.getAccountTransactions(any(GetAccountTransactionsQuery.class)))
                .thenReturn(List.of());
        when(useCase.countAccountTransactions(any(GetAccountTransactionsQuery.class))).thenReturn(0L);

        controller.listTransactions(ACCOUNT_PARAM, 0, 0, null, null, null, null, null);
        controller.listTransactions(ACCOUNT_PARAM, 0, 101, null, null, null, null, null);

        var captor = org.mockito.ArgumentCaptor.forClass(GetAccountTransactionsQuery.class);
        verify(useCase, times(2)).getAccountTransactions(captor.capture());
        assertEquals(1, captor.getAllValues().get(0).size());
        assertEquals(100, captor.getAllValues().get(1).size());

        assertThrows(IllegalArgumentException.class,
                () -> controller.listTransactions(ACCOUNT_PARAM, -1, 20, null, null, null, null, null));
        verify(useCase, times(2)).getAccountTransactions(any(GetAccountTransactionsQuery.class));
    }

    @Test
    void listFiltersAndSortReachUseCaseAndCountSharesQuery() {
        // TXN-LIST-FILTER-UNUSED-001 fixed (loop 159): filters + parsed sort
        // forwarded in one query object shared identically by list and count.
        authenticate(jwt(SUBJECT_UUID.toString(), null));
        when(useCase.getAccountTransactions(any(GetAccountTransactionsQuery.class)))
                .thenReturn(entities(1));
        when(useCase.countAccountTransactions(any(GetAccountTransactionsQuery.class))).thenReturn(1L);

        controller.listTransactions(ACCOUNT_PARAM, 0, 20, "amount,asc",
                TransactionStatus.COMPLETED,
                java.time.Instant.parse("2026-01-01T00:00:00Z"),
                java.time.Instant.parse("2026-02-01T00:00:00Z"),
                TransactionType.BIFAST_TRANSFER);

        var getCaptor = org.mockito.ArgumentCaptor.forClass(GetAccountTransactionsQuery.class);
        var countCaptor = org.mockito.ArgumentCaptor.forClass(GetAccountTransactionsQuery.class);
        verify(useCase).getAccountTransactions(getCaptor.capture());
        verify(useCase).countAccountTransactions(countCaptor.capture());
        assertSame(getCaptor.getValue(), countCaptor.getValue());

        GetAccountTransactionsQuery q = getCaptor.getValue();
        assertEquals(ACCOUNT_PARAM.toString(), q.accountId());
        assertEquals(SUBJECT_UUID.toString(), q.userId());
        assertEquals(TransactionStatus.COMPLETED, q.status());
        assertEquals(TransactionType.BIFAST_TRANSFER, q.type());
        assertEquals(java.time.Instant.parse("2026-01-01T00:00:00Z"), q.startDate());
        assertEquals(java.time.Instant.parse("2026-02-01T00:00:00Z"), q.endDate());
        // Documented "amount" alias resolves to the entity property.
        assertEquals("amountValue", q.sort().getOrderFor("amountValue").getProperty());
        assertEquals(org.springframework.data.domain.Sort.Direction.ASC,
                q.sort().getOrderFor("amountValue").getDirection());

        // Unknown sort field rejected before any further use-case call.
        assertThrows(IllegalArgumentException.class,
                () -> controller.listTransactions(ACCOUNT_PARAM, 0, 20, "garbage-sort", null, null, null, null));
        verify(useCase, times(1)).getAccountTransactions(any(GetAccountTransactionsQuery.class));

        // Inverted date range rejected at query construction, also pre-call.
        assertThrows(IllegalArgumentException.class,
                () -> controller.listTransactions(ACCOUNT_PARAM, 0, 20, null, null,
                        java.time.Instant.parse("2026-02-01T00:00:00Z"),
                        java.time.Instant.parse("2026-01-01T00:00:00Z"), null));
        verify(useCase, times(1)).getAccountTransactions(any(GetAccountTransactionsQuery.class));
    }

    // ---------- initiateTransfer ----------

    private InitiateTransferRequest transferRequest() {
        InitiateTransferRequest request = new InitiateTransferRequest();
        request.setSenderAccountId(ACCOUNT_PARAM);
        request.setRecipientAccountNumber("1234567890");
        request.setAmount(new BigDecimal("750000.00"));
        request.setCurrency("IDR");
        request.setDescription("payment desc");
        request.setType(id.payu.transaction.interfaces.dto.TransactionType.BIFAST_TRANSFER);
        request.setTransactionPin("111111");
        request.setDeviceId("device-1");
        request.setIdempotencyKey("idem-1");
        request.setMemo("memo-secret");
        request.setBankCode("014");
        request.setStepUpChallengeId("ch-body");
        return request;
    }

    private InitiateTransferCommand expectedCommand(String pin, String challengeId) {
        return new InitiateTransferCommand(ACCOUNT_PARAM, "1234567890",
                Money.of(new BigDecimal("750000.00"), "IDR"), "payment desc",
                id.payu.transaction.interfaces.dto.TransactionType.BIFAST_TRANSFER, pin, "device-1", "idem-1",
                CLAIM_ACCOUNT.toString(), "014", challengeId);
    }

    private InitiateTransferCommandResult transferResult() {
        return new InitiateTransferCommandResult(TX_ID, "REF-X", "COMPLETED",
                new BigDecimal("2500.00"), "instant");
    }

    @Test
    void initiateHappyBodyPinAndChallengeWinCreatedLocation() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        when(useCase.initiateTransfer(any(InitiateTransferCommand.class))).thenReturn(transferResult());

        ResponseEntity<ApiResponse<InitiateTransferResponse>> r =
                controller.initiateTransfer(transferRequest(), "ch-header", "222222");

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals("/api/v1/transactions/" + TX_ID, r.getHeaders().getLocation().getPath());
        InitiateTransferResponse data = r.getBody().getData();
        assertEquals(TX_ID, data.getTransactionId());
        assertEquals("REF-X", data.getReferenceNumber());
        assertEquals("COMPLETED", data.getStatus());
        assertEquals(new BigDecimal("2500.00"), data.getFee());
        assertEquals("instant", data.getEstimatedCompletionTime());
        ArgumentCaptor<InitiateTransferCommand> captor = ArgumentCaptor.forClass(InitiateTransferCommand.class);
        verify(useCase).initiateTransfer(captor.capture());
        assertEquals(expectedCommand("111111", "ch-body"), captor.getValue());
    }

    @Test
    void initiateBlankBodyFallsBackToHeaders() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        InitiateTransferRequest request = transferRequest();
        request.setTransactionPin("");
        request.setStepUpChallengeId("  ");
        when(useCase.initiateTransfer(any(InitiateTransferCommand.class))).thenReturn(transferResult());

        controller.initiateTransfer(request, "ch-header", "222222");

        ArgumentCaptor<InitiateTransferCommand> captor = ArgumentCaptor.forClass(InitiateTransferCommand.class);
        verify(useCase).initiateTransfer(captor.capture());
        assertEquals(expectedCommand("222222", "ch-header"), captor.getValue());
    }

    @Test
    void initiateBothNullPinAndChallengePassNull() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        InitiateTransferRequest request = transferRequest();
        request.setTransactionPin(null);
        request.setStepUpChallengeId(null);
        when(useCase.initiateTransfer(any(InitiateTransferCommand.class))).thenReturn(transferResult());

        controller.initiateTransfer(request, null, null);

        ArgumentCaptor<InitiateTransferCommand> captor = ArgumentCaptor.forClass(InitiateTransferCommand.class);
        verify(useCase).initiateTransfer(captor.capture());
        assertEquals(expectedCommand(null, null), captor.getValue());
    }

    @Test
    void initiateBusinessException422Exact() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        doThrow(new BusinessException("TXN_422", "rule violated"))
                .when(useCase).initiateTransfer(any(InitiateTransferCommand.class));

        ResponseEntity<ApiResponse<InitiateTransferResponse>> r =
                controller.initiateTransfer(transferRequest(), null, null);

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, r.getStatusCode());
        assertEquals("TXN_422", r.getBody().getError().getCode());
        assertEquals("rule violated", r.getBody().getError().getMessage());
    }

    @Test
    void initiateBothNullJwtNpesInsideCommandCtorUseCaseNever() {
        authenticate(jwt(null, null));

        assertThrows(NullPointerException.class,
                () -> controller.initiateTransfer(transferRequest(), null, null));
        verify(useCase, never()).initiateTransfer(any());
    }

    @Test
    void initiateZeroAmountIAEBeforeUseCase() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        InitiateTransferRequest request = transferRequest();
        request.setAmount(BigDecimal.ZERO);

        assertThrows(IllegalArgumentException.class,
                () -> controller.initiateTransfer(request, null, null));
        verify(useCase, never()).initiateTransfer(any());
    }

    // ---------- prepareTransfer ----------

    @Test
    void prepareHappyNullCurrencyDefaultsIdrBodyRecord() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        InitiateTransferRequest request = transferRequest();
        request.setCurrency(null);
        when(stepUpPort.createChallenge(any(), any(), any(), any(), any())).thenReturn("ch-1");

        ResponseEntity<ApiResponse<TransactionController.PrepareChallengeResponse>> r =
                controller.prepareTransfer(request);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(new TransactionController.PrepareChallengeResponse(
                "ch-1", 180L, "1234567890", "750000.00", "IDR"), r.getBody().getData());
        verify(stepUpPort).createChallenge(CLAIM_ACCOUNT.toString(), ACCOUNT_PARAM, "1234567890",
                new BigDecimal("750000.00"), "IDR");
    }

    @Test
    void prepareBlankCurrencyPassesThroughVerbatim() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        InitiateTransferRequest request = transferRequest();
        request.setCurrency("");
        when(stepUpPort.createChallenge(any(), any(), any(), any(), any())).thenReturn("ch-1");

        ResponseEntity<ApiResponse<TransactionController.PrepareChallengeResponse>> r =
                controller.prepareTransfer(request);

        assertEquals("", r.getBody().getData().currency());
        verify(stepUpPort).createChallenge(any(), any(), any(), any(), eq(""));
    }

    @Test
    void prepareNullAmountNpesAfterPortCalledOnce() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        InitiateTransferRequest request = transferRequest();
        request.setAmount(null);
        when(stepUpPort.createChallenge(any(), any(), any(), any(), any())).thenReturn("ch-1");

        assertThrows(NullPointerException.class, () -> controller.prepareTransfer(request));
        verify(stepUpPort, times(1)).createChallenge(any(), any(), any(), any(), any());
    }

    @Test
    void prepareBothNullJwtPassesNullUserToPort() {
        authenticate(jwt(null, null));
        when(stepUpPort.createChallenge(any(), any(), any(), any(), any())).thenReturn("ch-1");

        controller.prepareTransfer(transferRequest());

        verify(stepUpPort).createChallenge(eq(null), eq(ACCOUNT_PARAM), eq("1234567890"),
                eq(new BigDecimal("750000.00")), eq("IDR"));
    }

    // ---------- settle interbank ----------

    @Test
    void settleHappyNoAuthExtractionCaptorAndMapping() {
        TransactionEntity tx = entityFixture();
        when(useCase.settleInterbankTransfer(any(), any(), any())).thenReturn(tx);

        ResponseEntity<ApiResponse<TransactionResponse>> r = controller.settleInterbankTransfer(
                new InterbankTransferCallbackRequest("REF-1", "SETTLED", "no-failure"));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertFullMapping(r.getBody().getData());
        verify(useCase).settleInterbankTransfer("REF-1", "SETTLED", "no-failure");
    }

    @Test
    void settleBusinessExceptionPropagatesSameInstance() {
        BusinessException failure = new BusinessException("TXN_409", "duplicate callback");
        doThrow(failure).when(useCase).settleInterbankTransfer(any(), any(), any());

        BusinessException thrown = assertThrows(BusinessException.class,
                () -> controller.settleInterbankTransfer(
                        new InterbankTransferCallbackRequest("REF-1", "FAILED", "boom")));
        assertSame(failure, thrown);
    }

    // ---------- getTransaction / refund details / summary ----------

    @Test
    void getTransactionHappyScopeSubjectArg() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        when(useCase.getTransaction(eq(TX_ID), eq(SUBJECT_UUID.toString()))).thenReturn(entityFixture());

        ResponseEntity<ApiResponse<TransactionResponse>> r = controller.getTransaction(TX_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertFullMapping(r.getBody().getData());
        verify(useCase).getTransaction(TX_ID, SUBJECT_UUID.toString());
    }

    @Test
    void getTransactionBlankSubjectISEScopeGate() {
        authenticate(jwt("  ", CLAIM_ACCOUNT.toString()));
        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> controller.getTransaction(TX_ID));
        assertEquals("No valid JWT authentication found", thrown.getMessage());
        verify(useCase, never()).getTransaction(any(), any());
    }

    @Test
    void getTransactionBusiness404() {
        authenticate(jwt(SUBJECT_UUID.toString(), null));
        doThrow(new BusinessException("TXN_404", "missing"))
                .when(useCase).getTransaction(any(), any());

        ResponseEntity<ApiResponse<TransactionResponse>> r = controller.getTransaction(TX_ID);

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals("TXN_404", r.getBody().getError().getCode());
        assertEquals("missing", r.getBody().getError().getMessage());
    }

    @Test
    void getTransactionFallbackAmountNullTypeStatusInvalidTags() {
        authenticate(jwt(SUBJECT_UUID.toString(), null));
        TransactionEntity tx = new TransactionEntity();
        tx.setId(TX_ID);
        tx.setAmountValue(new BigDecimal("123.45"));
        tx.setTags("not-json");
        when(useCase.getTransaction(any(), any())).thenReturn(tx);

        TransactionResponse r = controller.getTransaction(TX_ID).getBody().getData();

        assertEquals(new BigDecimal("123.45"), r.getAmount());
        assertNull(r.getCurrency());
        assertNull(r.getType());
        assertNull(r.getStatus());
        // tags field has no accessor on TransactionResponse: parseTags invalid-JSON branch is observable only as "from() does not throw"
    }

    @Test
    void refundDetailsRawSameInstanceNoEnvelopeAndPropagates() {
        authenticate(jwt(SUBJECT_UUID.toString(), null));
        TransactionRefundDetailsResponse dto = mock(TransactionRefundDetailsResponse.class);
        when(useCase.getTransactionRefundDetails(TX_ID)).thenReturn(dto);

        ResponseEntity<TransactionRefundDetailsResponse> r = controller.getTransactionRefundDetails(TX_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(dto, r.getBody());
        verify(useCase).getTransactionRefundDetails(TX_ID);

        BusinessException failure = new BusinessException("TXN_404", "missing");
        doThrow(failure).when(useCase).getTransactionRefundDetails(any());
        BusinessException thrown = assertThrows(BusinessException.class,
                () -> controller.getTransactionRefundDetails(TX_ID));
        assertSame(failure, thrown);
    }

    @Test
    void getAccountSummaryHappySameInstanceAnd404Branch() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        TransactionSummaryResponse summary = mock(TransactionSummaryResponse.class);
        when(summaryService.summarize(ACCOUNT_PARAM, SUBJECT_UUID.toString())).thenReturn(summary);

        ResponseEntity<ApiResponse<TransactionSummaryResponse>> r = controller.getAccountSummary(ACCOUNT_PARAM);
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(summary, r.getBody().getData());

        doThrow(new BusinessException("ACC_404", "no account"))
                .when(summaryService).summarize(any(), any());
        ResponseEntity<ApiResponse<TransactionSummaryResponse>> denied = controller.getAccountSummary(ACCOUNT_PARAM);
        assertEquals(HttpStatus.NOT_FOUND, denied.getStatusCode());
        assertEquals("ACC_404", denied.getBody().getError().getCode());
        assertEquals("no account", denied.getBody().getError().getMessage());
    }

    @Test
    void getAccountTransactionsHappyUsesScopeSubject() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        when(useCase.getAccountTransactions(any(GetAccountTransactionsQuery.class)))
                .thenReturn(entities(1));
        when(useCase.countAccountTransactions(any(GetAccountTransactionsQuery.class))).thenReturn(1L);

        ResponseEntity<ApiResponse<List<TransactionResponse>>> r =
                controller.getAccountTransactions(ACCOUNT_PARAM, 0, 20, null, null, null, null, null);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertFullMapping(r.getBody().getData().get(0));
        var captor = org.mockito.ArgumentCaptor.forClass(GetAccountTransactionsQuery.class);
        verify(useCase).getAccountTransactions(captor.capture());
        assertEquals(ACCOUNT_PARAM.toString(), captor.getValue().accountId());
        assertEquals(SUBJECT_UUID.toString(), captor.getValue().userId());
    }

    // ---------- qris ----------

    private ProcessQrisPaymentRequest qrisRequest() {
        ProcessQrisPaymentRequest request = new ProcessQrisPaymentRequest();
        request.setQrisCode("QR-CODE-1");
        request.setAmount(new BigDecimal("50000.00"));
        request.setCurrency("IDR");
        request.setAccountId(ACCOUNT_PARAM);
        return request;
    }

    @Test
    void qrisHappy202SameRequestInstanceClaimUser() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        ProcessQrisPaymentRequest request = qrisRequest();

        ResponseEntity<ApiResponse<Void>> r = controller.processQrisPayment(request, "idem-qris");

        assertEquals(HttpStatus.ACCEPTED, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());
        assertNull(r.getBody().getData());
        verify(useCase).processQrisPayment(org.mockito.ArgumentMatchers.same(request),
                eq(CLAIM_ACCOUNT.toString()), eq("idem-qris"));
    }

    @Test
    void qrisBusiness422() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        doThrow(new BusinessException("QRIS_422", "expired"))
                .when(useCase).processQrisPayment(any(), any(), any());

        ResponseEntity<ApiResponse<Void>> r = controller.processQrisPayment(qrisRequest(), "k");

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, r.getStatusCode());
        assertEquals("QRIS_422", r.getBody().getError().getCode());
        assertEquals("expired", r.getBody().getError().getMessage());
    }

    @Test
    void qrisResourceAccess503Exact() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        doThrow(new ResourceAccessException("connect timeout"))
                .when(useCase).processQrisPayment(any(), any(), any());

        ResponseEntity<ApiResponse<Void>> r = controller.processQrisPayment(qrisRequest(), "k");

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, r.getStatusCode());
        assertEquals("QRIS_SERVICE_UNAVAILABLE", r.getBody().getError().getCode());
        assertEquals("QRIS service temporarily unavailable. Please retry later.",
                r.getBody().getError().getMessage());
    }

    @Test
    void qrisBothNullJwtPassesNullUser() {
        authenticate(jwt(null, null));
        ProcessQrisPaymentRequest request = qrisRequest();

        controller.processQrisPayment(request, "k");

        verify(useCase).processQrisPayment(org.mockito.ArgumentMatchers.same(request), eq(null), eq("k"));
    }

    // ---------- tags ----------

    @Test
    void updateTagsHappyCaptorSameListScopeSubject() {
        authenticate(jwt(SUBJECT_UUID.toString(), CLAIM_ACCOUNT.toString()));
        List<String> tags = List.of("food", "work");
        UpdateTransactionTagsRequest request = new UpdateTransactionTagsRequest();
        request.setTags(tags);
        when(useCase.updateTransactionTags(eq(TX_ID), eq(SUBJECT_UUID.toString()), any())).thenReturn(entityFixture());

        ResponseEntity<ApiResponse<TransactionResponse>> r = controller.updateTransactionTags(TX_ID, request);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertFullMapping(r.getBody().getData());
        verify(useCase).updateTransactionTags(eq(TX_ID), eq(SUBJECT_UUID.toString()),
                org.mockito.ArgumentMatchers.same(tags));
    }

    @Test
    void updateTagsBusiness404() {
        authenticate(jwt(SUBJECT_UUID.toString(), null));
        UpdateTransactionTagsRequest request = new UpdateTransactionTagsRequest();
        request.setTags(List.of("x"));
        doThrow(new BusinessException("TXN_404", "missing"))
                .when(useCase).updateTransactionTags(any(), any(), any());

        ResponseEntity<ApiResponse<TransactionResponse>> r = controller.updateTransactionTags(TX_ID, request);

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals("TXN_404", r.getBody().getError().getCode());
    }
}
