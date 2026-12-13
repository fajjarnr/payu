package id.payu.transaction.application.scheduler;

import id.payu.security.multitenancy.TenantContext;
import id.payu.transaction.adapter.persistence.entity.ScheduledTransferEntity;
import id.payu.transaction.domain.port.out.ScheduledTransferPersistencePort;
import id.payu.transaction.application.service.ScheduledTransferService;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Scheduler for processing due scheduled transfers (recurring + one-time).
 *
 * <p>ITER-53: Replaced manual Redis-based lock with {@code @SchedulerLock}
 * (ShedLock distributed lock on the DB). Other replicas skip execution
 * while one replica holds the lock. Lock auto-released after the method
 * completes or after {@code lockAtMostFor} elapses.</p>
 */
@Component
public class ScheduledTransferScheduler {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ScheduledTransferScheduler.class);

    private final ScheduledTransferPersistencePort persistencePort;
    private final ScheduledTransferService scheduledTransferService;
    private final java.time.Clock clock;

    public ScheduledTransferScheduler(ScheduledTransferPersistencePort persistencePort,
                                      ScheduledTransferService scheduledTransferService,
                                      java.time.Clock clock) {
        this.persistencePort = persistencePort;
        this.scheduledTransferService = scheduledTransferService;
        this.clock = clock;
    }

    @SchedulerLock(name = "ScheduledTransferScheduler_processDueScheduledTransfers",
            lockAtLeastFor = "PT1S", lockAtMostFor = "PT55S")
    @Scheduled(fixedRate = 60000)
    public void processDueScheduledTransfers() {
        Instant now = Instant.now(clock);
        // RLS-DECLARED-QUERY-TX-001: scheduler thread has no request tenant;
        // SYSTEM-scoped sweep read sees every tenant's due rows, then each
        // row is processed under its owning tenant (processDue is
        // @Transactional; TenantEntityListener validates entity tenant
        // against an explicitly-set context).
        String previous = TenantContext.getTenantId();
        boolean previousExplicit = TenantContext.isExplicitlySet();
        TenantContext.setTenantId("SYSTEM");
        List<ScheduledTransferEntity> dueTransfers;
        try {
            dueTransfers = persistencePort.findDueScheduledTransfers(now);
        } finally {
            restoreTenant(previous, previousExplicit);
        }

        if (dueTransfers.isEmpty()) {
            return;
        }

        log.info("Processing due scheduled transfers, count: {}", dueTransfers.size());

        for (ScheduledTransferEntity transfer : dueTransfers) {
            TenantContext.setTenantId(transfer.getTenantId());
            try {
                scheduledTransferService.processDueScheduledTransfer(transfer);
            } catch (Exception e) {
                log.error("Failed to process scheduled transfer, id: {}, error: {}",
                        transfer.getId(), e.getMessage());
            } finally {
                restoreTenant(previous, previousExplicit);
            }
        }

        log.info("Completed processing due scheduled transfers, count: {}", dueTransfers.size());
    }

    private static void restoreTenant(String previous, boolean previousExplicit) {
        if (previousExplicit) {
            TenantContext.setTenantId(previous);
        } else {
            TenantContext.clear();
        }
    }
}
