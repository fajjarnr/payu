package id.payu.transaction.application.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import id.payu.outbox.service.OutboxService;
import id.payu.transaction.adapter.persistence.entity.BatchDisbursementEntity;
import id.payu.transaction.adapter.persistence.entity.DisbursementEntity;
import id.payu.transaction.domain.model.Money;
import id.payu.security.multitenancy.TenantContext;
import id.payu.transaction.domain.model.BatchDisbursementStatus;
import id.payu.transaction.domain.port.in.BatchDisbursementUseCase;
import id.payu.transaction.domain.port.out.BatchDisbursementRepositoryPort;
import id.payu.transaction.domain.port.out.DisbursementRepositoryPort;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Application service for managing batch disbursements (bulk payouts).
 *
 * <p>This service orchestrates the batch disbursement lifecycle including:
 * <ul>
 *   <li>Batch creation with idempotency protection</li>
 *   <li>Item management (adding disbursements to batch)</li>
 *   <li>Sequential batch processing with error handling</li>
 *   <li>Progress tracking and aggregate status calculation</li>
 * </ul>
 *
 * <p>The service processes batch items sequentially with continue-on-error semantics,
 * ensuring partial failures don't stop the entire batch.
 *
 * @see BatchDisbursementEntity
 * @see BatchDisbursementUseCase
 */
@Service
@Transactional(readOnly = true)
public class BatchDisbursementService implements BatchDisbursementUseCase {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(BatchDisbursementService.class);

    private static final String AGGREGATE_TYPE = "BatchDisbursement";
    private static final String TOPIC_BATCH = "payu.transaction.disbursement-batch.v1";

    private final BatchDisbursementRepositoryPort batchRepository;
    private final DisbursementRepositoryPort disbursementRepository;
    private final DisbursementService disbursementService;
    private final OutboxService outboxService;
    private final TransactionTemplate txTemplate;

    public BatchDisbursementService(BatchDisbursementRepositoryPort batchRepository,
                                     DisbursementRepositoryPort disbursementRepository,
                                     DisbursementService disbursementService,
                                     OutboxService outboxService,
                                     PlatformTransactionManager transactionManager) {
        this.batchRepository = batchRepository;
        this.disbursementRepository = disbursementRepository;
        this.disbursementService = disbursementService;
        this.outboxService = outboxService;
        this.txTemplate = new TransactionTemplate(transactionManager);
    }

    @Override
    @Transactional
    public BatchDisbursementEntity createBatch(
            UUID sourceAccountId,
            String name,
            String description,
            String idempotencyKey) {

        log.info("Creating batch disbursement for account: {}, name: {}",
                sourceAccountId, name);

        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            Optional<BatchDisbursementEntity> existing = batchRepository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) {
                log.info("Returning existing batch for idempotency key: {}", idempotencyKey);
                return existing.get();
            }
        }

        // Create batch
        BatchDisbursementEntity batch = BatchDisbursementEntity.createWithIdempotencyKey(
                sourceAccountId,
                name,
                idempotencyKey != null && !idempotencyKey.isBlank()
                        ? idempotencyKey
                        : generateIdempotencyKey()
        );

        if (description != null && !description.isBlank()) {
            batch.setDescription(description);
        }

        BatchDisbursementEntity saved = batchRepository.save(batch);
        log.info("Created batch disbursement: {}", saved.getId());

        return saved;
    }

    @Override
    @Transactional
    public DisbursementEntity addBatchItem(
            UUID batchId,
            Money amount,
            String bankCode,
            String accountNumber,
            String accountName,
            String description) {

        log.info("Adding item to batch: {}, amount: {}, bank: {}",
                batchId, amount, bankCode);

        BatchDisbursementEntity batch = batchRepository.findById(batchId)
                .orElseThrow(() -> new IllegalArgumentException("Batch not found: " + batchId));

        // Create disbursement item
        DisbursementEntity item = DisbursementEntity.createWithIdempotencyKey(
                batch.getSourceAccountId(),
                amount,
                bankCode,
                accountNumber,
                accountName,
                generateIdempotencyKey()
        );

        if (description != null && !description.isBlank()) {
            item.setDescription(description);
        }

        // Add to batch
        batch.addItem(item);

        // Save both
        disbursementRepository.save(item);
        batchRepository.save(batch);

        log.info("Added item: {} to batch: {}", item.getId(), batchId);
        return item;
    }

    @Override
    public Optional<BatchDisbursementEntity> getBatch(UUID id) {
        return batchRepository.findById(id);
    }

    @Override
    public Optional<BatchDisbursementEntity> findBatchByIdempotencyKey(String idempotencyKey) {
        return batchRepository.findByIdempotencyKey(idempotencyKey);
    }

    @Override
    public List<BatchDisbursementEntity> listBatchesByAccount(UUID sourceAccountId, int limit, int offset) {
        return batchRepository.findBySourceAccountId(sourceAccountId, limit, offset);
    }

    @Override
    @Transactional
    public BatchDisbursementEntity processBatch(UUID id) {
        log.info("Processing batch: {}", id);

        BatchDisbursementEntity batch = batchRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Batch not found: " + id));

        // Transition to PROCESSING
        batch.process();
        batchRepository.save(batch);

        // Publish batch processing event to Kafka (outbox, same transaction)
        publishBatchProcessingStarted(id);

        // The actual item processing happens asynchronously via Kafka listener
        log.info("Batch {} queued for processing with {} items", id, batch.getItemCount());

        return batch;
    }

    /**
     * Publishes a batch-started event to the standard disbursement-batch topic
     * so {@link #processBatchItems} can process the items asynchronously.
     * ARCH-TOPIC-003: the original comment claimed this publish existed; it was
     * never wired — batches stayed in PROCESSING forever.
     */
    @Transactional
    public void publishBatchProcessingStarted(UUID batchId) {
        Map<String, Object> payload = Map.of("batchId", batchId.toString());
        outboxService.createEvent(
                AGGREGATE_TYPE,
                batchId.toString(),
                "BatchProcessingStarted",
                payload,
                null,
                TOPIC_BATCH
        );
        log.debug("Created outbox event for batch-started: {}", batchId);
    }

    /**
     * Kafka listener for processing batch items.
     * Processes items sequentially with continue-on-error semantics.
     *
     * @param record the CloudEvents envelope carrying the batch ID
     */
    @KafkaListener(
            topics = TOPIC_BATCH,
            groupId = "transaction-service",
            // outbox publishes JSON strings; the global JacksonJsonDeserializer
            // cannot read them without type headers (ARCH-TOPIC-003)
            properties = "value.deserializer=org.apache.kafka.common.serialization.StringDeserializer")
    // NOT_SUPPORTED (not bare removal): the class-level readOnly tx would
    // otherwise open first and freeze the GUC binding at 'default' on the
    // listener thread, hiding partner batches forever.
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void processBatchItems(ConsumerRecord<String, String> record) {
        UUID batchId = extractBatchId(record);
        if (batchId == null) {
            log.warn("Ignoring record without a valid batchId on {}", TOPIC_BATCH);
            return;
        }
        log.info("Processing batch items for batch: {}", batchId);

        // RLS-DECLARED-QUERY-TX-001 (Kafka entry, billing precedent): the
        // listener thread has no tenant. Snapshot scalars + pending item
        // IDs inside one SYSTEM-scoped read tx (items is LAZY — touching
        // it on the detached entity later would throw), then process each
        // item in its own template tx under the owning tenant with the
        // catch OUTSIDE the template (a shared tx would go rollback-only
        // on the first failing item and undo succeeded items).
        String previous = TenantContext.getTenantId();
        boolean previousExplicit = TenantContext.isExplicitlySet();
        TenantContext.setTenantId("SYSTEM");
        BatchSnapshot snapshot;
        try {
            snapshot = txTemplate.execute(status -> {
                BatchDisbursementEntity batch = batchRepository.findById(batchId)
                        .orElseThrow(() -> new IllegalArgumentException("Batch not found: " + batchId));
                List<UUID> pendingItemIds = batch.getItems().stream()
                        .filter(DisbursementEntity::isPending)
                        .map(DisbursementEntity::getId)
                        .toList();
                return new BatchSnapshot(batch.getStatus(), batch.getTenantId(), pendingItemIds);
            });
        } finally {
            restoreTenant(previous, previousExplicit);
        }

        switch (snapshot.status()) {
            case COMPLETED, PARTIAL, FAILED -> {
                log.warn("Ignoring {} event for batch {} in terminal status {}",
                        TOPIC_BATCH, batchId, snapshot.status());
                return;
            }
            default -> { }
        }

        TenantContext.setTenantId(snapshot.tenantId());
        int successCount = 0;
        int failCount = 0;
        try {
            for (UUID itemId : snapshot.pendingItemIds()) {
                try {
                    txTemplate.executeWithoutResult(status -> disbursementService.processDisbursement(itemId));
                    successCount++;
                    log.debug("Processed batch item: {}", itemId);
                } catch (Exception e) {
                    failCount++;
                    log.error("Failed to process batch item: {}", itemId, e);
                    // Continue processing other items - don't stop the batch
                }
            }
        } finally {
            restoreTenant(previous, previousExplicit);
        }

        log.info("Batch {} processing complete. Success: {}, Failed: {}",
                batchId, successCount, failCount);
    }

    private record BatchSnapshot(BatchDisbursementStatus status, String tenantId, List<UUID> pendingItemIds) {
    }

    private static void restoreTenant(String previous, boolean previousExplicit) {
        if (previousExplicit) {
            TenantContext.setTenantId(previous);
        } else {
            TenantContext.clear();
        }
    }

    /**
     * Extracts the batch ID from a CloudEvents envelope (or a bare UUID payload).
     */
    private UUID extractBatchId(ConsumerRecord<String, String> record) {
        try {
            String value = record.value();
            if (value == null || value.isBlank()) {
                return null;
            }
            String candidate;
            if (value.startsWith("{")) {
                JsonNode root = new ObjectMapper().readTree(value);
                JsonNode data = root.has("data") ? root.get("data") : root;
                candidate = data.path("batchId").asText();
                if (candidate.isBlank()) {
                    candidate = data.asText();
                }
            } else {
                candidate = value;
            }
            return candidate == null || candidate.isBlank() ? null : UUID.fromString(candidate);
        } catch (Exception e) {
            log.warn("Invalid batch processing event payload: {}", e.getMessage());
            return null;
        }
    }

    @Override
    public List<DisbursementEntity> getBatchItems(UUID batchId) {
        BatchDisbursementEntity batch = batchRepository.findById(batchId)
                .orElseThrow(() -> new IllegalArgumentException("Batch not found: " + batchId));
        return batch.getItems();
    }

    @Override
    public int getBatchProgress(UUID batchId) {
        BatchDisbursementEntity batch = batchRepository.findById(batchId)
                .orElseThrow(() -> new IllegalArgumentException("Batch not found: " + batchId));
        return batch.getProgressPercentage();
    }

    @Override
    @Transactional
    public BatchDisbursementEntity completeBatch(UUID id) {
        log.info("Completing batch: {}", id);

        BatchDisbursementEntity batch = batchRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Batch not found: " + id));

        batch.complete();
        BatchDisbursementEntity saved = batchRepository.save(batch);

        log.info("Batch {} completed with status: {}", id, saved.getStatus());
        return saved;
    }

    private String generateIdempotencyKey() {
        return "batch-" + UUID.randomUUID().toString().replace("-", "");
    }
}
