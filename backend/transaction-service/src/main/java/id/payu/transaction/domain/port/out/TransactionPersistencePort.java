package id.payu.transaction.domain.port.out;

import id.payu.transaction.adapter.persistence.entity.TransactionEntity;
import id.payu.transaction.domain.model.TransactionStatus;
import id.payu.transaction.domain.model.TransactionType;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TransactionPersistencePort {
    TransactionEntity save(TransactionEntity transaction);
    Optional<TransactionEntity> findById(UUID transactionId);
    List<TransactionEntity> findByAccountId(UUID accountId, int page, int size);
    /**
     * Filtered list (loop 159): null filter args mean no filter; dates
     * inclusive. Primitive page/sort args keep Spring types out of the
     * domain port (ArchitectureTest); the adapter adds deterministic
     * tie-breakers after the requested sort field.
     */
    List<TransactionEntity> findByAccountIdFiltered(UUID accountId, TransactionStatus status,
            TransactionType type, Instant startDate, Instant endDate,
            int page, int size, String sortField, boolean ascending);
    /** Filtered count with predicates identical to {@link #findByAccountIdFiltered}. */
    long countByAccountIdFiltered(UUID accountId, TransactionStatus status,
            TransactionType type, Instant startDate, Instant endDate);
    default List<TransactionEntity> findByAccountIdKeyset(UUID accountId, Instant lastCreatedAt, UUID lastId, int limit) {
        return findByAccountId(accountId, 0, limit);
    }
    long countByAccountId(UUID accountId);
    List<TransactionEntity> findByReferenceNumber(String referenceNumber);

    /**
     * IMP-5: row locked FOR UPDATE — serializes concurrent callbacks so the
     * terminal-status check in the settle flow is race-free.
     */
    List<TransactionEntity> findByReferenceNumberForUpdate(String referenceNumber);
    Optional<TransactionEntity> findByIdempotencyKey(String idempotencyKey);
    List<TransactionEntity> findExpiredPendingTransactions(Instant now);
    List<TransactionEntity> saveAll(Iterable<TransactionEntity> transactions);
    List<TransactionEntity> findPendingOlderThan(Instant cutoff);
}
