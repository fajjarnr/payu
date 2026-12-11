package id.payu.transaction.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.transaction.adapter.persistence.entity.TransactionEntity;
import id.payu.transaction.application.service.TransactionArchivalService;
import id.payu.transaction.domain.model.Money;
import id.payu.transaction.domain.model.TransactionArchiveStatus;
import id.payu.transaction.domain.model.TransactionArchiveType;
import id.payu.transaction.domain.model.TransactionStatus;
import id.payu.transaction.domain.model.TransactionType;
import id.payu.transaction.domain.port.out.TransactionArchivalPersistencePort;
import id.payu.transaction.interfaces.dto.ArchivalResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Plain-instantiation characterization of TransactionArchivalService
 * (transaction-service). No prior test exists.
 *
 * <p>KNOWN DEFECT pinned as-is (ticket ARCHIVE-ENUM-MISMATCH-001):
 * convertToArchives uses TransactionArchiveType.valueOf(type.name()) and
 * TransactionArchiveStatus.valueOf(status.name()), but the name sets barely
 * intersect (types: only INTERNAL_TRANSFER/BILL_PAYMENT; statuses: only
 * PENDING/PROCESSING/COMPLETED/FAILED/CANCELLED). A TOP_UP row or a
 * VALIDATING row aborts the run when the batch containing it is converted
 * (earlier batches already archived+deleted) — the scheduler catches and
 * logs, so batches abort nightly. Happy-path fixtures therefore use ONLY
 * the intersection. Production fix is out of scope for this loop.
 * @Transactional per-batch notes bypassed by direct calls; @Value fields set via reflection helper.
 */
class TransactionArchivalServiceTest {

    private TransactionArchivalPersistencePort port;
    private TransactionArchivalService service;

    private static final UUID ACCOUNT_ID = UUID.fromString("1b2c3d4e-5678-4abc-9def-0123456789ab");
    private static final Instant CREATED = Instant.parse("2025-01-01T08:00:00Z");
    private static final Instant UPDATED = Instant.parse("2025-01-02T09:00:00Z");
    private static final Instant COMPLETED_AT = Instant.parse("2025-01-03T10:00:00Z");

    @BeforeEach
    void setUp() {
        port = mock(TransactionArchivalPersistencePort.class);
        service = newService(2);
    }

    private TransactionArchivalService newService(int batchSize) {
        TransactionArchivalService s = new TransactionArchivalService(port);
        ReflectionTestUtils.setField(s, "retentionMonths", 12);
        ReflectionTestUtils.setField(s, "batchSize", batchSize);
        ReflectionTestUtils.setField(s, "archivalEnabled", true);
        return s;
    }

    private TransactionEntity entity(String suffix, TransactionType type, TransactionStatus status) {
        TransactionEntity tx = new TransactionEntity();
        tx.setId(UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789" + suffix));
        tx.setReferenceNumber("REF-" + suffix);
        tx.setSenderAccountId(ACCOUNT_ID);
        tx.setRecipientAccountId(UUID.fromString("6f6f6f6f-6666-4abc-9def-0123456789ab"));
        tx.setType(type);
        tx.setAmount(Money.of(new BigDecimal("150000.00"), "IDR"));
        tx.setDescription("desc-" + suffix);
        tx.setStatus(status);
        tx.setFailureReason("fail-" + suffix);
        tx.setMetadata("meta-" + suffix);
        tx.setCreatedAt(CREATED);
        tx.setUpdatedAt(UPDATED);
        tx.setCompletedAt(COMPLETED_AT);
        return tx;
    }

    private TransactionEntity happyEntity(String suffix) {
        return entity(suffix, TransactionType.INTERNAL_TRANSFER, TransactionStatus.COMPLETED);
    }

    // ---------- disabled / empty ----------

    @Test
    void disabledResultNoPortInteractions() {
        ReflectionTestUtils.setField(service, "archivalEnabled", false);

        ArchivalResult r = service.archiveOldTransactions();

        assertEquals(0, r.getArchivedCount());
        assertNull(r.getBatchId());
        assertEquals("DISABLED", r.getStatus());
        verifyNoInteractions(port);
    }

    @Test
    void countZeroNoTransactionsCutoffBracketNoBatchFetch() {
        ArgumentCaptor<Instant> cutoff = ArgumentCaptor.forClass(Instant.class);
        when(port.countTransactionsToArchive(cutoff.capture())).thenReturn(0L);

        Instant before = ZonedDateTime.now(java.time.ZoneId.of("UTC")).minusMonths(12).toInstant();
        ArchivalResult r = service.archiveOldTransactions();
        Instant after = ZonedDateTime.now(java.time.ZoneId.of("UTC")).minusMonths(12).toInstant();

        assertEquals(0, r.getArchivedCount());
        assertNull(r.getBatchId());
        assertEquals("NO_TRANSACTIONS", r.getStatus());
        assertTrue(!cutoff.getValue().isBefore(before) && !cutoff.getValue().isAfter(after));
        verify(port, never()).getNextBatchId();
        verify(port, never()).findTransactionsToArchive(any(), org.mockito.ArgumentMatchers.anyInt());
    }

    // ---------- happy multi-batch ----------

    @Test
    void happyMultiBatchMappingDeletesAndCounts() {
        when(port.countTransactionsToArchive(any())).thenReturn(5L);
        when(port.getNextBatchId()).thenReturn(77L);
        TransactionEntity e1 = happyEntity("a1");
        TransactionEntity e2 = happyEntity("a2");
        TransactionEntity e3 = entity("a3", TransactionType.BILL_PAYMENT, TransactionStatus.FAILED);
        TransactionEntity e4 = happyEntity("a4");
        TransactionEntity e5 = happyEntity("a5");
        when(port.findTransactionsToArchive(any(), eq(2)))
                .thenReturn(List.of(e1, e2), List.of(e3, e4), List.of(e5));

        Instant windowStart = Instant.now();
        ArchivalResult r = service.archiveOldTransactions();
        Instant windowEnd = Instant.now();

        assertEquals(5, r.getArchivedCount());
        assertEquals(77L, r.getBatchId());
        assertEquals("COMPLETED", r.getStatus());

        @SuppressWarnings("unchecked") ArgumentCaptor<List<id.payu.transaction.adapter.persistence.entity.TransactionArchiveEntity>> archivesCaptor = ArgumentCaptor.forClass(List.class);
        verify(port, times(3)).archiveTransactions(archivesCaptor.capture());
        var batches = archivesCaptor.getAllValues();
        assertEquals(2, batches.get(0).size());
        assertEquals(2, batches.get(1).size());
        assertEquals(1, batches.get(2).size());

        id.payu.transaction.adapter.persistence.entity.TransactionArchiveEntity first =
                (id.payu.transaction.adapter.persistence.entity.TransactionArchiveEntity) batches.get(0).get(0);
        assertEquals(e1.getId(), first.getId());
        assertEquals("REF-a1", first.getReferenceNumber());
        assertEquals(ACCOUNT_ID, first.getSenderAccountId());
        assertEquals(e1.getRecipientAccountId(), first.getRecipientAccountId());
        assertEquals(TransactionArchiveType.INTERNAL_TRANSFER, first.getType());
        assertEquals(new BigDecimal("150000.0000"), first.getAmount());
        assertEquals("IDR", first.getCurrency());
        assertEquals("desc-a1", first.getDescription());
        assertEquals(TransactionArchiveStatus.COMPLETED, first.getStatus());
        assertEquals("fail-a1", first.getFailureReason());
        assertEquals("meta-a1", first.getMetadata());
        assertEquals(CREATED, first.getCreatedAt());
        assertEquals(UPDATED, first.getUpdatedAt());
        assertEquals(COMPLETED_AT, first.getCompletedAt());
        assertEquals("RETENTION_EXPIRED", first.getArchivalReason());
        assertEquals(77L, first.getArchivedBatchId());
        assertTrue(!first.getArchivedAt().isBefore(windowStart)
                && !first.getArchivedAt().isAfter(windowEnd));

        id.payu.transaction.adapter.persistence.entity.TransactionArchiveEntity third =
                (id.payu.transaction.adapter.persistence.entity.TransactionArchiveEntity) batches.get(1).get(0);
        assertEquals(TransactionArchiveType.BILL_PAYMENT, third.getType());
        assertEquals(TransactionArchiveStatus.FAILED, third.getStatus());
        // single archivedAt instant shared across the batch conversion
        assertEquals(first.getArchivedAt(),
                ((id.payu.transaction.adapter.persistence.entity.TransactionArchiveEntity) batches.get(0).get(1)).getArchivedAt());

        ArgumentCaptor<List<UUID>> idsCaptor = ArgumentCaptor.forClass(List.class);
        verify(port, times(3)).deleteArchivedTransactions(idsCaptor.capture());
        assertEquals(List.of(e1.getId(), e2.getId()), idsCaptor.getAllValues().get(0));
        assertEquals(List.of(e5.getId()), idsCaptor.getAllValues().get(2));
    }

    @Test
    void firstFindEmptyCompletesZeroWithBatchIdQuirk() {
        when(port.countTransactionsToArchive(any())).thenReturn(3L);
        when(port.getNextBatchId()).thenReturn(77L);
        when(port.findTransactionsToArchive(any(), eq(2))).thenReturn(List.of());

        ArchivalResult r = service.archiveOldTransactions();

        assertEquals(0, r.getArchivedCount());
        assertEquals(77L, r.getBatchId());
        assertEquals("COMPLETED", r.getStatus());
        verify(port, never()).archiveTransactions(any());
        verify(port, never()).deleteArchivedTransactions(any());
    }

    @Test
    void deleteThrowsBreaksBeforeIncrementStillCompleted() {
        when(port.countTransactionsToArchive(any())).thenReturn(2L);
        when(port.getNextBatchId()).thenReturn(77L);
        when(port.findTransactionsToArchive(any(), eq(2)))
                .thenReturn(List.of(happyEntity("a1"), happyEntity("a2")));
        doThrow(new RuntimeException("delete failed")).when(port).deleteArchivedTransactions(any());

        ArchivalResult r = service.archiveOldTransactions();

        assertEquals(0, r.getArchivedCount());
        assertEquals(77L, r.getBatchId());
        assertEquals("COMPLETED", r.getStatus());
        verify(port, times(1)).archiveTransactions(any());
        verify(port, times(1)).findTransactionsToArchive(any(), eq(2));
    }

    @Test
    void guardMaxBatchesOverArchivesBeyondCount() {
        TransactionArchivalService svc = newService(1);
        when(port.countTransactionsToArchive(any())).thenReturn(1L);
        when(port.getNextBatchId()).thenReturn(77L);
        AtomicInteger seq = new AtomicInteger();
        when(port.findTransactionsToArchive(any(), eq(1)))
                .thenAnswer(inv -> List.of(happyEntity("e" + seq.incrementAndGet())));

        ArchivalResult r = svc.archiveOldTransactions();

        assertEquals(4, r.getArchivedCount());
        assertEquals("COMPLETED", r.getStatus());
        verify(port, times(4)).findTransactionsToArchive(any(), eq(1));
        verify(port, times(4)).archiveTransactions(any());
    }

    // ---------- enum mismatch defect pins (ARCHIVE-ENUM-MISMATCH-001) ----------

    @Test
    void topUpTypeMismatchIAEBeforeArchiveOrDelete() {
        when(port.countTransactionsToArchive(any())).thenReturn(1L);
        when(port.getNextBatchId()).thenReturn(77L);
        when(port.findTransactionsToArchive(any(), eq(2)))
                .thenReturn(List.of(entity("c1", TransactionType.TOP_UP, TransactionStatus.COMPLETED)));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                service::archiveOldTransactions);

        assertTrue(ex.getMessage().contains("TOP_UP"));
        verify(port, never()).archiveTransactions(any());
        verify(port, never()).deleteArchivedTransactions(any());
    }

    @Test
    void validatingStatusMismatchIAEBeforeArchiveOrDelete() {
        when(port.countTransactionsToArchive(any())).thenReturn(1L);
        when(port.getNextBatchId()).thenReturn(77L);
        when(port.findTransactionsToArchive(any(), eq(2)))
                .thenReturn(List.of(entity("b1", TransactionType.INTERNAL_TRANSFER, TransactionStatus.VALIDATING)));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                service::archiveOldTransactions);

        assertTrue(ex.getMessage().contains("VALIDATING"));
        verify(port, never()).archiveTransactions(any());
        verify(port, never()).deleteArchivedTransactions(any());
    }

    @Test
    void amountMissingNpeBeforeArchive() {
        TransactionEntity tx = new TransactionEntity();
        tx.setId(UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab"));
        tx.setReferenceNumber("REF-NOAMOUNT");
        tx.setType(TransactionType.INTERNAL_TRANSFER);
        tx.setStatus(TransactionStatus.COMPLETED);
        when(port.countTransactionsToArchive(any())).thenReturn(1L);
        when(port.getNextBatchId()).thenReturn(77L);
        when(port.findTransactionsToArchive(any(), eq(2))).thenReturn(List.of(tx));

        assertThrows(NullPointerException.class, service::archiveOldTransactions);
        verify(port, never()).archiveTransactions(any());
        verify(port, never()).deleteArchivedTransactions(any());
    }

    @Test
    void typeNullNpeBeforeArchiveDbUnreachableLabelled() {
        // type column is nullable=false in production; fixture-only cell
        TransactionEntity tx = happyEntity("d2");
        tx.setType(null);
        when(port.countTransactionsToArchive(any())).thenReturn(1L);
        when(port.getNextBatchId()).thenReturn(77L);
        when(port.findTransactionsToArchive(any(), eq(2))).thenReturn(List.of(tx));

        assertThrows(NullPointerException.class, service::archiveOldTransactions);
        verify(port, never()).archiveTransactions(any());
    }

    // ---------- delegations ----------

    @Test
    void delegationsPassThroughIdentity() {
        var archList = List.of(id.payu.transaction.adapter.persistence.entity.TransactionArchiveEntity.builder()
                .id(UUID.randomUUID()).build());
        when(port.findByAccountId(ACCOUNT_ID, 1, 20)).thenReturn(archList);
        assertSame(archList, service.getArchivedTransactions(ACCOUNT_ID, 1, 20));

        when(port.findByBatchId(77L)).thenReturn(archList);
        assertSame(archList, service.getArchivedTransactionsByBatch(77L));
    }
    @Test
    void countTransactionsToArchiveOwnCutoffBracket() {
        ArgumentCaptor<Instant> cutoff = ArgumentCaptor.forClass(Instant.class);
        when(port.countTransactionsToArchive(cutoff.capture())).thenReturn(42L);

        Instant before = ZonedDateTime.now(java.time.ZoneId.of("UTC")).minusMonths(12).toInstant();
        long count = service.countTransactionsToArchive();
        Instant after = ZonedDateTime.now(java.time.ZoneId.of("UTC")).minusMonths(12).toInstant();

        assertEquals(42L, count);
        assertTrue(!cutoff.getValue().isBefore(before) && !cutoff.getValue().isAfter(after));
    }
}
