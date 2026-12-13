package id.payu.transaction.application.service;

import id.payu.security.multitenancy.TenantContext;
import id.payu.transaction.interfaces.dto.ArchivalResult;
import id.payu.transaction.adapter.persistence.entity.TransactionEntity;
import id.payu.transaction.adapter.persistence.entity.TransactionArchiveEntity;
import id.payu.transaction.domain.port.out.TransactionArchivalPersistencePort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import id.payu.transaction.domain.model.TransactionArchiveStatus;
import id.payu.transaction.domain.model.TransactionArchiveType;
import id.payu.transaction.domain.model.TransactionStatus;
import id.payu.transaction.domain.model.TransactionType;

@Service
public class TransactionArchivalService {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(TransactionArchivalService.class);



    private final TransactionArchivalPersistencePort archivalPersistencePort;

    public TransactionArchivalService(TransactionArchivalPersistencePort archivalPersistencePort) {
        this.archivalPersistencePort = archivalPersistencePort;
    }

    @Value("${archival.retention-months:12}")
    private int retentionMonths;

    @Value("${archival.batch-size:1000}")
    private int batchSize;

    @Value("${archival.enabled:true}")
    private boolean archivalEnabled;

    /**
     * The orchestrator for archiving old transactions.
     * We don't use @Transactional here so that each batch can be strictly committed.
     * (Assuming the persistence port manages its own transactions for save/delete).
     */
    public ArchivalResult archiveOldTransactions() {
        // RLS-DECLARED-QUERY-TX-001: nightly thread has no request tenant;
        // the scan and per-batch writes run as SYSTEM (sanctioned RLS
        // bypass) while archive rows carry their SOURCE tenant
        // (convertToArchives) so partner archives stay tenant-visible.
        String previous = TenantContext.getTenantId();
        boolean previousExplicit = TenantContext.isExplicitlySet();
        TenantContext.setTenantId("SYSTEM");
        try {
            return doArchiveOldTransactions();
        } finally {
            if (previousExplicit) {
                TenantContext.setTenantId(previous);
            } else {
                TenantContext.clear();
            }
        }
    }

    private ArchivalResult doArchiveOldTransactions() {
        if (!archivalEnabled) {
            log.info("TransactionEntity archival is disabled");
            return ArchivalResult.builder()
                    .archivedCount(0)
                    .batchId(null)
                    .status("DISABLED")
                    .build();
        }

        // BUG-BE-130: Use UTC explicitly for cutoff date calculation
        Instant cutoffDate = ZonedDateTime.now(ZoneId.of("UTC"))
                .minusMonths(retentionMonths)
                .toInstant();
                
        long totalToArchive = archivalPersistencePort.countTransactionsToArchive(cutoffDate);

        if (totalToArchive == 0) {
            log.info("No transactions to archive older than {}", cutoffDate);
            return ArchivalResult.builder()
                    .archivedCount(0)
                    .batchId(null)
                    .status("NO_TRANSACTIONS")
                    .build();
        }

        log.info("Starting archival of {} transactions older than {}", totalToArchive, cutoffDate);
        Long batchId = archivalPersistencePort.getNextBatchId();
        int totalArchived = 0;

        int processedBatches = 0;
        // BUG-BE-129: Infinite loop guard. Calculate max needed batches based on count and batchSize
        // We add a safety multiplier (e.g. * 2) in case more transactions became eligible during processing
        long maxBatches = ((totalToArchive / batchSize) + 1) * 2;
        
        while (processedBatches < maxBatches) {
            List<TransactionEntity> transactions = archivalPersistencePort.findTransactionsToArchive(cutoffDate, batchSize);

            if (transactions.isEmpty()) {
                break;
            }

            // BUG-BE-128: (Mitigation) In a full CQRS we'd split the archive and delete.
            // Assuming the persistence port has transaction control.
            List<TransactionArchiveEntity> archives = convertToArchives(transactions, batchId);
            archivalPersistencePort.archiveTransactions(archives);

            List<UUID> transactionIds = transactions.stream()
                    .map(TransactionEntity::getId)
                    .collect(Collectors.toList());
                    
            try {
                archivalPersistencePort.deleteArchivedTransactions(transactionIds);
            } catch (Exception e) {
                log.error("Failed to delete migrated origin transactions. Archival aborted to prevent duplicated records.", e);
                break;
            }

            totalArchived += transactions.size();
            processedBatches++;

            log.debug("Archived batch {}/{}: {} transactions in batch {}",
                    processedBatches, maxBatches, transactions.size(), batchId);

            if (transactions.size() < batchSize) {
                break;
            }
        }
        
        if (processedBatches >= maxBatches && totalArchived < totalToArchive) {
            log.warn("Archival stopped prematurely due to max batches guard limit reached. Suspected infinite loop.");
        }

        log.info("Completed archival of {} transactions in batch {}", totalArchived, batchId);
        return ArchivalResult.builder()
                .archivedCount(totalArchived)
                .batchId(batchId)
                .status("COMPLETED")
                .build();
    }

    public List<TransactionArchiveEntity> getArchivedTransactions(UUID accountId, int page, int size) {
        return archivalPersistencePort.findByAccountId(accountId, page, size);
    }

    public List<TransactionArchiveEntity> getArchivedTransactionsByBatch(Long batchId) {
        return archivalPersistencePort.findByBatchId(batchId);
    }

    public long countTransactionsToArchive() {
        Instant cutoffDate = ZonedDateTime.now(ZoneId.of("UTC")).minusMonths(retentionMonths).toInstant();
        return archivalPersistencePort.countTransactionsToArchive(cutoffDate);
    }

    private List<TransactionArchiveEntity> convertToArchives(List<TransactionEntity> transactions, Long batchId) {
        Instant archivedAt = Instant.now();
        List<TransactionArchiveEntity> archives = new ArrayList<>();

        for (TransactionEntity transaction : transactions) {
            TransactionArchiveEntity archive = TransactionArchiveEntity.builder()
                    .id(transaction.getId())
                    .referenceNumber(transaction.getReferenceNumber())
                    .senderAccountId(transaction.getSenderAccountId())
                    .recipientAccountId(transaction.getRecipientAccountId())
                    .type(toArchiveType(transaction.getType()))
                    .amount(transaction.getAmount().getAmount())
                    .currency(transaction.getAmount().getCurrency().getCurrencyCode())
                    .description(transaction.getDescription())
                    .status(toArchiveStatus(transaction.getStatus()))
                    .failureReason(transaction.getFailureReason())
                    .metadata(transaction.getMetadata())
                    .createdAt(transaction.getCreatedAt())
                    .updatedAt(transaction.getUpdatedAt())
                    .completedAt(transaction.getCompletedAt())
                    .archivedAt(archivedAt)
                    .archivalReason("RETENTION_EXPIRED")
                    .archivedBatchId(batchId)
                    .build();
            // Source tenant: the builder does not set it; a null tenant
            // would be stamped from the (SYSTEM) nightly context.
            archive.setTenantId(transaction.getTenantId());
            archives.add(archive);
        }

        return archives;
    }

    // ARCHIVE-ENUM-MISMATCH-001: explicit exhaustive mappings. The source and
    // archive enum name sets barely intersect, so valueOf(name()) aborted the
    // archival run on any TOP_UP/BIFAST_TRANSFER/... or VALIDATING/... row.
    // Switch expressions are exhaustive: a new source enum value fails
    // compilation here instead of aborting the nightly run. Archive targets
    // are all permitted by transaction_archives constraints (type has no
    // CHECK; status CHECK per V33 includes VALIDATING/PENDING_*; V32 widened
    // the status column to VARCHAR(40)).
    private static TransactionArchiveType toArchiveType(TransactionType type) {
        return switch (type) {
            case INTERNAL_TRANSFER -> TransactionArchiveType.INTERNAL_TRANSFER;
            case BIFAST_TRANSFER -> TransactionArchiveType.BI_FAST;
            case SKN_TRANSFER -> TransactionArchiveType.SKN;
            case RTGS_TRANSFER -> TransactionArchiveType.RTGS;
            case QRIS_PAYMENT -> TransactionArchiveType.QRIS;
            case BILL_PAYMENT -> TransactionArchiveType.BILL_PAYMENT;
            case TOP_UP -> TransactionArchiveType.TOP_UP;
        };
    }

    private static TransactionArchiveStatus toArchiveStatus(TransactionStatus status) {
        return switch (status) {
            case PENDING -> TransactionArchiveStatus.PENDING;
            case VALIDATING -> TransactionArchiveStatus.VALIDATING;
            case PROCESSING -> TransactionArchiveStatus.PROCESSING;
            case COMPLETED -> TransactionArchiveStatus.COMPLETED;
            case FAILED -> TransactionArchiveStatus.FAILED;
            case CANCELLED -> TransactionArchiveStatus.CANCELLED;
            case PENDING_COMPLIANCE_REVIEW -> TransactionArchiveStatus.PENDING_COMPLIANCE_REVIEW;
            case PENDING_STEP_UP -> TransactionArchiveStatus.PENDING_STEP_UP;
        };
    }
}
