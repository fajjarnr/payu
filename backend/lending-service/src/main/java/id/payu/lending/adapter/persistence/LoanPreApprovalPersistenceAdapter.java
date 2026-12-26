package id.payu.lending.adapter.persistence;

import id.payu.lending.domain.model.LoanPreApproval;
import id.payu.lending.domain.port.out.LoanPreApprovalPersistencePort;
import id.payu.lending.entity.LoanPreApprovalEntity;
import id.payu.lending.repository.LoanPreApprovalRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

@Component
public class LoanPreApprovalPersistenceAdapter implements LoanPreApprovalPersistencePort {

    private static final Logger log = LoggerFactory.getLogger(LoanPreApprovalPersistenceAdapter.class);

    private final LoanPreApprovalRepository loanPreApprovalRepository;

    public LoanPreApprovalPersistenceAdapter(LoanPreApprovalRepository loanPreApprovalRepository) {
        this.loanPreApprovalRepository = loanPreApprovalRepository;
    }

    @Override
    @Transactional
    public LoanPreApproval save(LoanPreApproval preApproval) {
        log.info("Saving loan pre-approval for user: {}", preApproval.getUserId());

        LoanPreApprovalEntity entity = mapToEntity(preApproval);
        LoanPreApprovalEntity savedEntity = loanPreApprovalRepository.save(entity);

        return mapToDomain(savedEntity);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LoanPreApproval> findById(UUID id) {
        log.info("Finding loan pre-approval by ID: {}", id);
        return loanPreApprovalRepository.findById(id)
                .map(this::mapToDomain);
    }

    // LENDING-ACTIVE-PREAPPROVAL-EMPTY-001: the declared @Query repository
    // method runs in autocommit without a Spring transaction, so
    // TenantDataSource skips its SET LOCAL app.tenant_id binding and
    // FORCE RLS hides every row. readOnly tx makes the binding happen.
    @Override
    @Transactional(readOnly = true)
    public Optional<LoanPreApproval> findActiveByUserId(UUID userId) {
        log.info("Finding active loan pre-approval for user: {}", userId);
        return loanPreApprovalRepository.findActiveByUserId(userId, LocalDate.now())
                .map(this::mapToDomain);
    }

    @Override
    @Transactional
    public void deleteById(UUID id) {
        log.info("Deleting loan pre-approval by ID: {}", id);
        loanPreApprovalRepository.deleteById(id);
    }

    private LoanPreApprovalEntity mapToEntity(LoanPreApproval preApproval) {
        return LoanPreApprovalEntity.builder()
                .id(preApproval.getId())
                .userId(preApproval.getUserId())
                .loanType(preApproval.getLoanType())
                .requestedAmount(preApproval.getRequestedAmount())
                .maxApprovedAmount(preApproval.getMaxApprovedAmount())
                .minInterestRate(preApproval.getMinInterestRate())
                .maxTenureMonths(preApproval.getMaxTenureMonths())
                .estimatedMonthlyPayment(preApproval.getEstimatedMonthlyPayment())
                .status(preApproval.getStatus())
                .creditScore(preApproval.getCreditScore())
                .riskCategory(preApproval.getRiskCategory())
                .reason(preApproval.getReason())
                .validUntil(preApproval.getValidUntil())
                .createdAt(preApproval.getCreatedAt())
                .updatedAt(preApproval.getUpdatedAt())
                .build();
    }

    private LoanPreApproval mapToDomain(LoanPreApprovalEntity entity) {
        LoanPreApproval preApproval = new LoanPreApproval();
        preApproval.setId(entity.getId());
        preApproval.setUserId(entity.getUserId());
        preApproval.setLoanType(entity.getLoanType());
        preApproval.setRequestedAmount(entity.getRequestedAmount());
        preApproval.setMaxApprovedAmount(entity.getMaxApprovedAmount());
        preApproval.setMinInterestRate(entity.getMinInterestRate());
        preApproval.setMaxTenureMonths(entity.getMaxTenureMonths());
        preApproval.setEstimatedMonthlyPayment(entity.getEstimatedMonthlyPayment());
        preApproval.setStatus(entity.getStatus());
        preApproval.setCreditScore(entity.getCreditScore());
        preApproval.setRiskCategory(entity.getRiskCategory());
        preApproval.setReason(entity.getReason());
        preApproval.setValidUntil(entity.getValidUntil());
        preApproval.setCreatedAt(entity.getCreatedAt());
        preApproval.setUpdatedAt(entity.getUpdatedAt());
        return preApproval;
    }
}
