package id.payu.transaction.adapter.persistence;

import id.payu.transaction.adapter.persistence.entity.TransactionEntity;
import id.payu.transaction.adapter.persistence.entity.TransactionArchiveEntity;
import id.payu.transaction.domain.port.out.TransactionArchivalPersistencePort;
import id.payu.transaction.adapter.persistence.repository.TransactionArchiveJpaRepository;
import id.payu.transaction.adapter.persistence.repository.TransactionJpaRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Component
public class TransactionArchivalPersistenceAdapter implements TransactionArchivalPersistencePort {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(TransactionArchivalPersistenceAdapter.class);



    private final TransactionArchiveJpaRepository transactionArchiveJpaRepository;
    private final TransactionJpaRepository transactionJpaRepository;
    private final JdbcTemplate jdbcTemplate;

    public TransactionArchivalPersistenceAdapter(TransactionArchiveJpaRepository transactionArchiveJpaRepository,
                                                  TransactionJpaRepository transactionJpaRepository,
                                                  JdbcTemplate jdbcTemplate) {
        this.transactionArchiveJpaRepository = transactionArchiveJpaRepository;
        this.transactionJpaRepository = transactionJpaRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TransactionEntity> findTransactionsToArchive(Instant beforeDate, int limit) {
        Pageable pageable = PageRequest.of(0, limit);
        return transactionArchiveJpaRepository.findTransactionsToArchive(beforeDate, pageable);
    }

    @Override
    @Transactional
    public void archiveTransactions(List<TransactionArchiveEntity> archives) {
        if (archives.isEmpty()) {
            return;
        }
        // Retry safety: a prior run may have committed archives but failed
        // the source delete; those ids are already archived — skip them
        // instead of failing every subsequent batch on the PK.
        List<TransactionArchiveEntity> pending = archives.stream()
                .filter(a -> !transactionArchiveJpaRepository.existsById(a.getId()))
                .toList();
        if (!pending.isEmpty()) {
            transactionArchiveJpaRepository.saveAll(pending);
        }
    }

    @Override
    @Transactional
    public void deleteArchivedTransactions(List<UUID> transactionIds) {
        if (transactionIds.isEmpty()) {
            return;
        }

        // IN placeholders, not ANY(?): JdbcTemplate spreads an Object[]
        // argument across parameters, so ANY(?) received one parameter
        // per UUID ("column index out of range") and the delete always
        // failed — archival aborted before counting any batch.
        String placeholders = String.join(",", java.util.Collections.nCopies(transactionIds.size(), "?"));
        String sql = "DELETE FROM transactions WHERE id IN (" + placeholders + ")";
        jdbcTemplate.update(sql, transactionIds.toArray());
    }

    @Override
    public Long getNextBatchId() {
        String sql = "SELECT nextval('archival_batch_id_seq')";
        Long batchId = jdbcTemplate.queryForObject(sql, Long.class);
        return batchId != null ? batchId : 1L;
    }

    @Override
    @Transactional(readOnly = true)
    public long countTransactionsToArchive(Instant beforeDate) {
        return transactionArchiveJpaRepository.countTransactionsToArchive(beforeDate);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TransactionArchiveEntity> findByAccountId(UUID accountId, int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        return transactionArchiveJpaRepository.findByAccountId(accountId, pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TransactionArchiveEntity> findByBatchId(Long batchId) {
        return transactionArchiveJpaRepository.findByArchivedBatchId(batchId);
    }
}
