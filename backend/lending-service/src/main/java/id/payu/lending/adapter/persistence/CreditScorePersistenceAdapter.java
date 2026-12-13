package id.payu.lending.adapter.persistence;

import id.payu.lending.domain.model.CreditScore;
import id.payu.lending.domain.port.out.CreditScorePersistencePort;
import id.payu.lending.entity.CreditScoreEntity;
import id.payu.lending.repository.CreditScoreRepository;
import lombok.RequiredArgsConstructor;

import java.util.Optional;
import java.util.UUID;

@org.springframework.stereotype.Component
public class CreditScorePersistenceAdapter implements CreditScorePersistencePort {

    private final CreditScoreRepository creditScoreRepository;

    public CreditScorePersistenceAdapter(CreditScoreRepository creditScoreRepository) {
        this.creditScoreRepository = creditScoreRepository;
    }

    @Override
    public CreditScore save(CreditScore creditScore) {
        CreditScoreEntity entity = toEntity(creditScore);
        CreditScoreEntity saved = creditScoreRepository.save(entity);
        return toDomain(saved);
    }

    // RLS-DECLARED-QUERY-TX-001: declared derived query without a tx runs
    // autocommit, TenantDataSource skips GUC binding, FORCE RLS empties the
    // result. Adapter-level readOnly tx (same shape as the pre-approval fix)
    // covers both service callers without wrapping checkPreApproval's
    // remote-call flow in a read-write transaction.
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public Optional<CreditScore> findByUserId(UUID userId) {
        return creditScoreRepository.findByUserId(userId).map(this::toDomain);
    }

    private CreditScore toDomain(CreditScoreEntity entity) {
        CreditScore creditScore = new CreditScore();
        creditScore.setId(entity.getId());
        creditScore.setUserId(entity.getUserId());
        creditScore.setScore(entity.getScore());
        creditScore.setRiskCategory(entity.getRiskCategory());
        creditScore.setLastCalculatedAt(entity.getLastCalculatedAt());
        creditScore.setCreatedAt(entity.getCreatedAt());
        creditScore.setUpdatedAt(entity.getUpdatedAt());
        return creditScore;
    }

    private CreditScoreEntity toEntity(CreditScore creditScore) {
        // Reload the existing managed entity when the ID is set to preserve
        // version + tenantId (avoids detached-merge crashes on re-calculation)
        CreditScoreEntity entity = creditScore.getId() == null
                ? new CreditScoreEntity()
                : creditScoreRepository.findById(creditScore.getId())
                        .orElseThrow(() -> new IllegalStateException(
                                "CreditScore not found: " + creditScore.getId()));
        entity.setUserId(creditScore.getUserId());
        entity.setScore(creditScore.getScore());
        entity.setRiskCategory(creditScore.getRiskCategory());
        entity.setLastCalculatedAt(creditScore.getLastCalculatedAt());
        entity.setCreatedAt(creditScore.getCreatedAt());
        entity.setUpdatedAt(creditScore.getUpdatedAt());
        return entity;
    }
}
