package id.payu.transaction.application.scheduler;

import id.payu.security.multitenancy.TenantContext;
import id.payu.transaction.adapter.persistence.entity.TransactionEntity;
import id.payu.transaction.adapter.persistence.entity.VirtualAccountEntity;
import id.payu.transaction.domain.port.out.TransactionPersistencePort;
import id.payu.transaction.domain.port.out.VirtualAccountPersistencePort;
import id.payu.transaction.domain.port.out.WalletServicePort;
import id.payu.outbox.service.OutboxService;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import id.payu.transaction.domain.model.TransactionStatus;

/**
 * Scheduler to auto-cancel expired payments (VA, payment links, pending transactions).
 * Runs every 5 minutes to scan for pending payments that have passed their expiry time.
 *
 * Part of E-15 IMP-044: Payment Expiry & Auto-Cancel
 */
@Component
public class PaymentExpiryScheduler {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(PaymentExpiryScheduler.class);

    private final TransactionPersistencePort transactionPersistencePort;
    private final VirtualAccountPersistencePort virtualAccountPersistencePort;
    private final OutboxService outboxService;
    private final WalletServicePort walletServicePort;
    private final java.time.Clock clock;
    private final TransactionTemplate txTemplate;

    public PaymentExpiryScheduler(TransactionPersistencePort transactionPersistencePort,
                                   VirtualAccountPersistencePort virtualAccountPersistencePort,
                                   OutboxService outboxService,
                                   WalletServicePort walletServicePort,
                                   java.time.Clock clock,
                                   PlatformTransactionManager transactionManager) {
        this.transactionPersistencePort = transactionPersistencePort;
        this.virtualAccountPersistencePort = virtualAccountPersistencePort;
        this.outboxService = outboxService;
        this.walletServicePort = walletServicePort;
        this.clock = clock;
        this.txTemplate = new TransactionTemplate(transactionManager);
    }

    private static final String PAYMENT_EXPIRED_TOPIC = "payu.transaction.payment-expired.v1";

    /**
     * Expire pending transactions that have passed their expiresAt timestamp.
     * Releases reserved balance and publishes payment.expired Kafka event.
     * ITER-53: ShedLock prevents double-execution on multi-replica deployment.
     */
    @SchedulerLock(name = "PaymentExpiryScheduler_expirePendingTransactions", lockAtLeastFor = "PT1S", lockAtMostFor = "PT5M")
    @Scheduled(fixedRate = 300000) // every 5 minutes
    public void expirePendingTransactions() {
        // RLS tx-boundary redesign (Option B, billing precedent): the former
        // whole-method @Transactional bound tenant 'default', so partner
        // rows were invisible forever (and a SYSTEM span inside that tx is
        // unsafe: GUC binds once per connection, listener rejects entities
        // under explicit SYSTEM). Now: SYSTEM-scoped sweep read, then each
        // row cancelled in its own template tx under its owning tenant.
        // Wallet release and outbox publish inside the row tx behave as
        // before per row (both legs already catch internally); the row
        // save and its outbox event still commit atomically per row.
        String previous = TenantContext.getTenantId();
        boolean previousExplicit = TenantContext.isExplicitlySet();
        TenantContext.setTenantId("SYSTEM");
        List<TransactionEntity> expired;
        try {
            expired = transactionPersistencePort.findExpiredPendingTransactions(Instant.now(clock));
        } finally {
            restoreTenant(previous, previousExplicit);
        }
        int cancelled = 0;
        for (TransactionEntity tx : expired) {
            TenantContext.setTenantId(tx.getTenantId());
            try {
                txTemplate.executeWithoutResult(status -> {
                    tx.setStatus(TransactionStatus.CANCELLED);
                    tx.setFailureReason("Payment expired");
                    tx.setUpdatedAt(Instant.now(clock));

                    // Release reserved balance if any
                    releaseReservedBalance(tx);

                    // Publish Kafka event (joins this row's tx)
                    publishPaymentExpiredEvent(tx);

                    transactionPersistencePort.save(tx);
                });
                cancelled++;
            } catch (Exception e) {
                log.error("Failed to expire transaction {}: {}", tx.getId(), e.getMessage(), e);
            } finally {
                restoreTenant(previous, previousExplicit);
            }
        }
        if (cancelled > 0) {
            log.info("Auto-cancelled {} expired transactions", cancelled);
        }
    }

    private static void restoreTenant(String previous, boolean previousExplicit) {
        if (previousExplicit) {
            TenantContext.setTenantId(previous);
        } else {
            TenantContext.clear();
        }
    }

    /**
     * Expire pending Virtual Accounts that have passed their TTL.
     * Publishes payment.expired Kafka event.
     * ITER-53: ShedLock prevents double-execution.
     * IMP-2: PENDING → EXPIRED is a conditional UPDATE, so a VA a bank callback
     * paid concurrently is never overwritten to EXPIRED and its event is skipped.
     */
    @SchedulerLock(name = "PaymentExpiryScheduler_expireVirtualAccounts", lockAtLeastFor = "PT1S", lockAtMostFor = "PT5M")
    @Scheduled(fixedRate = 300000) // every 5 minutes
    public void expireVirtualAccounts() {
        String previous = TenantContext.getTenantId();
        boolean previousExplicit = TenantContext.isExplicitlySet();
        TenantContext.setTenantId("SYSTEM");
        List<VirtualAccountEntity> expired;
        try {
            expired = virtualAccountPersistencePort.findExpiredPendingVAs(Instant.now(clock));
        } finally {
            restoreTenant(previous, previousExplicit);
        }
        int transitioned = 0;
        for (VirtualAccountEntity va : expired) {
            TenantContext.setTenantId(va.getTenantId());
            try {
                boolean[] transitionedRow = {false};
                txTemplate.executeWithoutResult(status -> {
                    if (virtualAccountPersistencePort.markExpiredIfPending(va.getId()) > 0) {
                        transitionedRow[0] = true;
                        publishVaExpiredEvent(va);
                    }
                });
                if (transitionedRow[0]) {
                    transitioned++;
                }
            } catch (Exception e) {
                log.error("Failed to expire virtual account {}: {}", va.getId(), e.getMessage(), e);
            } finally {
                restoreTenant(previous, previousExplicit);
            }
        }
        if (transitioned > 0) {
            log.info("Auto-expired {} virtual accounts", transitioned);
        }
    }

    /**
     * Release reserved balance for expired transaction via the wallet port (gRPC).
     * GRPC-004: the previous raw RestTemplate call hit a non-existent endpoint
     * (`/wallets/{accountId}/release`) and was silently swallowed.
     */
    private void releaseReservedBalance(TransactionEntity tx) {
        try {
            if (tx.getSourceAccountId() != null && tx.getAmount() != null) {
                walletServicePort.releaseBalance(
                        tx.getSourceAccountId(),
                        tx.getId().toString(),
                        tx.getReservationId(),
                        tx.getAmountValue());
                log.info("Released reserved balance for transaction {}: amount={}",
                    tx.getId(), tx.getAmount());
            }
        } catch (Exception e) {
            log.error("Failed to release reserved balance for transaction {}", tx.getId(), e);
        }
    }

    /**
     * Publish payment.expired Kafka event.
     */
    private void publishPaymentExpiredEvent(TransactionEntity tx) {
        try {
            Map<String, Object> event = new HashMap<>();
            event.put("eventType", "payment.expired");
            event.put("transactionId", tx.getId().toString());
            event.put("referenceId", tx.getReferenceId());
            event.put("amount", tx.getAmount());
            event.put("currency", tx.getCurrency());
            event.put("sourceAccountId", tx.getSourceAccountId());
            event.put("expiredAt", Instant.now(clock).toString());
            event.put("reason", "Payment timeout");

            outboxService.createEvent(
                "Transaction",
                tx.getId().toString(),
                "PaymentExpired",
                event,
                null,
                PAYMENT_EXPIRED_TOPIC
            );

            log.info("Published payment.expired event for transaction {}", tx.getId());
        } catch (Exception e) {
            log.error("Failed to publish payment.expired event for transaction {}", tx.getId(), e);
        }
    }

    /**
     * Publish VA expired Kafka event.
     */
    private void publishVaExpiredEvent(VirtualAccountEntity va) {
        try {
            Map<String, Object> event = new HashMap<>();
            event.put("eventType", "va.expired");
            event.put("vaId", va.getId().toString());
            event.put("vaNumber", va.getVaNumber());
            event.put("amount", va.getAmount());
            event.put("currency", va.getCurrency());
            event.put("partnerId", va.getPartnerId());
            event.put("externalId", va.getExternalId());
            event.put("expiredAt", Instant.now(clock).toString());

            outboxService.createEvent(
                "VirtualAccount",
                va.getId().toString(),
                "VirtualAccountExpired",
                event,
                null,
                PAYMENT_EXPIRED_TOPIC
            );

            log.info("Published va.expired event for VA {}", va.getVaNumber());
        } catch (Exception e) {
            log.error("Failed to publish va.expired event for VA {}", va.getVaNumber(), e);
        }
    }
}
