package id.payu.wallet.adapter.web;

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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.api.common.response.ApiResponse;
import id.payu.wallet.domain.model.SettlementStatus;
import id.payu.wallet.domain.model.CalculatedSplit;
import id.payu.wallet.domain.model.Discrepancy;
import id.payu.wallet.domain.model.RevenueSplit;
import id.payu.wallet.domain.model.SettlementBatch;
import id.payu.wallet.domain.model.SettlementEntry;
import id.payu.wallet.domain.model.Stakeholder;
import id.payu.wallet.domain.model.SplitType;
import id.payu.wallet.domain.port.in.SettlementUseCase;
import id.payu.wallet.interfaces.dto.AddStakeholderRequest;
import id.payu.wallet.interfaces.dto.CalculatedSplitResponse;
import id.payu.wallet.interfaces.dto.CreateRevenueSplitRequest;
import id.payu.wallet.interfaces.dto.CreateSettlementBatchRequest;
import id.payu.wallet.interfaces.dto.ManualOverrideRequest;
import id.payu.wallet.interfaces.dto.RevenueSplitResponse;
import id.payu.wallet.interfaces.dto.SettlementBatchResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Characterization of SettlementController (wallet-service).
 *
 * <p>Plain instantiation with a single mocked SettlementUseCase. The
 * controller performs NO auth extraction and has NO try/catch — role checks
 * (@PreAuthorize) are container surface and bypassed; use-case exceptions
 * propagate uncaught (pinned once with assertSame). Idempotency behavior is
 * covered by SettlementControllerIdempotencyTest and not duplicated here.
 *
 * <p>Mapping pins: toSettlementBatchResponse reads hasDiscrepancies() from
 * the DISCREPANCIES list (entries drive only entryCount) — branches pinned
 * independently; null entries -> count 0, null discrepancies -> NPE inside
 * hasDiscrepancies(), null status/splitType -> NPE at .name() (mock-fixture
 * characterizations, domain factories always set them). Null stakeholders
 * leave the response field UNSET (null), empty list stays empty.
 * createRevenueSplit evaluates SplitType.valueOf (case-sensitive) before
 * the use case: lowercase/null fail with zero interactions.
 */
class SettlementControllerTest {

    private SettlementController controller;
    private SettlementUseCase useCase;

    private static final UUID BATCH_ID = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
    private static final UUID SPLIT_ID = UUID.fromString("7a1c9e24-5678-4def-abcd-0123456789ab");

    @BeforeEach
    void setUp() {
        useCase = mock(SettlementUseCase.class);
        controller = new SettlementController(useCase);
    }

    private SettlementBatch batchFixture() {
        SettlementBatch batch = new SettlementBatch();
        batch.setId(BATCH_ID);
        batch.setPartnerId("partner-1");
        batch.setSettlementDate(LocalDate.of(2026, 3, 1));
        batch.setCurrency("IDR");
        batch.setTotalAmount(new BigDecimal("1000000.00"));
        batch.setFeeAmount(new BigDecimal("10000.00"));
        batch.setNetAmount(new BigDecimal("990000.00"));
        batch.setStatus(SettlementStatus.PROCESSING);
        batch.setEntries(List.of(new SettlementEntry(), new SettlementEntry()));
        batch.setDiscrepancies(List.of());
        batch.setFailureReason("none-reason");
        batch.setProcessedBy("officer-1");
        batch.setProcessedAt(LocalDateTime.of(2026, 3, 1, 10, 0));
        batch.setCreatedAt(LocalDateTime.of(2026, 3, 1, 9, 0));
        return batch;
    }

    private void assertBatchMapping(SettlementBatchResponse r, int entryCount, boolean hasDiscrepancies) {
        assertEquals(BATCH_ID, r.getId());
        assertEquals("partner-1", r.getPartnerId());
        assertEquals(LocalDate.of(2026, 3, 1), r.getSettlementDate());
        assertEquals("IDR", r.getCurrency());
        assertEquals(new BigDecimal("1000000.00"), r.getTotalAmount());
        assertEquals(new BigDecimal("10000.00"), r.getFeeAmount());
        assertEquals(new BigDecimal("990000.00"), r.getNetAmount());
        assertEquals("PROCESSING", r.getStatus());
        assertEquals(entryCount, r.getEntryCount());
        assertEquals(hasDiscrepancies, r.isHasDiscrepancies());
        assertEquals("none-reason", r.getFailureReason());
        assertEquals("officer-1", r.getProcessedBy());
        assertEquals(LocalDateTime.of(2026, 3, 1, 10, 0), r.getProcessedAt());
        assertEquals(LocalDateTime.of(2026, 3, 1, 9, 0), r.getCreatedAt());
    }

    private RevenueSplit splitFixture() {
        RevenueSplit split = new RevenueSplit();
        split.setId(SPLIT_ID);
        split.setPartnerId("partner-1");
        split.setName("Marketplace split");
        split.setDescription("default split");
        split.setSplitType(SplitType.MIXED);
        split.setActive(true);
        split.setEffectiveFrom(LocalDateTime.of(2026, 1, 1, 0, 0));
        split.setEffectiveUntil(LocalDateTime.of(2026, 12, 31, 0, 0));
        split.setCreatedBy("admin-1");
        split.setCreatedAt(LocalDateTime.of(2026, 1, 15, 12, 0));
        Stakeholder s1 = new Stakeholder();
        s1.setId(UUID.fromString("1b2c3d4e-5678-4abc-9def-0123456789ab"));
        s1.setAccountId("acc-s1");
        s1.setName("Seller One");
        s1.setPercentage(new BigDecimal("70.00"));
        s1.setFixedAmount(new BigDecimal("0.00"));
        s1.setPriority(1);
        Stakeholder s2 = new Stakeholder();
        s2.setId(UUID.fromString("9e8d7c6b-5432-4fed-cba9-876543210fed"));
        s2.setAccountId("acc-s2");
        s2.setName("Platform");
        s2.setPercentage(new BigDecimal("30.00"));
        s2.setFixedAmount(new BigDecimal("5000.00"));
        s2.setPriority(2);
        split.setStakeholders(List.of(s1, s2));
        return split;
    }

    // ---------- batches ----------

    @Test
    void createBatch201LocationCaptorMappingThorough() {
        CreateSettlementBatchRequest request = new CreateSettlementBatchRequest();
        request.setPartnerId("partner-1");
        request.setSettlementDate(LocalDate.of(2026, 3, 1));
        request.setCurrency("IDR");
        when(useCase.createSettlementBatch("partner-1", LocalDate.of(2026, 3, 1), "IDR"))
                .thenReturn(batchFixture());

        ResponseEntity<ApiResponse<SettlementBatchResponse>> r = controller.createSettlementBatch(request);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals("/api/v1/settlements/batches/" + BATCH_ID, r.getHeaders().getLocation().getPath());
        assertBatchMapping(r.getBody().getData(), 2, false);
        verify(useCase).createSettlementBatch("partner-1", LocalDate.of(2026, 3, 1), "IDR");
    }

    @Test
    void batchMappingDiscrepanciesDriveFlagEntriesDriveCount() {
        SettlementBatch batch = batchFixture();
        batch.setEntries(List.of());
        batch.setDiscrepancies(List.of(new Discrepancy()));
        when(useCase.getSettlementBatch(BATCH_ID)).thenReturn(batch);

        SettlementBatchResponse r = controller.getSettlementBatch(BATCH_ID).getBody().getData();

        assertEquals(0, r.getEntryCount());
        assertTrue(r.isHasDiscrepancies());
    }

    @Test
    void batchMappingNullEntriesCountsZero() {
        SettlementBatch batch = batchFixture();
        batch.setEntries(null);
        when(useCase.getSettlementBatch(BATCH_ID)).thenReturn(batch);

        assertEquals(0, controller.getSettlementBatch(BATCH_ID).getBody().getData().getEntryCount());
    }

    @Test
    void batchMappingNullDiscrepanciesNpesInsideHasDiscrepancies() {
        SettlementBatch batch = batchFixture();
        batch.setDiscrepancies(null);
        when(useCase.getSettlementBatch(BATCH_ID)).thenReturn(batch);

        assertThrows(NullPointerException.class, () -> controller.getSettlementBatch(BATCH_ID));
    }

    @Test
    void batchMappingNullStatusNpesAtName() {
        SettlementBatch batch = batchFixture();
        batch.setStatus(null);
        when(useCase.getSettlementBatch(BATCH_ID)).thenReturn(batch);

        assertThrows(NullPointerException.class, () -> controller.getSettlementBatch(BATCH_ID));
    }

    @Test
    void listBatchesTwoElementsOrderAndCaptor() {
        SettlementBatch b1 = batchFixture();
        SettlementBatch b2 = batchFixture();
        b2.setId(UUID.randomUUID());
        b2.setPartnerId("partner-2");
        LocalDate from = LocalDate.of(2026, 3, 1);
        LocalDate to = LocalDate.of(2026, 3, 31);
        when(useCase.getSettlementBatchesByPartner("partner-1", from, to)).thenReturn(List.of(b1, b2));

        ResponseEntity<ApiResponse<List<SettlementBatchResponse>>> r =
                controller.listSettlementBatches("partner-1", from, to);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(2, r.getBody().getData().size());
        assertEquals(BATCH_ID, r.getBody().getData().get(0).getId());
        assertEquals(b2.getId(), r.getBody().getData().get(1).getId());
        assertEquals("partner-2", r.getBody().getData().get(1).getPartnerId());
        verify(useCase).getSettlementBatchesByPartner("partner-1", from, to);
    }

    @Test
    void startProcessingCaptorProcessedBy() {
        when(useCase.startProcessing(BATCH_ID, "officer-9")).thenReturn(batchFixture());

        ResponseEntity<ApiResponse<SettlementBatchResponse>> r = controller.startProcessing(BATCH_ID, "officer-9");

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertBatchMapping(r.getBody().getData(), 2, false);
        verify(useCase).startProcessing(BATCH_ID, "officer-9");
    }

    @Test
    void completeCaptor() {
        when(useCase.completeSettlement(BATCH_ID)).thenReturn(batchFixture());

        controller.completeSettlement(BATCH_ID);

        verify(useCase).completeSettlement(BATCH_ID);
    }

    @Test
    void failCaptorReasonVerbatimIncludingNull() {
        when(useCase.failSettlement(any(), any())).thenReturn(batchFixture());

        controller.failSettlement(BATCH_ID, "bank timeout");
        verify(useCase).failSettlement(BATCH_ID, "bank timeout");

        controller.failSettlement(BATCH_ID, null);
        verify(useCase).failSettlement(BATCH_ID, null);
    }

    @Test
    void manualOverrideCaptorReasonAndBy() {
        ManualOverrideRequest request = new ManualOverrideRequest();
        request.setReason("force settle");
        request.setOverriddenBy("admin-7");
        when(useCase.manualOverride(BATCH_ID, "force settle", "admin-7")).thenReturn(batchFixture());

        controller.manualOverride(BATCH_ID, request);

        verify(useCase).manualOverride(BATCH_ID, "force settle", "admin-7");
    }

    @Test
    void reconciliationReportSameStringInstance() {
        String report = "REPORT-TEXT";
        when(useCase.generateReconciliationReport(BATCH_ID)).thenReturn(report);

        ResponseEntity<ApiResponse<String>> r = controller.getReconciliationReport(BATCH_ID);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertSame(report, r.getBody().getData());
    }

    @Test
    void detectDiscrepanciesCaptor() {
        when(useCase.detectDiscrepancies(BATCH_ID)).thenReturn(batchFixture());

        controller.detectDiscrepancies(BATCH_ID);

        verify(useCase).detectDiscrepancies(BATCH_ID);
    }

    @Test
    void useCaseExceptionPropagatesSameInstanceNoCatch() {
        RuntimeException boom = new RuntimeException("db down");
        doThrow(boom).when(useCase).getSettlementBatch(BATCH_ID);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> controller.getSettlementBatch(BATCH_ID));
        assertSame(boom, thrown);
    }

    // ---------- revenue splits ----------

    private CreateRevenueSplitRequest splitRequest(String splitType) {
        CreateRevenueSplitRequest request = new CreateRevenueSplitRequest();
        request.setPartnerId("partner-1");
        request.setName("Marketplace split");
        request.setDescription("default split");
        request.setSplitType(splitType);
        request.setCreatedBy("admin-1");
        return request;
    }

    @Test
    void createSplit201LocationCaptorAndMappingThorough() {
        when(useCase.createRevenueSplit("partner-1", "Marketplace split", "default split",
                SplitType.MIXED, "admin-1")).thenReturn(splitFixture());

        ResponseEntity<ApiResponse<RevenueSplitResponse>> r =
                controller.createRevenueSplit(splitRequest("MIXED"));

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals("/api/v1/settlements/revenue-splits/" + SPLIT_ID,
                r.getHeaders().getLocation().getPath());
        RevenueSplitResponse body = r.getBody().getData();
        assertEquals(SPLIT_ID, body.getId());
        assertEquals("partner-1", body.getPartnerId());
        assertEquals("Marketplace split", body.getName());
        assertEquals("default split", body.getDescription());
        assertEquals("MIXED", body.getSplitType());
        assertTrue(body.isActive());
        assertEquals(LocalDateTime.of(2026, 1, 1, 0, 0), body.getEffectiveFrom());
        assertEquals(LocalDateTime.of(2026, 12, 31, 0, 0), body.getEffectiveUntil());
        assertEquals("admin-1", body.getCreatedBy());
        assertEquals(LocalDateTime.of(2026, 1, 15, 12, 0), body.getCreatedAt());
        assertEquals(2, body.getStakeholders().size());
        assertEquals("acc-s1", body.getStakeholders().get(0).getAccountId());
        assertEquals("Seller One", body.getStakeholders().get(0).getName());
        assertEquals(new BigDecimal("70.00"), body.getStakeholders().get(0).getPercentage());
        assertEquals(new BigDecimal("0.00"), body.getStakeholders().get(0).getFixedAmount());
        assertEquals(1, body.getStakeholders().get(0).getPriority());
        assertEquals(UUID.fromString("1b2c3d4e-5678-4abc-9def-0123456789ab"), body.getStakeholders().get(0).getId());
        assertEquals("acc-s2", body.getStakeholders().get(1).getAccountId());
        assertEquals(new BigDecimal("5000.00"), body.getStakeholders().get(1).getFixedAmount());
        assertEquals(2, body.getStakeholders().get(1).getPriority());
        assertEquals(UUID.fromString("9e8d7c6b-5432-4fed-cba9-876543210fed"), body.getStakeholders().get(1).getId());
        verify(useCase).createRevenueSplit("partner-1", "Marketplace split", "default split",
                SplitType.MIXED, "admin-1");
    }

    @Test
    void createSplitLowercaseTypeIAEUseCaseUntouched() {
        assertThrows(IllegalArgumentException.class,
                () -> controller.createRevenueSplit(splitRequest("mixed")));
        verifyNoInteractions(useCase);
    }

    @Test
    void createSplitNullTypeNpeUseCaseUntouched() {
        assertThrows(NullPointerException.class,
                () -> controller.createRevenueSplit(splitRequest(null)));
        verifyNoInteractions(useCase);
    }

    @Test
    void getSplitHappyMapping() {
        when(useCase.getRevenueSplit(SPLIT_ID)).thenReturn(splitFixture());

        RevenueSplitResponse body = controller.getRevenueSplit(SPLIT_ID).getBody().getData();

        assertEquals(SPLIT_ID, body.getId());
        assertEquals("MIXED", body.getSplitType());
        assertEquals(2, body.getStakeholders().size());
    }

    @Test
    void listSplitsTwoElementsOrder() {
        RevenueSplit s1 = splitFixture();
        RevenueSplit s2 = splitFixture();
        s2.setId(UUID.randomUUID());
        s2.setName("Second");
        when(useCase.getRevenueSplitsByPartner("partner-1")).thenReturn(List.of(s1, s2));

        List<RevenueSplitResponse> body = controller.listRevenueSplits("partner-1").getBody().getData();

        assertEquals(2, body.size());
        assertEquals(SPLIT_ID, body.get(0).getId());
        assertEquals("Second", body.get(1).getName());
        verify(useCase).getRevenueSplitsByPartner("partner-1");
    }

    @Test
    void splitNullStakeholdersLeavesResponseUnset() {
        RevenueSplit split = splitFixture();
        split.setStakeholders(null);
        when(useCase.getRevenueSplit(SPLIT_ID)).thenReturn(split);

        assertNull(controller.getRevenueSplit(SPLIT_ID).getBody().getData().getStakeholders());
    }

    @Test
    void splitEmptyStakeholdersStaysEmptyList() {
        RevenueSplit split = splitFixture();
        split.setStakeholders(List.of());
        when(useCase.getRevenueSplit(SPLIT_ID)).thenReturn(split);

        assertEquals(List.of(), controller.getRevenueSplit(SPLIT_ID).getBody().getData().getStakeholders());
    }

    @Test
    void splitNullSplitTypeNpesAtName() {
        RevenueSplit split = splitFixture();
        split.setSplitType(null);
        when(useCase.getRevenueSplit(SPLIT_ID)).thenReturn(split);

        assertThrows(NullPointerException.class, () -> controller.getRevenueSplit(SPLIT_ID));
    }

    @Test
    void addStakeholderCaptorSixArgs() {
        AddStakeholderRequest request = new AddStakeholderRequest();
        request.setAccountId("acc-new");
        request.setName("New Seller");
        request.setPercentage(new BigDecimal("25.00"));
        request.setFixedAmount(new BigDecimal("1000.00"));
        request.setPriority(3);
        when(useCase.addStakeholder(eq(SPLIT_ID), eq("acc-new"), eq("New Seller"),
                eq(new BigDecimal("25.00")), eq(new BigDecimal("1000.00")), eq(3)))
                .thenReturn(splitFixture());

        controller.addStakeholder(SPLIT_ID, request);

        verify(useCase).addStakeholder(SPLIT_ID, "acc-new", "New Seller",
                new BigDecimal("25.00"), new BigDecimal("1000.00"), 3);
    }

    @Test
    void deactivateCaptor() {
        when(useCase.deactivateRevenueSplit(SPLIT_ID)).thenReturn(splitFixture());

        controller.deactivateRevenueSplit(SPLIT_ID);

        verify(useCase).deactivateRevenueSplit(SPLIT_ID);
    }

    @Test
    void calculateSplitsTwoMappingAndCaptor() {
        CalculatedSplit c1 = new CalculatedSplit();
        c1.setStakeholderId(UUID.fromString("1b2c3d4e-5678-4abc-9def-0123456789ab"));
        c1.setAccountId("acc-s1");
        c1.setName("Seller One");
        c1.setAmount(new BigDecimal("700000.00"));
        CalculatedSplit c2 = new CalculatedSplit();
        c2.setStakeholderId(UUID.fromString("9e8d7c6b-5432-4fed-cba9-876543210fed"));
        c2.setAccountId("acc-s2");
        c2.setName("Platform");
        c2.setAmount(new BigDecimal("300000.00"));
        when(useCase.calculateRevenueSplits(SPLIT_ID, new BigDecimal("1000000.00")))
                .thenReturn(List.of(c1, c2));

        ResponseEntity<ApiResponse<List<CalculatedSplitResponse>>> r =
                controller.calculateSplits(SPLIT_ID, new BigDecimal("1000000.00"));

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(2, r.getBody().getData().size());
        CalculatedSplitResponse first = r.getBody().getData().get(0);
        assertEquals(c1.getStakeholderId(), first.getStakeholderId());
        assertEquals("acc-s1", first.getAccountId());
        assertEquals("Seller One", first.getName());
        assertEquals(new BigDecimal("700000.00"), first.getAmount());
        assertEquals("Platform", r.getBody().getData().get(1).getName());
        assertEquals(new BigDecimal("300000.00"), r.getBody().getData().get(1).getAmount());
        verify(useCase).calculateRevenueSplits(SPLIT_ID, new BigDecimal("1000000.00"));
    }

    @Test
    void royaltyStatementVerbatimMonth13() {
        when(useCase.generateRoyaltyStatement("partner-1", "acc-1", 2026, 13)).thenReturn("STMT");

        ResponseEntity<ApiResponse<String>> r = controller.generateRoyaltyStatement("partner-1", "acc-1", 2026, 13);

        assertEquals("STMT", r.getBody().getData());
        verify(useCase).generateRoyaltyStatement("partner-1", "acc-1", 2026, 13);
    }
}
