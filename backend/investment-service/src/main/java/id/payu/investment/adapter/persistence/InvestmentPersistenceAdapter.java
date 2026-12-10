package id.payu.investment.adapter.persistence;

import id.payu.investment.adapter.persistence.repository.DepositRepository;
import id.payu.investment.adapter.persistence.repository.GoldRepository;
import id.payu.investment.adapter.persistence.repository.InvestmentAccountRepository;
import id.payu.investment.adapter.persistence.repository.InvestmentTransactionRepository;
import id.payu.investment.adapter.persistence.repository.InvestmentOperationRepository;
import id.payu.investment.adapter.persistence.repository.MutualFundRepository;
import id.payu.investment.domain.model.Deposit;
import id.payu.investment.domain.model.Gold;
import id.payu.investment.domain.model.InvestmentAccount;
import id.payu.investment.domain.model.InvestmentTransaction;
import id.payu.investment.domain.model.MutualFund;
import id.payu.investment.domain.model.InvestmentOperation;
import id.payu.investment.domain.model.InvestmentOperationStatus;
import id.payu.investment.domain.port.out.InvestmentPersistencePort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import java.time.LocalDateTime;
import java.util.List;
import id.payu.investment.domain.model.AccountStatus;
import id.payu.investment.domain.model.DepositStatus;
import id.payu.investment.domain.model.FundStatus;
import id.payu.investment.domain.model.FundType;
import id.payu.investment.domain.model.InvestmentType;
import id.payu.investment.domain.model.TransactionStatus;
import id.payu.investment.domain.model.TransactionType;

@Component
@RequiredArgsConstructor
public class InvestmentPersistenceAdapter implements InvestmentPersistencePort {

    private final InvestmentAccountRepository accountRepository;
    private final DepositRepository depositRepository;
    private final MutualFundRepository mutualFundRepository;
    private final GoldRepository goldRepository;
    private final InvestmentTransactionRepository transactionRepository;
    private final InvestmentOperationRepository operationRepository;

    @Override
    @Transactional
    public InvestmentAccount saveAccount(InvestmentAccount account) {
        InvestmentAccountEntity entity = toAccountEntity(account);
        InvestmentAccountEntity savedEntity = accountRepository.save(entity);
        return toAccountDomain(savedEntity);
    }

    @Override
    public Optional<InvestmentAccount> findAccountById(UUID id) {
        return accountRepository.findById(id).map(this::toAccountDomain);
    }

    @Override
    public Optional<InvestmentAccount> findAccountByUserId(String userId) {
        return accountRepository.findByUserId(userId).map(this::toAccountDomain);
    }

    @Override
    public boolean existsAccountByUserId(String userId) {
        return accountRepository.existsByUserId(userId);
    }

    @Override
    @Transactional
    public Deposit saveDeposit(Deposit deposit) {
        DepositEntity entity = toDepositEntity(deposit);
        DepositEntity savedEntity = depositRepository.save(entity);
        return toDepositDomain(savedEntity);
    }

    @Override
    public Optional<Deposit> findDepositById(UUID id) {
        return depositRepository.findById(id).map(this::toDepositDomain);
    }

    @Override
    @Transactional
    public MutualFund saveMutualFund(MutualFund fund) {
        MutualFundEntity entity = toMutualFundEntity(fund);
        MutualFundEntity savedEntity = mutualFundRepository.save(entity);
        return toMutualFundDomain(savedEntity);
    }

    @Override
    public Optional<MutualFund> findFundByCode(String code) {
        return mutualFundRepository.findByCode(code).map(this::toMutualFundDomain);
    }

    @Override
    @Transactional
    public Gold saveGold(Gold gold) {
        GoldEntity entity = toGoldEntity(gold);
        GoldEntity savedEntity = goldRepository.saveAndFlush(entity);
        return toGoldDomain(savedEntity);
    }

    @Override
    public Optional<Gold> findGoldByUserId(String userId) {
        return goldRepository.findByUserId(userId).map(this::toGoldDomain);
    }

    @Override
    public Optional<Gold> findGoldById(UUID id) {
        return goldRepository.findById(id).map(this::toGoldDomain);
    }

    @Override
    @Transactional
    public InvestmentTransaction saveTransaction(InvestmentTransaction transaction) {
        InvestmentTransactionEntity entity = toTransactionEntity(transaction);
        InvestmentTransactionEntity savedEntity = transactionRepository.save(entity);
        return toTransactionDomain(savedEntity);
    }

    @Override
    public Optional<InvestmentTransaction> findTransactionById(UUID id) {
        return transactionRepository.findById(id).map(this::toTransactionDomain);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public InvestmentOperation createInvestmentOperation(InvestmentOperation operation) {
        return toOperationDomain(operationRepository.save(toOperationEntity(operation)));
    }

    @Override
    @Transactional
    public InvestmentOperation saveInvestmentOperation(InvestmentOperation operation) {
        // Flush so the returned domain carries the post-increment @Version;
        // callers re-save the same operation later in the purchase flow.
        return toOperationDomain(operationRepository.saveAndFlush(toOperationEntity(operation)));
    }

    @Override
    public Optional<InvestmentOperation> findInvestmentOperationByIdempotencyKey(String idempotencyKey) {
        return operationRepository.findByIdempotencyKey(idempotencyKey).map(this::toOperationDomain);
    }

    @Override
    public List<InvestmentOperation> findInvestmentOperationsForReconciliation(
            List<InvestmentOperationStatus> statuses, LocalDateTime now) {
        return operationRepository
                .findByStatusInAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAsc(statuses, now)
                .stream()
                .map(this::toOperationDomain)
                .toList();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markInvestmentOperationCompensationPending(UUID operationId, String reason) {
        operationRepository.findById(operationId).ifPresent(operation -> {
            operation.setStatus(InvestmentOperationStatus.COMPENSATION_PENDING);
            operation.setFailureReason(reason);
            operation.setNextAttemptAt(LocalDateTime.now());
            operation.setUpdatedAt(LocalDateTime.now());
            operationRepository.save(operation);
        });
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markInvestmentOperationRetry(UUID operationId, String reason) {
        operationRepository.findById(operationId).ifPresent(operation -> {
            InvestmentOperation domain = toOperationDomain(operation);
            domain.scheduleRetry(reason);
            operation.setRetryCount(domain.getRetryCount());
            operation.setFailureReason(domain.getFailureReason());
            operation.setNextAttemptAt(domain.getNextAttemptAt());
            operation.setUpdatedAt(domain.getUpdatedAt());
            operationRepository.save(operation);
        });
    }

    @Override
    @Transactional
    public void updateAccountBalance(UUID accountId, BigDecimal amount) {
        accountRepository.findById(accountId).ifPresent(account -> {
            BigDecimal newTotalBalance = account.getTotalBalance().add(amount);
            BigDecimal newAvailableBalance = account.getAvailableBalance().add(amount);
            account.setTotalBalance(newTotalBalance);
            account.setAvailableBalance(newAvailableBalance);
            accountRepository.save(account);
        });
    }

    @Override
    public MutualFund getLatestFundPrice(String code) {
        return mutualFundRepository.findByCode(code)
                .map(this::toMutualFundDomain)
                .orElse(null);
    }

    @Override
    public BigDecimal getLatestGoldPrice() {
        return BigDecimal.valueOf(1250000);
    }

    private InvestmentAccount toAccountDomain(InvestmentAccountEntity entity) {
        return InvestmentAccount.builder()
                .id(entity.getId())
                .userId(entity.getUserId())
                .totalBalance(entity.getTotalBalance())
                .availableBalance(entity.getAvailableBalance())
                .lockedBalance(entity.getLockedBalance())
                .status(AccountStatus.valueOf(entity.getStatus().name()))
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    private InvestmentAccountEntity toAccountEntity(InvestmentAccount domain) {
        return InvestmentAccountEntity.builder()
                .id(domain.getId())
                .userId(domain.getUserId())
                .totalBalance(domain.getTotalBalance())
                .availableBalance(domain.getAvailableBalance())
                .lockedBalance(domain.getLockedBalance())
                .status(id.payu.investment.adapter.persistence.AccountStatus.valueOf(domain.getStatus().name()))
                .createdAt(domain.getCreatedAt())
                .updatedAt(domain.getUpdatedAt())
                .build();
    }

    private Deposit toDepositDomain(DepositEntity entity) {
        return Deposit.builder()
                .id(entity.getId())
                .accountId(entity.getAccountId())
                .amount(entity.getAmount())
                .tenure(entity.getTenure())
                .interestRate(entity.getInterestRate())
                .maturityAmount(entity.getMaturityAmount())
                .startDate(entity.getStartDate())
                .maturityDate(entity.getMaturityDate())
                .status(DepositStatus.valueOf(entity.getStatus().name()))
                .currency(entity.getCurrency())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    private DepositEntity toDepositEntity(Deposit domain) {
        return DepositEntity.builder()
                .id(domain.getId())
                .accountId(domain.getAccountId())
                .amount(domain.getAmount())
                .tenure(domain.getTenure())
                .interestRate(domain.getInterestRate())
                .maturityAmount(domain.getMaturityAmount())
                .startDate(domain.getStartDate())
                .maturityDate(domain.getMaturityDate())
                .status(id.payu.investment.adapter.persistence.DepositStatus.valueOf(domain.getStatus().name()))
                .currency(domain.getCurrency())
                .createdAt(domain.getCreatedAt())
                .updatedAt(domain.getUpdatedAt())
                .build();
    }

    private MutualFund toMutualFundDomain(MutualFundEntity entity) {
        return MutualFund.builder()
                .id(entity.getId())
                .code(entity.getCode())
                .name(entity.getName())
                .type(FundType.valueOf(entity.getType().name()))
                .navPerUnit(entity.getNavPerUnit())
                .minimumInvestment(entity.getMinimumInvestment())
                .managementFee(entity.getManagementFee())
                .redemptionFee(entity.getRedemptionFee())
                .status(FundStatus.valueOf(entity.getStatus().name()))
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    private MutualFundEntity toMutualFundEntity(MutualFund domain) {
        return MutualFundEntity.builder()
                .id(domain.getId())
                .code(domain.getCode())
                .name(domain.getName())
                .type(id.payu.investment.adapter.persistence.FundType.valueOf(domain.getType().name()))
                .navPerUnit(domain.getNavPerUnit())
                .minimumInvestment(domain.getMinimumInvestment())
                .managementFee(domain.getManagementFee())
                .redemptionFee(domain.getRedemptionFee())
                .status(id.payu.investment.adapter.persistence.FundStatus.valueOf(domain.getStatus().name()))
                .createdAt(domain.getCreatedAt())
                .updatedAt(domain.getUpdatedAt())
                .build();
    }

    private Gold toGoldDomain(GoldEntity entity) {
        return Gold.builder()
                .id(entity.getId())
                .userId(entity.getUserId())
                .amount(entity.getAmount())
                .averageBuyPrice(entity.getAverageBuyPrice())
                .currentPrice(entity.getCurrentPrice())
                .currentValue(entity.getCurrentValue())
                .unrealizedProfitLoss(entity.getUnrealizedProfitLoss())
                .lastPriceUpdate(entity.getLastPriceUpdate())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .version(entity.getVersion())
                .build();
    }

    private GoldEntity toGoldEntity(Gold domain) {
        return GoldEntity.builder()
                .id(domain.getId())
                .userId(domain.getUserId())
                .amount(domain.getAmount())
                .averageBuyPrice(domain.getAverageBuyPrice())
                .currentPrice(domain.getCurrentPrice())
                .currentValue(domain.getCurrentValue())
                .unrealizedProfitLoss(domain.getUnrealizedProfitLoss())
                .lastPriceUpdate(domain.getLastPriceUpdate())
                .createdAt(domain.getCreatedAt())
                .updatedAt(domain.getUpdatedAt())
                .version(domain.getVersion())
                .build();
    }

    private InvestmentTransaction toTransactionDomain(InvestmentTransactionEntity entity) {
        return InvestmentTransaction.builder()
                .id(entity.getId())
                .accountId(entity.getAccountId())
                .type(TransactionType.valueOf(entity.getType().name()))
                .investmentType(InvestmentType.valueOf(entity.getInvestmentType().name()))
                .investmentId(entity.getInvestmentId())
                .amount(entity.getAmount())
                .price(entity.getPrice())
                .units(entity.getUnits())
                .fee(entity.getFee())
                .currency(entity.getCurrency())
                .status(TransactionStatus.valueOf(entity.getStatus().name()))
                .referenceNumber(entity.getReferenceNumber())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    private InvestmentTransactionEntity toTransactionEntity(InvestmentTransaction domain) {
        return InvestmentTransactionEntity.builder()
                .id(domain.getId())
                .accountId(domain.getAccountId())
                .type(id.payu.investment.adapter.persistence.TransactionType.valueOf(domain.getType().name()))
                .investmentType(id.payu.investment.adapter.persistence.InvestmentType.valueOf(domain.getInvestmentType().name()))
                .investmentId(domain.getInvestmentId())
                .amount(domain.getAmount())
                .price(domain.getPrice())
                .units(domain.getUnits())
                .fee(domain.getFee())
                .currency(domain.getCurrency())
                .status(id.payu.investment.adapter.persistence.TransactionStatus.valueOf(domain.getStatus().name()))
                .referenceNumber(domain.getReferenceNumber())
                .createdAt(domain.getCreatedAt())
                .updatedAt(domain.getUpdatedAt())
                .build();
    }

    private InvestmentOperationEntity toOperationEntity(InvestmentOperation domain) {
        return InvestmentOperationEntity.builder()
                .id(domain.getId())
                .idempotencyKey(domain.getIdempotencyKey())
                .accountId(domain.getAccountId())
                .userId(domain.getUserId())
                .operationType(domain.getOperationType())
                .productCode(domain.getProductCode())
                .tenure(domain.getTenure())
                .amount(domain.getAmount())
                .price(domain.getPrice())
                .currency(domain.getCurrency())
                .status(domain.getStatus())
                .targetId(domain.getTargetId())
                .debitReference(domain.getDebitReference())
                .compensationReference(domain.getCompensationReference())
                .failureReason(domain.getFailureReason())
                .retryCount(domain.getRetryCount())
                .nextAttemptAt(domain.getNextAttemptAt())
                .createdAt(domain.getCreatedAt())
                .updatedAt(domain.getUpdatedAt())
                .version(domain.getVersion())
                .build();
    }

    private InvestmentOperation toOperationDomain(InvestmentOperationEntity entity) {
        return InvestmentOperation.builder()
                .id(entity.getId())
                .idempotencyKey(entity.getIdempotencyKey())
                .accountId(entity.getAccountId())
                .userId(entity.getUserId())
                .operationType(entity.getOperationType())
                .productCode(entity.getProductCode())
                .tenure(entity.getTenure())
                .amount(entity.getAmount())
                .price(entity.getPrice())
                .currency(entity.getCurrency())
                .status(entity.getStatus())
                .targetId(entity.getTargetId())
                .debitReference(entity.getDebitReference())
                .compensationReference(entity.getCompensationReference())
                .failureReason(entity.getFailureReason())
                .retryCount(entity.getRetryCount())
                .nextAttemptAt(entity.getNextAttemptAt())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .version(entity.getVersion())
                .build();
    }
}
