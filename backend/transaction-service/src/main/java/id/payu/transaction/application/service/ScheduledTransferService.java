package id.payu.transaction.application.service;

import id.payu.transaction.application.cqrs.command.InitiateTransferCommand;
import id.payu.transaction.application.cqrs.command.InitiateTransferCommandResult;
import id.payu.transaction.adapter.persistence.entity.ScheduledTransferEntity;
import id.payu.transaction.domain.port.in.ScheduledTransferUseCase;
import id.payu.transaction.domain.port.in.TransactionUseCase;
import id.payu.transaction.domain.port.out.ScheduledTransferPersistencePort;
import id.payu.transaction.interfaces.dto.CreateScheduledTransferRequest;
import id.payu.transaction.interfaces.dto.InitiateTransferRequest;
import id.payu.transaction.interfaces.dto.ScheduledTransferResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import id.payu.transaction.domain.model.ScheduleType;
import id.payu.transaction.domain.model.ScheduledStatus;
import id.payu.transaction.interfaces.dto.TransactionType;

@Service
public class ScheduledTransferService implements ScheduledTransferUseCase {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ScheduledTransferService.class);



    private final ScheduledTransferPersistencePort persistencePort;
    private final TransactionUseCase transactionUseCase;
    private final java.time.Clock clock;

    public ScheduledTransferService(ScheduledTransferPersistencePort persistencePort,
                                    TransactionUseCase transactionUseCase,
                                    java.time.Clock clock) {
        this.persistencePort = persistencePort;
        this.transactionUseCase = transactionUseCase;
        this.clock = clock;
    }

    @Override
    @Transactional
    public ScheduledTransferResponse createScheduledTransfer(CreateScheduledTransferRequest request) {
        String referenceNumber = generateReferenceNumber();
        Instant nextExecutionDate = calculateNextExecutionDate(request.getScheduleType(), request.getStartDate(),
                request.getFrequencyDays(), request.getDayOfMonth());

        ScheduledTransferEntity scheduledTransfer = ScheduledTransferEntity.builder()
                .id(UUID.randomUUID())
                .referenceNumber(referenceNumber)
                .senderAccountId(request.getSenderAccountId())
                .recipientAccountNumber(request.getRecipientAccountNumber())
                .transferType(request.getTransferType())
                .amount(request.getAmount())
                .currency(request.getCurrency() != null ? request.getCurrency() : "IDR")
                .description(request.getDescription())
                .scheduleType(request.getScheduleType())
                .startDate(request.getStartDate())
                .endDate(request.getEndDate())
                .nextExecutionDate(nextExecutionDate)
                .frequencyDays(request.getFrequencyDays())
                .dayOfMonth(request.getDayOfMonth())
                .occurrenceCount(request.getOccurrenceCount())
                .executedCount(0)
                .status(ScheduledStatus.ACTIVE)
                .createdAt(Instant.now(clock))
                .updatedAt(Instant.now(clock))
                .build();

        // READY-072: Same fix as READY-063 — manual id + @GeneratedValue causes
        // Spring Data JPA to call merge() which fails for new rows with
        // StaleObjectStateException. Use persistNew() with direct
        // EntityManager.persist() to bypass the isNew() detection.
        scheduledTransfer = persistencePort.persistNew(scheduledTransfer);
        log.info("Scheduled transfer created, id: {}, reference: {}, nextExecution: {}",
                scheduledTransfer.getId(), referenceNumber, nextExecutionDate);

        return mapToResponse(scheduledTransfer);
    }

    @Override
    public ScheduledTransferResponse getScheduledTransfer(UUID id) {
        ScheduledTransferEntity scheduledTransfer = persistencePort.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Scheduled transfer not found"));
        return mapToResponse(scheduledTransfer);
    }

    @Override
    @Transactional
    public ScheduledTransferResponse updateScheduledTransfer(UUID id, CreateScheduledTransferRequest request) {
        ScheduledTransferEntity existing = persistencePort.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Scheduled transfer not found"));

        if (existing.getStatus() == ScheduledStatus.COMPLETED ||
            existing.getStatus() == ScheduledStatus.CANCELLED) {
            throw new IllegalStateException("Cannot update completed or cancelled scheduled transfer");
        }

        Instant nextExecutionDate = calculateNextExecutionDate(request.getScheduleType(), request.getStartDate(),
                request.getFrequencyDays(), request.getDayOfMonth());

        existing.setRecipientAccountNumber(request.getRecipientAccountNumber());
        existing.setTransferType(request.getTransferType());
        existing.setAmount(request.getAmount());
        existing.setDescription(request.getDescription());
        existing.setScheduleType(request.getScheduleType());
        existing.setStartDate(request.getStartDate());
        existing.setEndDate(request.getEndDate());
        existing.setNextExecutionDate(nextExecutionDate);
        existing.setFrequencyDays(request.getFrequencyDays());
        existing.setDayOfMonth(request.getDayOfMonth());
        existing.setOccurrenceCount(request.getOccurrenceCount());

        ScheduledTransferEntity updated = persistencePort.save(existing);
        log.info("Scheduled transfer updated, id: {}", updated.getId());

        return mapToResponse(updated);
    }

    @Override
    @Transactional
    public ScheduledTransferResponse cancelScheduledTransfer(UUID id) {
        ScheduledTransferEntity scheduledTransfer = persistencePort.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Scheduled transfer not found"));

        scheduledTransfer.setStatus(ScheduledStatus.CANCELLED);
        ScheduledTransferEntity saved = persistencePort.save(scheduledTransfer);

        log.info("Scheduled transfer cancelled, id: {}", id);
        return mapToResponse(saved);
    }

    @Override
    @Transactional
    public ScheduledTransferResponse pauseScheduledTransfer(UUID id) {
        ScheduledTransferEntity scheduledTransfer = persistencePort.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Scheduled transfer not found"));

        if (scheduledTransfer.getStatus() != ScheduledStatus.ACTIVE) {
            throw new IllegalStateException("Can only pause active scheduled transfers");
        }

        scheduledTransfer.setStatus(ScheduledStatus.PAUSED);
        ScheduledTransferEntity saved = persistencePort.save(scheduledTransfer);

        log.info("Scheduled transfer paused, id: {}", id);
        return mapToResponse(saved);
    }

    @Override
    @Transactional
    public ScheduledTransferResponse resumeScheduledTransfer(UUID id) {
        ScheduledTransferEntity scheduledTransfer = persistencePort.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Scheduled transfer not found"));

        if (scheduledTransfer.getStatus() != ScheduledStatus.PAUSED) {
            throw new IllegalStateException("Can only resume paused scheduled transfers");
        }

        scheduledTransfer.setStatus(ScheduledStatus.ACTIVE);
        ScheduledTransferEntity saved = persistencePort.save(scheduledTransfer);

        log.info("Scheduled transfer resumed, id: {}", id);
        return mapToResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScheduledTransferEntity> getAccountScheduledTransfers(UUID accountId) {
        return persistencePort.findBySenderAccountId(accountId);
    }

    @Transactional
    public void processDueScheduledTransfer(ScheduledTransferEntity scheduledTransfer) {
        if (!scheduledTransfer.isDueForExecution()) {
            return;
        }

        try {
            InitiateTransferRequest request = InitiateTransferRequest.builder()
                    .senderAccountId(scheduledTransfer.getSenderAccountId())
                    .recipientAccountNumber(scheduledTransfer.getRecipientAccountNumber())
                    .amount(scheduledTransfer.getAmount())
                    .currency(scheduledTransfer.getCurrency())
                    .description(scheduledTransfer.getDescription())
                    .type(id.payu.transaction.interfaces.dto.TransactionType.valueOf(scheduledTransfer.getTransferType().name()))
                    .idempotencyKey("SCH-" + scheduledTransfer.getId() + "-" + scheduledTransfer.getExecutedCount())
                    .build();

            InitiateTransferCommand command = InitiateTransferCommand.from(request, scheduledTransfer.getSenderAccountId().toString());
            InitiateTransferCommandResult response = transactionUseCase.initiateTransfer(command);

            scheduledTransfer.setExecutedCount(scheduledTransfer.getExecutedCount() + 1);
            scheduledTransfer.setLastTransactionId(response.transactionId());

            if (scheduledTransfer.isCompleted()) {
                scheduledTransfer.setStatus(ScheduledStatus.COMPLETED);
            } else {
                Instant nextExecution = calculateNextExecutionDate(
                        scheduledTransfer.getScheduleType(),
                        scheduledTransfer.getNextExecutionDate(),
                        scheduledTransfer.getFrequencyDays(),
                        scheduledTransfer.getDayOfMonth());
                scheduledTransfer.setNextExecutionDate(nextExecution);
            }

            persistencePort.save(scheduledTransfer);

            log.info("Scheduled transfer executed successfully, id: {}, transactionId: {}, executedCount: {}",
                    scheduledTransfer.getId(), response.transactionId(), scheduledTransfer.getExecutedCount());

        } catch (Exception e) {
            // BUG-BE-116: For recurring transfers, don't permanently FAIL on first error.
            // Keep ACTIVE and advance to next execution date so it retries next cycle.
            if (scheduledTransfer.getScheduleType() != ScheduleType.ONE_TIME) {
                scheduledTransfer.setFailureReason(e.getMessage());
                Instant nextExecution = calculateNextExecutionDate(
                        scheduledTransfer.getScheduleType(),
                        scheduledTransfer.getNextExecutionDate(),
                        scheduledTransfer.getFrequencyDays(),
                        scheduledTransfer.getDayOfMonth());
                scheduledTransfer.setNextExecutionDate(nextExecution);
                // Keep ACTIVE status — will retry on next scheduled cycle
                persistencePort.save(scheduledTransfer);
                log.warn("Recurring scheduled transfer execution failed (will retry next cycle), id: {}, error: {}",
                        scheduledTransfer.getId(), e.getMessage());
            } else {
                // ONE_TIME: set FAILED permanently since there's no next cycle
                scheduledTransfer.setStatus(ScheduledStatus.FAILED);
                scheduledTransfer.setFailureReason(e.getMessage());
                persistencePort.save(scheduledTransfer);
                log.error("One-time scheduled transfer execution failed, id: {}, error: {}",
                        scheduledTransfer.getId(), e.getMessage());
            }
        }
    }

    private String generateReferenceNumber() {
        return "SCH-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase();
    }

    private Instant calculateNextExecutionDate(ScheduleType scheduleType, Instant baseDate,
                                               Integer frequencyDays, Integer dayOfMonth) {
        return switch (scheduleType) {
            case ONE_TIME -> baseDate;
            case RECURRING_DAILY -> baseDate.plusSeconds(86400);
            case RECURRING_WEEKLY -> baseDate.plusSeconds(604800);
            case RECURRING_MONTHLY -> {
                if (dayOfMonth != null && dayOfMonth > 0 && dayOfMonth <= 31) {
                    yield baseDate.atZone(java.time.ZoneId.of("Asia/Jakarta"))
                            .withDayOfMonth(Math.min(dayOfMonth, baseDate.atZone(java.time.ZoneId.of("Asia/Jakarta"))
                                    .toLocalDate().lengthOfMonth()))
                            .plusMonths(1)
                            .toInstant();
                }
                yield baseDate.plusSeconds(2629800);
            }
            case RECURRING_CUSTOM -> frequencyDays != null
                    ? baseDate.plusSeconds(frequencyDays * 86400L)
                    : baseDate.plusSeconds(2629800);
        };
    }

    private ScheduledTransferResponse mapToResponse(ScheduledTransferEntity scheduledTransfer) {
        return ScheduledTransferResponse.builder()
                .id(scheduledTransfer.getId())
                .referenceNumber(scheduledTransfer.getReferenceNumber())
                .senderAccountId(scheduledTransfer.getSenderAccountId())
                .recipientAccountNumber(scheduledTransfer.getRecipientAccountNumber())
                .recipientAccountId(scheduledTransfer.getRecipientAccountId())
                .transferType(scheduledTransfer.getTransferType().name())
                .amount(scheduledTransfer.getAmount())
                .currency(scheduledTransfer.getCurrency())
                .description(scheduledTransfer.getDescription())
                .scheduleType(scheduledTransfer.getScheduleType().name())
                .startDate(scheduledTransfer.getStartDate())
                .endDate(scheduledTransfer.getEndDate())
                .nextExecutionDate(scheduledTransfer.getNextExecutionDate())
                .frequencyDays(scheduledTransfer.getFrequencyDays())
                .dayOfMonth(scheduledTransfer.getDayOfMonth())
                .occurrenceCount(scheduledTransfer.getOccurrenceCount())
                .executedCount(scheduledTransfer.getExecutedCount())
                .status(scheduledTransfer.getStatus().name())
                .failureReason(scheduledTransfer.getFailureReason())
                .lastTransactionId(scheduledTransfer.getLastTransactionId())
                .createdAt(scheduledTransfer.getCreatedAt())
                .updatedAt(scheduledTransfer.getUpdatedAt())
                .build();
    }
}
