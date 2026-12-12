package id.payu.transaction.adapter.persistence.repository;

import id.payu.transaction.adapter.persistence.entity.TransactionEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import id.payu.transaction.domain.model.TransactionStatus;
import id.payu.transaction.domain.model.TransactionType;

/**
 * JPA repository for TransactionEntity entity with sharding/partitioning support.
 *
 * <p>When sharding is enabled, PostgreSQL automatically handles partition routing
 * through partition pruning. The queries below work transparently with both
 * the legacy transactions table and the new transactions_partitioned table.</p>
 *
 * <p>Key partition-aware queries:</p>
 * <ul>
 *   <li>findBySenderAccountId - Uses partition pruning (single partition)</li>
 *   <li>findByRecipientAccountId - Cross-partition scan (all partitions)</li>
 *   <li>findByAccountId - Combines sender and recipient lookups</li>
 * </ul>
 */
@Repository
public interface TransactionJpaRepository extends JpaRepository<TransactionEntity, UUID> {

    /**
     * Find transaction by unique reference number.
     * Global index ensures efficient lookup across all partitions.
     */
    Optional<TransactionEntity> findByReferenceNumber(String referenceNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM TransactionEntity t WHERE t.referenceNumber = :referenceNumber")
    Optional<TransactionEntity> findByReferenceNumberForUpdate(@Param("referenceNumber") String referenceNumber);
    Optional<TransactionEntity> findByIdempotencyKey(String idempotencyKey);

    /**
     * Find transactions for an account (both sender and recipient).
     * When sharding is enabled, this queries both:
     * - Sender partition (uses partition pruning)
     * - All partitions for recipient lookups
     */
    @Query("SELECT t FROM TransactionEntity t WHERE t.senderAccountId = :accountId OR t.recipientAccountId = :accountId ORDER BY t.createdAt DESC")
    List<TransactionEntity> findByAccountId(@Param("accountId") UUID accountId,
                                       org.springframework.data.domain.Pageable pageable);

    /**
     * Filtered variant (loop 159): null params disable their predicate; date
     * bounds inclusive. No ORDER BY — the Pageable sort governs (whitelisted
     * by the query handler to createdAt/amountValue/status).
     */
    @Query("SELECT t FROM TransactionEntity t WHERE (t.senderAccountId = :accountId OR t.recipientAccountId = :accountId) "
            + "AND (:status IS NULL OR t.status = :status) "
            + "AND (:type IS NULL OR t.type = :type) "
            + "AND (:startDate IS NULL OR t.createdAt >= :startDate) "
            + "AND (:endDate IS NULL OR t.createdAt <= :endDate)")
    List<TransactionEntity> findByAccountIdFiltered(@Param("accountId") UUID accountId,
            @Param("status") TransactionStatus status, @Param("type") TransactionType type,
            @Param("startDate") java.time.Instant startDate, @Param("endDate") java.time.Instant endDate,
            org.springframework.data.domain.Pageable pageable);

    @Query("SELECT COUNT(t) FROM TransactionEntity t WHERE (t.senderAccountId = :accountId OR t.recipientAccountId = :accountId) "
            + "AND (:status IS NULL OR t.status = :status) "
            + "AND (:type IS NULL OR t.type = :type) "
            + "AND (:startDate IS NULL OR t.createdAt >= :startDate) "
            + "AND (:endDate IS NULL OR t.createdAt <= :endDate)")
    long countByAccountIdFiltered(@Param("accountId") UUID accountId,
            @Param("status") TransactionStatus status, @Param("type") TransactionType type,
            @Param("startDate") java.time.Instant startDate, @Param("endDate") java.time.Instant endDate);

    /**
     * Keyset cursor pagination for account transactions (ARCH-PAGE-001).
     * Avoids O(N) offset scan overhead on large transaction history datasets.
     */
    @Query("SELECT t FROM TransactionEntity t WHERE (t.senderAccountId = :accountId OR t.recipientAccountId = :accountId) " +
           "AND (t.createdAt < :lastCreatedAt OR (t.createdAt = :lastCreatedAt AND t.id < :lastId)) " +
           "ORDER BY t.createdAt DESC, t.id DESC")
    List<TransactionEntity> findByAccountIdKeyset(
            @Param("accountId") UUID accountId,
            @Param("lastCreatedAt") java.time.Instant lastCreatedAt,
            @Param("lastId") UUID lastId,
            org.springframework.data.domain.Pageable pageable);

    @Query("SELECT COUNT(t) FROM TransactionEntity t WHERE t.senderAccountId = :accountId OR t.recipientAccountId = :accountId")
    long countByAccountId(@Param("accountId") UUID accountId);

    /**
     * Find transactions by sender account ID only.
     * When sharding is enabled, PostgreSQL prunes to a single partition.
     */
    @Query("SELECT t FROM TransactionEntity t WHERE t.senderAccountId = :accountId ORDER BY t.createdAt DESC")
    List<TransactionEntity> findBySenderAccountId(@Param("accountId") UUID accountId,
                                             org.springframework.data.domain.Pageable pageable);

    /**
     * Find transactions by recipient account ID only.
     * When sharding is enabled, this requires scanning all partitions.
     */
    @Query("SELECT t FROM TransactionEntity t WHERE t.recipientAccountId = :accountId ORDER BY t.createdAt DESC")
    List<TransactionEntity> findByRecipientAccountId(@Param("accountId") UUID accountId,
                                                org.springframework.data.domain.Pageable pageable);

    /**
     * Find transactions by status with pagination.
     * Useful for operational queries and monitoring.
     */
    @Query("SELECT t FROM TransactionEntity t WHERE t.status = :status ORDER BY t.createdAt DESC")
    List<TransactionEntity> findByStatus(@Param("status") TransactionStatus status,
                                     org.springframework.data.domain.Pageable pageable);

    /**
     * Find transactions by type with pagination.
     * Useful for analytics and reporting.
     */
    @Query("SELECT t FROM TransactionEntity t WHERE t.type = :type ORDER BY t.createdAt DESC")
    List<TransactionEntity> findByType(@Param("type") TransactionType type,
                                  org.springframework.data.domain.Pageable pageable);

    /**
     * Count transactions by sender account ID.
     * Uses partition pruning when sharding is enabled.
     */
    long countBySenderAccountId(UUID senderAccountId);

    /**
     * Count transactions by recipient account ID.
     * Requires scanning all partitions when sharding is enabled.
     */
    long countByRecipientAccountId(UUID recipientAccountId);

    /**
     * Find pending/processing transactions that have expired.
     * Used by PaymentExpiryScheduler to auto-cancel expired payments.
     */
    @Query("SELECT t FROM TransactionEntity t WHERE t.status IN ('PENDING', 'PROCESSING') " +
           "AND t.expiresAt IS NOT NULL AND t.expiresAt < :now")
    List<TransactionEntity> findExpiredPendingTransactions(@Param("now") java.time.Instant now);

    // TXN-HARDEN-004: reconciliation watermark — PENDING >5m
    List<TransactionEntity> findByStatusAndCreatedAtBefore(TransactionStatus status, java.time.Instant before);
    @Query("SELECT t FROM TransactionEntity t WHERE t.status = :status AND t.createdAt < :before")
    List<TransactionEntity> findReconcileCandidates(@Param("status") TransactionStatus status, @Param("before") java.time.Instant before);
}
