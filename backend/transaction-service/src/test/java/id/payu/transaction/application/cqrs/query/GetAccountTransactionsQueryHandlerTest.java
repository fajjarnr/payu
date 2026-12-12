package id.payu.transaction.application.cqrs.query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.transaction.adapter.persistence.entity.TransactionEntity;
import id.payu.transaction.application.service.AuthorizationService;
import id.payu.transaction.domain.model.TransactionStatus;
import id.payu.transaction.domain.model.TransactionType;
import id.payu.transaction.domain.port.out.TransactionPersistencePort;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/**
 * Loop 159 pins: handler ownership-checks first, forwards filters + page +
 * whitelisted sort to the filtered port query, defaults unsorted to
 * createdAt DESC, and rejects non-whitelisted sort fields before any port
 * call. (Date-range validation lives in the query record's compact
 * constructor — pinned at controller level.)
 */
class GetAccountTransactionsQueryHandlerTest {

    private static final UUID ACCOUNT = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
    private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant END = Instant.parse("2026-02-01T00:00:00Z");

    private final TransactionPersistencePort port = mock(TransactionPersistencePort.class);
    private final AuthorizationService authorization = mock(AuthorizationService.class);
    private final GetAccountTransactionsQueryHandler handler =
            new GetAccountTransactionsQueryHandler(port, authorization);

    @Test
    void ownershipCheckedFirstThenFiltersAndSortForwarded() {
        TransactionEntity entity = new TransactionEntity();
        when(port.findByAccountIdFiltered(
                org.mockito.ArgumentMatchers.eq(ACCOUNT),
                org.mockito.ArgumentMatchers.eq(TransactionStatus.COMPLETED),
                org.mockito.ArgumentMatchers.eq(TransactionType.BILL_PAYMENT),
                org.mockito.ArgumentMatchers.eq(START),
                org.mockito.ArgumentMatchers.eq(END),
                org.mockito.ArgumentMatchers.eq(2),
                org.mockito.ArgumentMatchers.eq(50),
                org.mockito.ArgumentMatchers.eq("amountValue"),
                org.mockito.ArgumentMatchers.eq(true)))
                .thenReturn(List.of(entity));

        var query = new GetAccountTransactionsQuery(
                ACCOUNT.toString(), "user-1", 2, 50,
                TransactionStatus.COMPLETED, TransactionType.BILL_PAYMENT, START, END,
                Sort.by(Sort.Direction.ASC, "amountValue"));
        List<TransactionEntity> result = handler.handle(query);

        assertThat(result).containsExactly(entity);
        var inOrder = inOrder(authorization, port);
        inOrder.verify(authorization).verifyAccountOwnership(ACCOUNT, "user-1");
        inOrder.verify(port).findByAccountIdFiltered(
                org.mockito.ArgumentMatchers.eq(ACCOUNT),
                org.mockito.ArgumentMatchers.eq(TransactionStatus.COMPLETED),
                org.mockito.ArgumentMatchers.eq(TransactionType.BILL_PAYMENT),
                org.mockito.ArgumentMatchers.eq(START),
                org.mockito.ArgumentMatchers.eq(END),
                org.mockito.ArgumentMatchers.eq(2),
                org.mockito.ArgumentMatchers.eq(50),
                org.mockito.ArgumentMatchers.eq("amountValue"),
                org.mockito.ArgumentMatchers.eq(true));
    }

    @Test
    void unsortedOrNullSortDefaultsToCreatedAtDesc() {
        when(port.findByAccountIdFiltered(
                org.mockito.ArgumentMatchers.eq(ACCOUNT),
                org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.eq(0),
                org.mockito.ArgumentMatchers.eq(20),
                org.mockito.ArgumentMatchers.eq("createdAt"),
                org.mockito.ArgumentMatchers.eq(false)))
                .thenReturn(List.of());

        handler.handle(new GetAccountTransactionsQuery(
                ACCOUNT.toString(), "user-1", 0, 20, null, null, null, null, null));

        verify(port).findByAccountIdFiltered(
                org.mockito.ArgumentMatchers.eq(ACCOUNT),
                org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.eq(0),
                org.mockito.ArgumentMatchers.eq(20),
                org.mockito.ArgumentMatchers.eq("createdAt"),
                org.mockito.ArgumentMatchers.eq(false));
    }

    @Test
    void nonWhitelistedSortFieldRejectedBeforePortCall() {
        var query = new GetAccountTransactionsQuery(
                ACCOUNT.toString(), "user-1", 0, 20, null, null, null, null,
                Sort.by(Sort.Direction.ASC, "amount"));

        assertThatThrownBy(() -> handler.handle(query))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported sort field: amount");
        verifyNoInteractions(port);
    }
}
