package id.payu.wallet.adapter.messaging;

import id.payu.wallet.adapter.persistence.entity.RefundReversalExecutionEntity;
import id.payu.wallet.adapter.persistence.repository.RefundReversalExecutionRepository;
import id.payu.wallet.domain.model.RefundReversalStatus;
import id.payu.security.multitenancy.TenantContext;
import id.payu.wallet.domain.port.in.WalletUseCase;
import id.payu.wallet.domain.port.out.WalletPersistencePort;
import id.payu.wallet.interfaces.dto.RefundRequestedEvent;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;

@Slf4j
@Component
public class RefundReversalExecutor {

    // Permanent disposition (wallets can never share one tenant scope):
    // reconcile() must not re-claim these rows every sweep.
    static final String CROSS_TENANT_MESSAGE =
            "Sender and recipient wallets belong to different tenants";

    private final RefundReversalExecutionRepository executionRepository;
    private final WalletUseCase walletUseCase;
    private final RefundEventSignatureVerifier signatureVerifier;
    private final WalletPersistencePort walletPersistencePort;
    private final TransactionTemplate txTemplate;

    public RefundReversalExecutor(RefundReversalExecutionRepository executionRepository,
                                  WalletUseCase walletUseCase,
                                  RefundEventSignatureVerifier signatureVerifier,
                                  WalletPersistencePort walletPersistencePort,
                                  PlatformTransactionManager transactionManager) {
        this.executionRepository = executionRepository;
        this.walletUseCase = walletUseCase;
        this.signatureVerifier = signatureVerifier;
        this.walletPersistencePort = walletPersistencePort;
        this.txTemplate = new TransactionTemplate(transactionManager);
    }

    public void execute(RefundRequestedEvent event) {
        // Claim first (non-RLS table): preserves audit rows for invalid /
        // forged events and the COMPLETED short-circuit.
        RefundReversalExecutionEntity execution = claim(event);
        if (execution.getStatus() == RefundReversalStatus.COMPLETED) {
            return;
        }
        if (!valid(event)) {
            markReconciliationRequired(execution, "Refund event lacks valid sender, recipient, amount, or currency");
            return;
        }
        if (!signatureVerifier.isAuthentic(event)) {
            markReconciliationRequired(execution, "Refund event signature mismatch or signing not configured");
            return;
        }

        Derivation derivation = deriveTenant(event);
        if (derivation.mismatch()) {
            markReconciliationRequired(execution, CROSS_TENANT_MESSAGE);
            return;
        }

        String previous = TenantContext.getTenantId();
        boolean previousExplicit = TenantContext.isExplicitlySet();
        TenantContext.setTenantId(derivation.tenantId());
        try {
            try {
                txTemplate.executeWithoutResult(status -> {
                    walletUseCase.reverseTransfer(
                            event.senderAccountId(), event.recipientAccountId(), event.amount(),
                            event.currency(), event.refundId(), event.reason());
                    RefundReversalExecutionEntity current = executionRepository.findByRefundId(event.refundId())
                            .orElse(execution);
                    current.setStatus(RefundReversalStatus.COMPLETED);
                    current.setLastError(null);
                    current.setCompletedAt(java.time.LocalDateTime.now());
                    executionRepository.saveAndFlush(current);
                });
            } catch (RuntimeException exception) {
                txTemplate.executeWithoutResult(status -> executionRepository.findByRefundId(event.refundId())
                        .ifPresent(current -> markReconciliationRequired(current, exception.getMessage())));
                throw exception;
            }
        } finally {
            restoreTenant(previous, previousExplicit);
        }
    }

    /**
     * Tenant for the reversal, derived at entity level under SYSTEM scope
     * (domain Wallet carries no tenantId). Cross-tenant pairs are a
     * permanent disposition (both wallets lock under one GUC in
     * reverseTransfer); both-wallets-absent falls through to 'default'
     * so the current WalletNotFound -> mark + rethrow provisioning-race
     * semantics are preserved.
     */
    private Derivation deriveTenant(RefundRequestedEvent event) {
        String previous = TenantContext.getTenantId();
        boolean previousExplicit = TenantContext.isExplicitlySet();
        TenantContext.setTenantId("SYSTEM");
        try {
            java.util.Optional<String> senderTenant = walletPersistencePort.findTenantIdByAccountId(event.senderAccountId());
            java.util.Optional<String> recipientTenant = walletPersistencePort.findTenantIdByAccountId(event.recipientAccountId());
            if (senderTenant.isPresent() && recipientTenant.isPresent()) {
                return senderTenant.get().equals(recipientTenant.get())
                        ? Derivation.of(senderTenant.get())
                        : Derivation.MISMATCH;
            }
            return Derivation.of(senderTenant.or(() -> recipientTenant).orElse(TenantContext.DEFAULT_TENANT_ID));
        } finally {
            restoreTenant(previous, previousExplicit);
        }
    }

    private record Derivation(String tenantId, boolean mismatch) {
        static final Derivation MISMATCH = new Derivation(null, true);

        static Derivation of(String tenantId) {
            return new Derivation(tenantId, false);
        }
    }

    private static void restoreTenant(String previous, boolean previousExplicit) {
        if (previousExplicit) {
            TenantContext.setTenantId(previous);
        } else {
            TenantContext.clear();
        }
    }

    @Scheduled(fixedDelayString = "${payu.refund-reversal.reconcile-delay:60000}")
    @SchedulerLock(name = "RefundReversalExecutor_reconcile", lockAtMostFor = "PT30S")
    public void reconcile() {
        String previous = TenantContext.getTenantId();
        boolean previousExplicit = TenantContext.isExplicitlySet();
        TenantContext.setTenantId("SYSTEM");
        List<RefundRequestedEvent> pending;
        try {
            pending = txTemplate.execute(status -> executionRepository.findByStatusIn(List.of(
                            RefundReversalStatus.PROCESSING,
                            RefundReversalStatus.RECONCILIATION_REQUIRED))
                    .stream()
                    .filter(e -> !CROSS_TENANT_MESSAGE.equals(e.getLastError()))
                    .map(e -> new RefundRequestedEvent(
                            e.getRefundId(), e.getTransactionId(), e.getAmount(), e.getCurrency(), e.getReason(),
                            e.getSenderAccountId(), e.getRecipientAccountId(), e.getSignature()))
                    .toList());
        } finally {
            restoreTenant(previous, previousExplicit);
        }
        for (RefundRequestedEvent event : pending) {
            try {
                execute(event);
            } catch (Exception e) {
                log.error("Refund reconciliation still pending: refundId={}", event.refundId(), e);
            }
        }
    }

    private RefundReversalExecutionEntity claim(RefundRequestedEvent event) {
        RefundReversalExecutionEntity execution = executionRepository.findByRefundId(event.refundId())
                .orElseGet(() -> newExecution(event));
        if (execution.getStatus() != RefundReversalStatus.COMPLETED) {
            execution.setStatus(RefundReversalStatus.PROCESSING);
            execution.setAttempts(execution.getAttempts() + 1);
            executionRepository.saveAndFlush(execution);
        }
        return execution;
    }

    private RefundReversalExecutionEntity newExecution(RefundRequestedEvent event) {
        RefundReversalExecutionEntity execution = new RefundReversalExecutionEntity();
        execution.setRefundId(event.refundId());
        execution.setTransactionId(event.transactionId());
        execution.setSenderAccountId(event.senderAccountId());
        execution.setRecipientAccountId(event.recipientAccountId());
        execution.setAmount(event.amount());
        execution.setCurrency(event.currency());
        execution.setReason(event.reason());
        execution.setSignature(event.signature());
        execution.setAttempts(0);
        return execution;
    }

    private boolean valid(RefundRequestedEvent event) {
        return event.refundId() != null && event.transactionId() != null
                && event.senderAccountId() != null && !event.senderAccountId().isBlank()
                && event.recipientAccountId() != null && !event.recipientAccountId().isBlank()
                && event.amount() != null && event.amount().signum() > 0
                && event.currency() != null && !event.currency().isBlank();
    }

    private void markReconciliationRequired(RefundReversalExecutionEntity execution, String message) {
        execution.setStatus(RefundReversalStatus.RECONCILIATION_REQUIRED);
        execution.setLastError(message == null || message.isBlank() ? "Refund reversal failed" : message);
        executionRepository.saveAndFlush(execution);
        log.error("Refund reversal requires reconciliation: refundId={}, reason={}",
                execution.getRefundId(), execution.getLastError());
    }
}
