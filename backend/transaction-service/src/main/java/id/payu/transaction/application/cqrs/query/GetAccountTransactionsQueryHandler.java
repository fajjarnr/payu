package id.payu.transaction.application.cqrs.query;

import id.payu.transaction.application.cqrs.QueryHandler;
import id.payu.transaction.application.service.AuthorizationService;
import id.payu.transaction.adapter.persistence.entity.TransactionEntity;
import id.payu.transaction.domain.port.out.TransactionPersistencePort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Handler for the GetAccountTransactionsQuery.
 * Implements the read side of CQRS for retrieving account transactions.
 */
@Component
public class GetAccountTransactionsQueryHandler implements QueryHandler<GetAccountTransactionsQuery, List<TransactionEntity>> {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(GetAccountTransactionsQueryHandler.class);



    private final TransactionPersistencePort transactionPersistencePort;
    private final AuthorizationService authorizationService;

    public GetAccountTransactionsQueryHandler(TransactionPersistencePort transactionPersistencePort,
                                              AuthorizationService authorizationService) {
        this.transactionPersistencePort = transactionPersistencePort;
        this.authorizationService = authorizationService;
    }

    // Sort whitelist (entity property names); the "amount" alias is resolved
    // to amountValue at the web boundary (loop 159).
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("createdAt", "amountValue", "status");

    @Override
    public List<TransactionEntity> handle(GetAccountTransactionsQuery query) {
        log.info("Handling GetAccountTransactionsQuery for account: {}", query.accountId());

        authorizationService.verifyAccountOwnership(UUID.fromString(query.accountId()), query.userId());

        Sort sort = validateSort(query.sort());
        // Single-key sort crosses the domain port as primitives (loop 159
        // audit); the adapter appends createdAt/id tie-breakers.
        Sort.Order first = sort.iterator().next();
        return transactionPersistencePort.findByAccountIdFiltered(
                UUID.fromString(query.accountId()),
                query.status(),
                query.type(),
                query.startDate(),
                query.endDate(),
                query.page(),
                query.size(),
                first.getProperty(),
                first.getDirection() == Sort.Direction.ASC
        );
    }

    private Sort validateSort(Sort sort) {
        if (sort == null || sort.isUnsorted()) {
            return Sort.by(Sort.Direction.DESC, "createdAt");
        }
        for (Sort.Order order : sort) {
            if (!ALLOWED_SORT_FIELDS.contains(order.getProperty())) {
                throw new IllegalArgumentException("Unsupported sort field: " + order.getProperty());
            }
        }
        return sort;
    }
}
