package id.payu.transaction.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.transaction.adapter.persistence.entity.BatchDisbursementEntity;
import id.payu.transaction.adapter.persistence.entity.DisbursementEntity;
import id.payu.transaction.application.service.AuthorizationService;
import id.payu.transaction.domain.model.BatchDisbursementStatus;
import id.payu.transaction.domain.model.DisbursementStatus;
import id.payu.transaction.domain.model.Money;
import id.payu.transaction.domain.port.in.BatchDisbursementUseCase;
import id.payu.transaction.interfaces.dto.BatchItemRequest;
import id.payu.transaction.interfaces.dto.BatchProgressResponse;
import id.payu.transaction.interfaces.dto.BatchResponse;
import id.payu.transaction.interfaces.dto.CreateBatchRequest;
import id.payu.transaction.interfaces.dto.DisbursementResponse;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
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
 * Characterization of BatchDisbursementController (transaction-service).
 *
 * <p>Plain instantiation with manual mocks; real Jwt fixtures, context
 * cleared on both sides. Not a BaseController (raw ResponseEntity bodies).
 * Bypassed: @PreAuthorize, @Idempotent, @Valid, required-header binding.
 *
 * <p>Pinned quirks: createBatch derives its response from a REFRESHED
 * getBatch(createdId) (bare orElseThrow -> NoSuchElementException when
 * empty), so the created instance only supplies the id; items are added in
 * order AFTER creation, and a Money.of failure on item 2 leaves item 1
 * already added with no refresh. BatchResponse totals are DERIVED from the
 * items list (sum/size/processed-count formula) — fixtures build items,
 * never setters for totals. processBatch runs extract -> fetch -> ownership
 * -> process, and the response comes from the SECOND fetched instance.
 * getBatch/addItem/getProgress/complete perform no extraction at all.
 */
class BatchDisbursementControllerTest {

    private BatchDisbursementController controller;
    private BatchDisbursementUseCase useCase;
    private AuthorizationService authorizationService;

    private static final UUID BATCH_ID = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
    private static final UUID SOURCE_ACCOUNT = UUID.fromString("7a1c9e24-5678-4def-abcd-0123456789ab");
    private static final UUID SUBJECT_UUID = UUID.fromString("1b2c3d4e-5678-4abc-9def-0123456789ab");

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        useCase = mock(BatchDisbursementUseCase.class);
        authorizationService = mock(AuthorizationService.class);
        controller = new BatchDisbursementController(useCase, authorizationService);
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

    private DisbursementEntity itemFixture(BigDecimal amount, DisbursementStatus status) {
        DisbursementEntity item = new DisbursementEntity();
        item.setId(UUID.randomUUID());
        item.setSourceAccountId(SOURCE_ACCOUNT);
        item.setAmount(Money.of(amount, "IDR"));
        item.setStatus(status);
        return item;
    }

    private BatchDisbursementEntity batchFixture(List<DisbursementEntity> items) {
        BatchDisbursementEntity batch = new BatchDisbursementEntity();
        batch.setId(BATCH_ID);
        batch.setIdempotencyKey("idem-batch-1");
        batch.setSourceAccountId(SOURCE_ACCOUNT);
        batch.setName("Vendor payouts");
        batch.setDescription("march payouts");
        batch.setStatus(BatchDisbursementStatus.PROCESSING);
        batch.setItems(items);
        batch.setCreatedAt(Instant.parse("2026-03-01T08:00:00Z"));
        batch.setStartedAt(Instant.parse("2026-03-01T08:05:00Z"));
        batch.setCompletedAt(Instant.parse("2026-03-01T09:00:00Z"));
        return batch;
    }

    private void assertBatchMapping(BatchResponse r, BigDecimal total, int count, int progress) {
        assertEquals(BATCH_ID, r.getId());
        assertEquals("idem-batch-1", r.getIdempotencyKey());
        assertEquals(SOURCE_ACCOUNT, r.getSourceAccountId());
        assertEquals("Vendor payouts", r.getName());
        assertEquals("march payouts", r.getDescription());
        assertEquals(BatchDisbursementStatus.PROCESSING, r.getStatus());
        assertEquals(0, total.compareTo(r.getTotalAmount()));
        assertEquals("IDR", r.getCurrency());
        assertEquals(count, r.getItemCount());
        assertEquals(progress, r.getProgressPercentage());
        assertEquals(Instant.parse("2026-03-01T08:00:00Z"), r.getCreatedAt());
        assertEquals(Instant.parse("2026-03-01T08:05:00Z"), r.getStartedAt());
        assertEquals(Instant.parse("2026-03-01T09:00:00Z"), r.getCompletedAt());
    }

    private BatchItemRequest itemRequest(BigDecimal amount) {
        BatchItemRequest item = new BatchItemRequest();
        item.setAmount(amount);
        item.setCurrency("IDR");
        item.setBankCode("014");
        item.setAccountNumber("1234567890");
        item.setAccountName("Recipient");
        item.setDescription("item desc");
        return item;
    }

    private CreateBatchRequest createRequest(List<BatchItemRequest> items) {
        CreateBatchRequest request = new CreateBatchRequest();
        request.setSourceAccountId(SOURCE_ACCOUNT);
        request.setName("Vendor payouts");
        request.setDescription("march payouts");
        request.setIdempotencyKey("body-key");
        request.setItems(items);
        return request;
    }

    // ---------- createBatch ----------

    @Test
    void createHappyItemsInOrderRefreshResponseDerivedTotals() {
        authenticate(jwt(SUBJECT_UUID.toString(), SOURCE_ACCOUNT.toString()));
        BatchDisbursementEntity created = batchFixture(List.of());
        created.setStatus(BatchDisbursementStatus.PENDING);
        when(useCase.createBatch(any(), any(), any(), any())).thenReturn(created);
        when(useCase.addBatchItem(any(), any(), any(), any(), any(), any()))
                .thenReturn(itemFixture(new BigDecimal("100000.00"), DisbursementStatus.PENDING));
        BatchDisbursementEntity refreshed = batchFixture(List.of(
                itemFixture(new BigDecimal("100000.00"), DisbursementStatus.COMPLETED),
                itemFixture(new BigDecimal("50000.00"), DisbursementStatus.PENDING)));
        when(useCase.getBatch(BATCH_ID)).thenReturn(Optional.of(refreshed));

        ResponseEntity<BatchResponse> r = controller.createBatch(
                createRequest(List.of(itemRequest(new BigDecimal("100000.00")),
                        itemRequest(new BigDecimal("50000.00")))), "header-key");

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertBatchMapping(r.getBody(), new BigDecimal("150000.00"), 2, 50);
        InOrder inOrder = org.mockito.Mockito.inOrder(authorizationService, useCase);
        inOrder.verify(authorizationService).verifyAccountOwnership(SOURCE_ACCOUNT, SOURCE_ACCOUNT.toString());
        inOrder.verify(useCase).createBatch(eq(SOURCE_ACCOUNT), eq("Vendor payouts"),
                eq("march payouts"), eq("header-key"));
        inOrder.verify(useCase).addBatchItem(eq(BATCH_ID), eq(Money.of(new BigDecimal("100000.00"), "IDR")),
                eq("014"), eq("1234567890"), eq("Recipient"), eq("item desc"));
        inOrder.verify(useCase).addBatchItem(eq(BATCH_ID), eq(Money.of(new BigDecimal("50000.00"), "IDR")),
                eq("014"), eq("1234567890"), eq("Recipient"), eq("item desc"));
        inOrder.verify(useCase).getBatch(BATCH_ID);
    }

    @Test
    void createItemsNullSkipsAddsButStillRefreshes() {
        authenticate(jwt(SUBJECT_UUID.toString(), SOURCE_ACCOUNT.toString()));
        when(useCase.createBatch(any(), any(), any(), any())).thenReturn(batchFixture(List.of()));
        when(useCase.getBatch(BATCH_ID)).thenReturn(Optional.of(batchFixture(List.of())));

        ResponseEntity<BatchResponse> r = controller.createBatch(createRequest(null), null);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertBatchMapping(r.getBody(), BigDecimal.ZERO, 0, 0);
        verify(useCase, never()).addBatchItem(any(), any(), any(), any(), any(), any());
        verify(useCase).createBatch(eq(SOURCE_ACCOUNT), any(), any(), eq("body-key"));
        verify(useCase).getBatch(BATCH_ID);
    }

    @Test
    void createSecondItemBadMoneyAfterFirstAddedNoRefresh() {
        authenticate(jwt(SUBJECT_UUID.toString(), SOURCE_ACCOUNT.toString()));
        when(useCase.createBatch(any(), any(), any(), any())).thenReturn(batchFixture(List.of()));
        when(useCase.addBatchItem(any(), any(), any(), any(), any(), any()))
                .thenReturn(itemFixture(new BigDecimal("100000.00"), DisbursementStatus.PENDING));

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> controller.createBatch(createRequest(List.of(
                        itemRequest(new BigDecimal("100000.00")), itemRequest(null))), "k"));
        assertEquals("Amount cannot be null", thrown.getMessage());
        verify(useCase, times(1)).createBatch(any(), any(), any(), any());
        verify(useCase, times(1)).addBatchItem(any(), any(), any(), any(), any(), any());
        verify(useCase, never()).getBatch(any());
    }

    @Test
    void createRefreshEmptyThrowsNoSuchElement() {
        authenticate(jwt(SUBJECT_UUID.toString(), SOURCE_ACCOUNT.toString()));
        when(useCase.createBatch(any(), any(), any(), any())).thenReturn(batchFixture(List.of()));
        when(useCase.getBatch(BATCH_ID)).thenReturn(Optional.empty());

        assertThrows(NoSuchElementException.class,
                () -> controller.createBatch(createRequest(null), "k"));
    }

    @Test
    void createOwnershipDeniedBeforeCreate() {
        authenticate(jwt(SUBJECT_UUID.toString(), SOURCE_ACCOUNT.toString()));
        AccessDeniedException denied = new AccessDeniedException("not yours");
        doThrow(denied).when(authorizationService).verifyAccountOwnership(any(), any());

        AccessDeniedException thrown = assertThrows(AccessDeniedException.class,
                () -> controller.createBatch(createRequest(null), "k"));
        assertSame(denied, thrown);
        verify(useCase, never()).createBatch(any(), any(), any(), any());
    }

    @Test
    void createNoAuthISEBeforeOwnershipAndUseCase() {
        assertThrows(IllegalStateException.class,
                () -> controller.createBatch(createRequest(null), "k"));
        verifyNoInteractions(authorizationService, useCase);
    }

    @Test
    void createBothNullJwtUserIdNullPassthroughToOwnership() {
        authenticate(jwt(null, null));
        when(useCase.createBatch(any(), any(), any(), any())).thenReturn(batchFixture(List.of()));
        when(useCase.getBatch(BATCH_ID)).thenReturn(Optional.of(batchFixture(List.of())));

        controller.createBatch(createRequest(null), "k");

        verify(authorizationService).verifyAccountOwnership(eq(SOURCE_ACCOUNT), isNull());
    }

    // ---------- item / get / items / progress ----------

    @Test
    void addItemEndpointNoAuthCaptor201() {
        DisbursementEntity item = itemFixture(new BigDecimal("250000.00"), DisbursementStatus.PENDING);
        when(useCase.addBatchItem(any(), any(), any(), any(), any(), any())).thenReturn(item);

        ResponseEntity<DisbursementResponse> r =
                controller.addBatchItem(BATCH_ID, itemRequest(new BigDecimal("250000.00")));

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals(item.getId(), r.getBody().getId());
        assertEquals(new BigDecimal("250000.0000"), r.getBody().getAmount());
        verify(useCase).addBatchItem(eq(BATCH_ID), eq(Money.of(new BigDecimal("250000.00"), "IDR")),
                eq("014"), eq("1234567890"), eq("Recipient"), eq("item desc"));
        verifyNoInteractions(authorizationService);
    }

    @Test
    void getBatchAbsentIAEExactWithClearedContext() {
        when(useCase.getBatch(BATCH_ID)).thenReturn(Optional.empty());

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> controller.getBatch(BATCH_ID));
        assertEquals("Batch not found: " + BATCH_ID, thrown.getMessage());
    }

    @Test
    void getBatchHappyNoAuthWorks() {
        when(useCase.getBatch(BATCH_ID)).thenReturn(Optional.of(batchFixture(List.of(
                itemFixture(new BigDecimal("100000.00"), DisbursementStatus.COMPLETED),
                itemFixture(new BigDecimal("50000.00"), DisbursementStatus.PENDING)))));

        ResponseEntity<BatchResponse> r = controller.getBatch(BATCH_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertBatchMapping(r.getBody(), new BigDecimal("150000.00"), 2, 50);
    }

    @Test
    void getBatchItemsTwoMapping() {
        DisbursementEntity i1 = itemFixture(new BigDecimal("100000.00"), DisbursementStatus.COMPLETED);
        DisbursementEntity i2 = itemFixture(new BigDecimal("50000.00"), DisbursementStatus.PENDING);
        when(useCase.getBatchItems(BATCH_ID)).thenReturn(List.of(i1, i2));

        ResponseEntity<List<DisbursementResponse>> r = controller.getBatchItems(BATCH_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(2, r.getBody().size());
        assertEquals(i1.getId(), r.getBody().get(0).getId());
        assertEquals(i2.getId(), r.getBody().get(1).getId());
        verify(useCase).getBatchItems(BATCH_ID);
    }

    @Test
    void getBatchProgressVerbatim150AndNegativePathIdWins() {
        when(useCase.getBatchProgress(BATCH_ID)).thenReturn(150);

        BatchProgressResponse body = controller.getBatchProgress(BATCH_ID).getBody();

        assertEquals(BATCH_ID, body.getBatchId());
        assertEquals(150, body.getProgressPercentage());

        when(useCase.getBatchProgress(BATCH_ID)).thenReturn(-5);
        assertEquals(-5, controller.getBatchProgress(BATCH_ID).getBody().getProgressPercentage());
    }

    // ---------- process / complete / list ----------

    @Test
    void processBatchOrderExtractFetchOwnershipProcessBodyFromProcessed() {
        authenticate(jwt(SUBJECT_UUID.toString(), SOURCE_ACCOUNT.toString()));
        BatchDisbursementEntity fetched = batchFixture(List.of());
        fetched.setStatus(BatchDisbursementStatus.PENDING);
        BatchDisbursementEntity processed = batchFixture(List.of(
                itemFixture(new BigDecimal("100000.00"), DisbursementStatus.COMPLETED)));
        when(useCase.getBatch(BATCH_ID)).thenReturn(Optional.of(fetched));
        when(useCase.processBatch(BATCH_ID)).thenReturn(processed);

        ResponseEntity<BatchResponse> r = controller.processBatch(BATCH_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertBatchMapping(r.getBody(), new BigDecimal("100000.00"), 1, 100);
        InOrder inOrder = org.mockito.Mockito.inOrder(useCase, authorizationService);
        inOrder.verify(useCase).getBatch(BATCH_ID);
        inOrder.verify(authorizationService).verifyAccountOwnership(SOURCE_ACCOUNT, SOURCE_ACCOUNT.toString());
        inOrder.verify(useCase).processBatch(BATCH_ID);
    }

    @Test
    void processBatchNoAuthISEGetBatchNever() {
        assertThrows(IllegalStateException.class, () -> controller.processBatch(BATCH_ID));
        verify(useCase, never()).getBatch(any());
    }

    @Test
    void processBatchAbsentIAEOwnershipNever() {
        authenticate(jwt(SUBJECT_UUID.toString(), SOURCE_ACCOUNT.toString()));
        when(useCase.getBatch(BATCH_ID)).thenReturn(Optional.empty());

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> controller.processBatch(BATCH_ID));
        assertEquals("Batch not found: " + BATCH_ID, thrown.getMessage());
        verify(authorizationService, never()).verifyAccountOwnership(any(), any());
        verify(useCase, never()).processBatch(any());
    }

    @Test
    void completeBatchNoAuthCaptor() {
        when(useCase.completeBatch(BATCH_ID)).thenReturn(batchFixture(List.of()));

        ResponseEntity<BatchResponse> r = controller.completeBatch(BATCH_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertBatchMapping(r.getBody(), BigDecimal.ZERO, 0, 0);
        verify(useCase).completeBatch(BATCH_ID);
        verifyNoInteractions(authorizationService);
    }

    @Test
    void listBatchesOwnershipBeforeListCaptorVerbatim() {
        authenticate(jwt(SUBJECT_UUID.toString(), SOURCE_ACCOUNT.toString()));
        when(useCase.listBatchesByAccount(SOURCE_ACCOUNT, -1, 0)).thenReturn(List.of(batchFixture(List.of())));

        ResponseEntity<List<BatchResponse>> r = controller.listBatches(SOURCE_ACCOUNT, -1, 0);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(1, r.getBody().size());
        InOrder inOrder = org.mockito.Mockito.inOrder(authorizationService, useCase);
        inOrder.verify(authorizationService).verifyAccountOwnership(SOURCE_ACCOUNT, SOURCE_ACCOUNT.toString());
        inOrder.verify(useCase).listBatchesByAccount(SOURCE_ACCOUNT, -1, 0);
    }
}
