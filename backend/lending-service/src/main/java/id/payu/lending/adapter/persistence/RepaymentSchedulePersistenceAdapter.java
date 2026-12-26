package id.payu.lending.adapter.persistence;

import id.payu.lending.domain.model.RepaymentSchedule;
import id.payu.lending.domain.port.out.RepaymentSchedulePersistencePort;
import id.payu.lending.entity.RepaymentScheduleEntity;
import id.payu.lending.repository.RepaymentScheduleRepository;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
public class RepaymentSchedulePersistenceAdapter implements RepaymentSchedulePersistencePort {

    private final RepaymentScheduleRepository repository;

    public RepaymentSchedulePersistenceAdapter(RepaymentScheduleRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public RepaymentSchedule save(RepaymentSchedule repaymentSchedule) {
        RepaymentScheduleEntity entity = toEntity(repaymentSchedule);
        RepaymentScheduleEntity savedEntity = repository.save(entity);
        return toDomain(savedEntity);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RepaymentSchedule> findById(UUID id) {
        return repository.findById(id).map(this::toDomain);
    }

    @Override
    @Transactional
    public Optional<RepaymentSchedule> findByIdForUpdate(UUID id) {
        return repository.findByIdForUpdate(id).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RepaymentSchedule> findByLoanId(UUID loanId) {
        return repository.findByLoanId(loanId).stream()
                .map(this::toDomain)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void deleteByLoanId(UUID loanId) {
        List<RepaymentScheduleEntity> entities = repository.findByLoanId(loanId);
        repository.deleteAll(entities);
    }

    private RepaymentScheduleEntity toEntity(RepaymentSchedule domain) {
        RepaymentScheduleEntity entity = domain.getId() == null
                ? new RepaymentScheduleEntity()
                : repository.findById(domain.getId())
                        .orElseThrow(() -> new IllegalStateException("Repayment schedule not found: " + domain.getId()));
        entity.setLoanId(domain.getLoanId());
        entity.setInstallmentNumber(domain.getInstallmentNumber());
        entity.setInstallmentAmount(domain.getInstallmentAmount());
        entity.setPrincipalAmount(domain.getPrincipalAmount());
        entity.setInterestAmount(domain.getInterestAmount());
        entity.setOutstandingPrincipal(domain.getOutstandingPrincipal());
        entity.setDueDate(domain.getDueDate());
        entity.setStatus(domain.getStatus());
        entity.setPaidDate(domain.getPaidDate());
        entity.setPaidAmount(domain.getPaidAmount());
        entity.setCreatedAt(domain.getCreatedAt());
        entity.setUpdatedAt(LocalDateTime.now());
        return entity;
    }

    private RepaymentSchedule toDomain(RepaymentScheduleEntity entity) {
        RepaymentSchedule domain = new RepaymentSchedule();
        domain.setId(entity.getId());
        domain.setLoanId(entity.getLoanId());
        domain.setInstallmentNumber(entity.getInstallmentNumber());
        domain.setInstallmentAmount(entity.getInstallmentAmount());
        domain.setPrincipalAmount(entity.getPrincipalAmount());
        domain.setInterestAmount(entity.getInterestAmount());
        domain.setOutstandingPrincipal(entity.getOutstandingPrincipal());
        domain.setDueDate(entity.getDueDate());
        domain.setStatus(entity.getStatus());
        domain.setPaidDate(entity.getPaidDate());
        domain.setPaidAmount(entity.getPaidAmount());
        domain.setCreatedAt(entity.getCreatedAt());
        domain.setUpdatedAt(entity.getUpdatedAt());
        return domain;
    }
}
