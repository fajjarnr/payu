package id.payu.transaction.application.cqrs.query;

import id.payu.transaction.adapter.persistence.entity.TransactionEntity;
import id.payu.transaction.application.cqrs.Query;
import id.payu.transaction.domain.model.TransactionStatus;
import id.payu.transaction.domain.model.TransactionType;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Sort;

/**
 * Query to get transactions for an account with pagination and optional
 * filters (TXN-LIST-FILTER-UNUSED-001, loop 159). Null filter fields mean
 * "no filter". Date bounds are inclusive on both ends.
 * This is a read operation that does not modify state.
 */
public record GetAccountTransactionsQuery(
        String accountId,
        String userId,
        int page,
        int size,
        TransactionStatus status,
        TransactionType type,
        Instant startDate,
        Instant endDate,
        Sort sort
) implements Query<List<TransactionEntity>> {

    public GetAccountTransactionsQuery {
        if (startDate != null && endDate != null && startDate.isAfter(endDate)) {
            throw new IllegalArgumentException(
                    "startDate (" + startDate + ") must not be after endDate (" + endDate + ")");
        }
    }

    /** Legacy construction without filters (summary scan, internal callers). */
    public GetAccountTransactionsQuery(String accountId, String userId, int page, int size) {
        this(accountId, userId, page, size, null, null, null, null,
                Sort.by(Sort.Direction.DESC, "createdAt"));
    }
}
