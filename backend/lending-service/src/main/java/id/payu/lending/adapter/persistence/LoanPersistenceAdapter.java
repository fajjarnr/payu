package id.payu.lending.adapter.persistence;

import id.payu.lending.domain.model.Loan;
import id.payu.lending.domain.port.out.LoanPersistencePort;
import id.payu.lending.entity.LoanEntity;
import id.payu.lending.repository.LoanRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@org.springframework.stereotype.Component
public class LoanPersistenceAdapter implements LoanPersistencePort {

    private final LoanRepository loanRepository;

    public LoanPersistenceAdapter(LoanRepository loanRepository) {
        this.loanRepository = loanRepository;
    }

    @Override
    @Transactional
    public Loan save(Loan loan) {
        LoanEntity entity = toEntity(loan);
        LoanEntity saved = loanRepository.save(entity);
        return toDomain(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Loan> findById(UUID id) {
        return loanRepository.findById(id).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Loan> findByExternalId(String externalId) {
        return loanRepository.findByExternalId(externalId).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Loan> findByUserId(UUID userId) {
        return loanRepository.findByUserId(userId).stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    @Transactional
    public void delete(Loan loan) {
        loanRepository.deleteById(loan.getId());
    }

    private Loan toDomain(LoanEntity entity) {
        Loan loan = new Loan();
        loan.setId(entity.getId());
        loan.setExternalId(entity.getExternalId());
        loan.setUserId(entity.getUserId());
        loan.setAccountId(entity.getAccountId());
        loan.setType(entity.getType());
        loan.setPrincipalAmount(entity.getPrincipalAmount());
        loan.setInterestRate(entity.getInterestRate());
        loan.setTenureMonths(entity.getTenureMonths());
        loan.setMonthlyInstallment(entity.getMonthlyInstallment());
        loan.setOutstandingBalance(entity.getOutstandingBalance());
        loan.setStatus(entity.getStatus());
        loan.setPurpose(entity.getPurpose());
        loan.setDisbursementDate(entity.getDisbursementDate());
        loan.setMaturityDate(entity.getMaturityDate());
        loan.setCreatedAt(entity.getCreatedAt());
        loan.setUpdatedAt(entity.getUpdatedAt());
        return loan;
    }

    private LoanEntity toEntity(Loan loan) {
        LoanEntity entity = loan.getId() == null
                ? new LoanEntity()
                : loanRepository.findById(loan.getId())
                        .orElseThrow(() -> new IllegalStateException("Loan not found: " + loan.getId()));
        entity.setExternalId(loan.getExternalId());
        entity.setUserId(loan.getUserId());
        // Preserve-on-save (snapshot): a stale domain copy without the
        // snapshot must never null the persisted account_id.
        if (loan.getAccountId() != null) {
            entity.setAccountId(loan.getAccountId());
        }
        entity.setType(loan.getType());
        entity.setPrincipalAmount(loan.getPrincipalAmount());
        entity.setInterestRate(loan.getInterestRate());
        entity.setTenureMonths(loan.getTenureMonths());
        entity.setMonthlyInstallment(loan.getMonthlyInstallment());
        entity.setOutstandingBalance(loan.getOutstandingBalance());
        entity.setStatus(loan.getStatus());
        entity.setPurpose(loan.getPurpose());
        entity.setDisbursementDate(loan.getDisbursementDate());
        entity.setMaturityDate(loan.getMaturityDate());
        entity.setCreatedAt(loan.getCreatedAt());
        entity.setUpdatedAt(loan.getUpdatedAt());
        return entity;
    }
}
