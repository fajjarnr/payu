package id.payu.transaction.adapter.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.transaction.adapter.persistence.entity.TransactionEntity;
import id.payu.transaction.adapter.persistence.repository.TransactionJpaRepository;
import id.payu.transaction.config.ShardingConfig;
import id.payu.transaction.domain.model.TransactionStatus;
import id.payu.transaction.domain.model.TransactionType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

/**
 * Loop 159 delegation pins, retargeted 2026-12-13 to the Specification
 * executor: filtered list/count pass a non-null specification plus the
 * Pageable to the repository; the list pin also proves the adapter
 * appends deterministic tie-breakers (createdAt DESC, id DESC) after the
 * requested sort field. Specification predicate correctness itself is
 * proven against real PostgreSQL by
 * {@code TransactionFilteredQueryIntegrationTest} (mock delegation cannot
 * see PG parameter-typing failures). Sharding disabled so no partition
 * logging interferes.
 */
@ExtendWith(MockitoExtension.class)
class TransactionPersistenceAdapterFilteredTest {

    @Mock
    private TransactionJpaRepository transactionJpaRepository;

    @Mock
    private ShardingConfig shardingConfig;

    @InjectMocks
    private TransactionPersistenceAdapter adapter;

    private static final UUID ACCOUNT = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
    private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant END = Instant.parse("2026-02-01T00:00:00Z");

    @Test
    void findByAccountIdFilteredDelegatesAllArguments() {
        TransactionEntity entity = new TransactionEntity();
        var expectedPageable = PageRequest.of(1, 10,
                Sort.by(Sort.Direction.ASC, "amountValue")
                        .and(Sort.by(Sort.Direction.DESC, "createdAt"))
                        .and(Sort.by(Sort.Direction.DESC, "id")));
        when(transactionJpaRepository.findAll(
                org.mockito.ArgumentMatchers.<Specification<TransactionEntity>>any(),
                eq(expectedPageable)))
                .thenReturn(new PageImpl<>(List.of(entity)));

        var result = adapter.findByAccountIdFiltered(
                ACCOUNT, TransactionStatus.FAILED, TransactionType.QRIS_PAYMENT, START, END,
                1, 10, "amountValue", true);

        assertThat(result).containsExactly(entity);
        var specCaptor = org.mockito.ArgumentCaptor.forClass(Specification.class);
        verify(transactionJpaRepository).findAll(specCaptor.capture(), eq(expectedPageable));
        assertThat(specCaptor.getValue()).isNotNull();
    }

    @Test
    void createdAtSortSkipsDuplicateCreatedAtTieBreaker() {
        var expectedPageable = PageRequest.of(0, 10,
                Sort.by(Sort.Direction.DESC, "createdAt")
                        .and(Sort.by(Sort.Direction.DESC, "id")));
        when(transactionJpaRepository.findAll(
                org.mockito.ArgumentMatchers.<Specification<TransactionEntity>>any(),
                eq(expectedPageable)))
                .thenReturn(new PageImpl<>(List.of()));

        adapter.findByAccountIdFiltered(ACCOUNT, null, null, null, null, 0, 10, "createdAt", false);

        verify(transactionJpaRepository).findAll(
                org.mockito.ArgumentMatchers.<Specification<TransactionEntity>>any(),
                eq(expectedPageable));
    }

    @Test
    void countByAccountIdFilteredDelegatesAllArguments() {
        when(transactionJpaRepository.count(
                org.mockito.ArgumentMatchers.<Specification<TransactionEntity>>any()))
                .thenReturn(7L);

        long count = adapter.countByAccountIdFiltered(
                ACCOUNT, TransactionStatus.FAILED, TransactionType.QRIS_PAYMENT, START, END);

        assertThat(count).isEqualTo(7L);
        var specCaptor = org.mockito.ArgumentCaptor.forClass(Specification.class);
        verify(transactionJpaRepository).count(specCaptor.capture());
        assertThat(specCaptor.getValue()).isNotNull();
    }
}
