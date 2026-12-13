package id.payu.transaction.adapter.persistence;

import id.payu.transaction.config.ShardingConfig;
import id.payu.transaction.adapter.persistence.entity.TransactionEntity;
import id.payu.transaction.domain.port.out.TransactionPersistencePort;
import id.payu.transaction.adapter.persistence.repository.TransactionJpaRepository;
import id.payu.transaction.domain.model.TransactionStatus;
import id.payu.transaction.domain.model.TransactionType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
public class TransactionPersistenceAdapter implements TransactionPersistencePort {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(TransactionPersistenceAdapter.class);



    private final TransactionJpaRepository transactionJpaRepository;
    private final ShardingConfig shardingConfig;

    public TransactionPersistenceAdapter(TransactionJpaRepository transactionJpaRepository, ShardingConfig shardingConfig) {
        this.transactionJpaRepository = transactionJpaRepository;
        this.shardingConfig = shardingConfig;
    }

    @Override
    @Transactional
    public TransactionEntity save(TransactionEntity transaction) {
        if (shardingConfig.isEnabled()) {
            int partition = shardingConfig.calculatePartition(transaction.getSenderAccountId());
            log.debug("Saving transaction {} to partition {}", transaction.getId(), partition);
        }
        return transactionJpaRepository.save(transaction);
    }

    @Override
    public Optional<TransactionEntity> findById(UUID transactionId) {
        if (shardingConfig.isEnabled()) {
            log.debug("Finding transaction by ID {} (will scan all partitions)", transactionId);
        }
        return transactionJpaRepository.findById(transactionId);
    }

    @Override
    public List<TransactionEntity> findByAccountId(UUID accountId, int page, int size) {
        if (shardingConfig.isEnabled()) {
            log.debug("Finding transactions for account {} (sender+recipient lookup)", accountId);
        }
        return transactionJpaRepository.findByAccountId(accountId, PageRequest.of(page, size));
    }

    @Override
    public List<TransactionEntity> findByAccountIdFiltered(UUID accountId, TransactionStatus status,
            TransactionType type, Instant startDate, Instant endDate,
            int page, int size, String sortField, boolean ascending) {
        if (shardingConfig.isEnabled()) {
            log.debug("Finding filtered transactions for account {} (sender+recipient lookup)", accountId);
        }
        // Deterministic page boundaries (loop 159 audit): append createdAt DESC
        // (unless already the key) and id DESC after the requested sort field.
        var sort = org.springframework.data.domain.Sort.by(
                ascending ? org.springframework.data.domain.Sort.Direction.ASC
                        : org.springframework.data.domain.Sort.Direction.DESC,
                sortField);
        if (!"createdAt".equals(sortField)) {
            sort = sort.and(org.springframework.data.domain.Sort.by(
                    org.springframework.data.domain.Sort.Direction.DESC, "createdAt"));
        }
        sort = sort.and(org.springframework.data.domain.Sort.by(
                org.springframework.data.domain.Sort.Direction.DESC, "id"));
        Pageable pageable = PageRequest.of(page, size, sort);
        return transactionJpaRepository
                .findAll(filteredSpec(accountId, status, type, startDate, endDate), pageable)
                .getContent();
    }

    /**
     * Filter predicates are added only for non-null filters — never bind a
     * nullable JPQL parameter ({@code (:p IS NULL OR ...)} binds an untyped
     * NULL per occurrence, which PostgreSQL rejects with 42P18).
     */
    private org.springframework.data.jpa.domain.Specification<TransactionEntity> filteredSpec(
            UUID accountId, TransactionStatus status, TransactionType type,
            Instant startDate, Instant endDate) {
        return (root, query, cb) -> {
            var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
            predicates.add(cb.or(
                    cb.equal(root.get("senderAccountId"), accountId),
                    cb.equal(root.get("recipientAccountId"), accountId)));
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (type != null) {
                predicates.add(cb.equal(root.get("type"), type));
            }
            if (startDate != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), startDate));
            }
            if (endDate != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), endDate));
            }
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
    }

    @Override
    public long countByAccountIdFiltered(UUID accountId, TransactionStatus status,
            TransactionType type, Instant startDate, Instant endDate) {
        if (shardingConfig.isEnabled()) {
            log.debug("Counting filtered transactions for account {}", accountId);
        }
        return transactionJpaRepository.count(filteredSpec(accountId, status, type, startDate, endDate));
    }

    @Override
    public List<TransactionEntity> findByAccountIdKeyset(UUID accountId, Instant lastCreatedAt, UUID lastId, int limit) {
        if (shardingConfig.isEnabled()) {
            log.debug("Finding transactions keyset for account {} (sender+recipient lookup)", accountId);
        }
        if (lastCreatedAt == null || lastId == null) {
            return transactionJpaRepository.findByAccountId(accountId, PageRequest.of(0, limit));
        }
        return transactionJpaRepository.findByAccountIdKeyset(accountId, lastCreatedAt, lastId, PageRequest.of(0, limit));
    }

    @Override
    public long countByAccountId(UUID accountId) {
        if (shardingConfig.isEnabled()) {
            log.debug("Counting transactions for account {}", accountId);
        }
        return transactionJpaRepository.countByAccountId(accountId);
    }

    // RLS-DECLARED-QUERY-TX-001: only production callers are the non-transactional
    // gRPC GetByReference/ExistsByReference paths; without this tx the declared
    // query runs in autocommit, SET LOCAL is skipped, and FORCE RLS returns empty.
    @Override
    @Transactional(readOnly = true)
    public List<TransactionEntity> findByReferenceNumber(String referenceNumber) {
        if (shardingConfig.isEnabled()) {
            log.debug("Finding transactions by reference number {}", referenceNumber);
        }
        return transactionJpaRepository.findByReferenceNumber(referenceNumber).stream().toList();
    }

    @Override
    public List<TransactionEntity> findByReferenceNumberForUpdate(String referenceNumber) {
        if (shardingConfig.isEnabled()) {
            log.debug("Finding transaction by reference number for update {}", referenceNumber);
        }
        return transactionJpaRepository.findByReferenceNumberForUpdate(referenceNumber).stream().toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TransactionEntity> findByIdempotencyKey(String idempotencyKey) {
        if (shardingConfig.isEnabled()) {
            log.debug("Finding transactions by idempotency key {}", idempotencyKey);
        }
        return transactionJpaRepository.findByIdempotencyKey(idempotencyKey);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TransactionEntity> findExpiredPendingTransactions(Instant now) {
        if (shardingConfig.isEnabled()) {
            log.debug("Finding expired pending transactions as of {}", now);
        }
        return transactionJpaRepository.findExpiredPendingTransactions(now);
    }

    @Override
    @Transactional
    public List<TransactionEntity> saveAll(Iterable<TransactionEntity> transactions) {
        return transactionJpaRepository.saveAll(transactions);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TransactionEntity> findPendingOlderThan(Instant cutoff) {
        return transactionJpaRepository.findByStatusAndCreatedAtBefore(id.payu.transaction.domain.model.TransactionStatus.PENDING, cutoff);
    }

    /**
     * Find transactions by sender account ID (partition-aware).
     * When sharding is enabled, this query benefits from partition pruning.
     *
     * @param senderAccountId the sender account ID
     * @param page page number (0-indexed)
     * @param size page size
     * @return list of transactions
     */
    public List<TransactionEntity> findBySenderAccountId(UUID senderAccountId, int page, int size) {
        if (shardingConfig.isEnabled()) {
            int partition = shardingConfig.calculatePartition(senderAccountId);
            log.debug("Querying partition {} for sender account {}", partition, senderAccountId);
        }
        return transactionJpaRepository.findBySenderAccountId(senderAccountId, PageRequest.of(page, size));
    }

    /**
     * Find transactions by recipient account ID.
     * When sharding is enabled, this requires cross-partition scanning.
     *
     * @param recipientAccountId the recipient account ID
     * @param page page number (0-indexed)
     * @param size page size
     * @return list of transactions
     */
    public List<TransactionEntity> findByRecipientAccountId(UUID recipientAccountId, int page, int size) {
        if (shardingConfig.isEnabled()) {
            log.debug("Querying all partitions for recipient account {} (cross-partition scan)",
                    recipientAccountId);
        }
        return transactionJpaRepository.findByRecipientAccountId(recipientAccountId,
                PageRequest.of(page, size));
    }
}
