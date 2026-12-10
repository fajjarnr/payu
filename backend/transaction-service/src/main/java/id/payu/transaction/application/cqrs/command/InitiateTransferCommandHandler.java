package id.payu.transaction.application.cqrs.command;

import id.payu.transaction.application.cqrs.CommandHandler;
import id.payu.api.common.exception.RateLimitExceededException;
import id.payu.transaction.application.service.AggregateResultService;
import id.payu.transaction.application.service.AuthorizationService;
import id.payu.transaction.application.service.InboxService;
import id.payu.transaction.application.service.VelocityGuard;
import id.payu.transaction.adapter.persistence.entity.TransactionEntity;
import id.payu.transaction.domain.port.out.*;
import id.payu.transaction.exception.TransactionDomainException.AmlHighRiskBlockedException;
import id.payu.transaction.exception.TransactionDomainException.IdempotencyPayloadMismatchException;
import id.payu.transaction.exception.TransactionDomainException.RiskEvaluationUnavailableException;
import id.payu.transaction.exception.TransactionDomainException.StepUpRequiredException;
import id.payu.transaction.exception.TransactionDomainException.StepUpVerificationFailedException;
import id.payu.transaction.interfaces.dto.BifastTransferRequest;
import id.payu.transaction.interfaces.dto.InitiateTransferRequest;
import id.payu.transaction.interfaces.dto.QrisPaymentRequest;
import id.payu.transaction.interfaces.dto.QrisPaymentResponse;
import id.payu.transaction.interfaces.dto.RgsTransferRequest;
import id.payu.transaction.interfaces.dto.ReserveBalanceResponse;
import id.payu.transaction.interfaces.dto.SknTransferRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.TreeMap;
import java.util.UUID;
import com.fasterxml.jackson.databind.ObjectMapper;
import id.payu.transaction.domain.model.TransactionStatus;
import id.payu.transaction.domain.model.TransactionType;

/**
 * Handler for the InitiateTransferCommand.
 * Implements the write side of CQRS for transfer initiation.
 */
@Component
public class InitiateTransferCommandHandler implements CommandHandler<InitiateTransferCommand, InitiateTransferCommandResult> {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(InitiateTransferCommandHandler.class);
    // GLOBAL-IMP-007: canonical payload hash — sorted JSON → SHA-256 → Base64
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();




    private final TransactionPersistencePort transactionPersistencePort;
    private final WalletServicePort walletServicePort;
    private final BifastServicePort bifastServicePort;
    private final SknServicePort sknServicePort;
    private final RgsServicePort rgsServicePort;
    private final TransactionEventPublisherPort eventPublisherPort;
    private final AccountServicePort accountServicePort;
    private final AuthorizationService authorizationService;
    private final VelocityGuard velocityGuard;
    private final RiskEvaluationPort riskEvaluationPort;
    private final StepUpVerificationPort stepUpVerificationPort;
    private final InboxService inboxService;
    private final AggregateResultService aggregateResultService;

    @org.springframework.beans.factory.annotation.Value("${payu.step-up.amount-threshold:10000000}")
    private BigDecimal stepUpAmountThreshold = new BigDecimal("10000000");
    public InitiateTransferCommandHandler(TransactionPersistencePort transactionPersistencePort,
                                          WalletServicePort walletServicePort,
                                          BifastServicePort bifastServicePort,
                                          SknServicePort sknServicePort,
                                          RgsServicePort rgsServicePort,
                                          TransactionEventPublisherPort eventPublisherPort,
                                          AccountServicePort accountServicePort,
                                          AuthorizationService authorizationService,
                                          VelocityGuard velocityGuard,
                                          RiskEvaluationPort riskEvaluationPort,
                                          StepUpVerificationPort stepUpVerificationPort,
                                          InboxService inboxService,
                                          AggregateResultService aggregateResultService) {
        this.transactionPersistencePort = transactionPersistencePort;
        this.walletServicePort = walletServicePort;
        this.bifastServicePort = bifastServicePort;
        this.sknServicePort = sknServicePort;
        this.rgsServicePort = rgsServicePort;
        this.eventPublisherPort = eventPublisherPort;
        this.accountServicePort = accountServicePort;
        this.authorizationService = authorizationService;
        this.velocityGuard = velocityGuard;
        this.riskEvaluationPort = riskEvaluationPort;
        this.stepUpVerificationPort = stepUpVerificationPort;
        this.inboxService = inboxService;
        this.aggregateResultService = aggregateResultService;
    }

    @Override
    @Transactional
    public InitiateTransferCommandResult handle(InitiateTransferCommand command) {
        log.info("Handling InitiateTransferCommand for sender: {}", command.senderAccountId());

        authorizationService.verifySenderAccountOwnership(command.senderAccountId(), command.userId());
        // GLOBAL-IMP-007: Idempotency payload fingerprint (Stripe/Adyen)
        // Cache layer (IdempotencyInterceptor) already does SHA-256 canonical JSON + 409,
        // DB layer ensures durability beyond 24h TTL / cache fail-closed.
        if (command.idempotencyKey() != null) {
            String currentHash = computeRequestHash(command);
            java.util.Optional<TransactionEntity> existingOpt = transactionPersistencePort.findByIdempotencyKey(command.idempotencyKey());
            if (existingOpt.isPresent()) {
                TransactionEntity existing = existingOpt.get();
                String storedHash = existing.getIdempotencyRequestHash();
                if (storedHash != null && !storedHash.equals(currentHash)) {
                    log.warn("Idempotency payload mismatch for key {}: storedHash={} currentHash={}",
                            command.idempotencyKey(), storedHash, currentHash);
                    throw new IdempotencyPayloadMismatchException(command.idempotencyKey());
                }
                log.info("Returning existing transaction for idempotency key: {}", command.idempotencyKey());
                return buildResult(existing);
            }
        }

        // ADR-0030 Step 1: fast-path Redis sliding-window velocity check (< 5ms) -> 429 on breach
        if (!velocityGuard.isAllowed(command.userId(), command.amount().getAmount())) {
            throw new RateLimitExceededException("AML_VELOCITY_LIMIT_EXCEEDED",
                    "AML_VELOCITY: Transfer frequency or daily accumulation limit exceeded (ADR-0030)", 600);
        }

        // ADR-0030 Step 2: real-time fraud & AML scoring (< 25ms), before any funds move
        int riskScore = evaluateRisk(command);
        if (riskScore > 85) {
            // ADR-0030 decision matrix: score > 85 (CRITICAL_RISK) -> block, HTTP 403
            throw new AmlHighRiskBlockedException(riskScore);
        }
        if (riskScore >= 71) {
            // ADR-0030 decision matrix: score 71-85 (HIGH_RISK) -> hold for compliance review, no reservation
            return holdForComplianceReview(command,
                    "HOLD_FOR_REVIEW: fraud risk score " + riskScore + " in band [71,85]");
        }

        // ADR-0028 + ADR-0030 decision matrix: score 40-70 (STEP_UP) or amount > threshold requires dynamic linking step-up
        if (requiresStepUp(riskScore, command.amount().getAmount())) {
            enforceStepUp(command, riskScore);
        }
        // Create and persist the transaction
        TransactionEntity transaction = createTransaction(command);
        transaction = transactionPersistencePort.save(transaction);
        eventPublisherPort.publishTransactionInitiated(transaction, command.userId());

        // IMP-1: internal transfers are atomic 1-hop on the wallet side (debit+credit in one
        // transaction, idempotent by reference) — no reservation and no saga compensation needed.
        if (command.type() == id.payu.transaction.interfaces.dto.TransactionType.INTERNAL_TRANSFER) {
            processInternalTransfer(transaction, command);
            log.info("Transfer initiated successfully: {}", transaction.getId());
            return buildResult(transaction);
        }

        // Reserve balance from wallet
        ReserveBalanceResponse balanceResponse = walletServicePort.reserveBalance(
                command.senderAccountId(),
                transaction.getId().toString(),
                command.amount().getAmount()
        );

        if (!balanceResponse.isSuccess()) {
            transaction.setStatus(TransactionStatus.FAILED);
            transaction.setFailureReason("Insufficient balance");
            transactionPersistencePort.save(transaction);
            eventPublisherPort.publishTransactionFailed(transaction, "Insufficient balance");
            throw new IllegalStateException("Insufficient balance");
        }

        String reservationId = balanceResponse.getReservationId();

        transaction.setReservationId(reservationId);
        transaction.setStatus(TransactionStatus.VALIDATING);
        transactionPersistencePort.save(transaction);

        // Process based on transfer type (BUG-BE-007: handle all types, not just BIFAST)
        switch (command.type()) {
            case BIFAST_TRANSFER -> processBiFastTransfer(transaction, command, reservationId);
            case INTERNAL_TRANSFER -> throw new IllegalStateException(
                    "INTERNAL_TRANSFER must take the atomic 1-hop path, not the reservation path");
            case SKN_TRANSFER, RTGS_TRANSFER -> processInterBankTransfer(transaction, command, reservationId);
            default -> {
                transaction.setStatus(TransactionStatus.FAILED);
                transaction.setFailureReason("Unsupported transfer type: " + command.type());
                transactionPersistencePort.save(transaction);
                eventPublisherPort.publishTransactionFailed(transaction, "Unsupported transfer type");
                throw new IllegalArgumentException("Unsupported transfer type: " + command.type());
            }
        }

        log.info("Transfer initiated successfully: {}", transaction.getId());
        return buildResult(transaction);
    }

    /**
     * ADR-0030 Step 2 with fail-closed policy: analytics outage never silently allows —
     * the transfer is held for compliance review (fail-safe to STEP_UP per ADR-0030).
     */
    private int evaluateRisk(InitiateTransferCommand command) {
        String currency = command.amount().getCurrency() != null
                ? command.amount().getCurrency().getCurrencyCode()
                : "IDR";
        try {
            return riskEvaluationPort.score(command.userId(), command.amount().getAmount(), currency);
        } catch (RiskEvaluationUnavailableException e) {
            log.warn("Analytics fraud scoring unavailable, failing closed to HOLD for user {}: {}", command.userId(), e.getMessage());
            // ponytail: return 80 (HIGH_RISK HOLD band 71-85) not 100 (CRITICAL block)
            // so handle() will route to holdForComplianceReview, not AmlHighRiskBlocked.
            return 80;
        }
    }

    /**
     * ADR-0030: persist transaction as PENDING_COMPLIANCE_REVIEW and return without reserving funds.
     * ponytail: payu.compliance.transaction-held.v1 event publish (roadmap item 3) not yet wired.
     */
    private InitiateTransferCommandResult holdForComplianceReview(InitiateTransferCommand command, String reason) {
        TransactionEntity transaction = createTransaction(command);
        transaction.setStatus(TransactionStatus.PENDING_COMPLIANCE_REVIEW);
        transaction.setFailureReason(reason);
        transaction = transactionPersistencePort.save(transaction);
        log.warn("Transfer {} held for AML compliance review: {}", transaction.getReferenceNumber(), reason);
        return buildResult(transaction);
    }

    /**
     * ADR-0028: step-up required when risk 40-70 or amount exceeds threshold; bypass otherwise.
     */
    boolean requiresStepUp(int riskScore, BigDecimal amount) {
        boolean riskBand = riskScore >= 40 && riskScore <= 70;
        boolean amountRule = amount != null && amount.compareTo(stepUpAmountThreshold) > 0;
        return riskBand || amountRule;
    }

    /**
     * Enforce dynamic-linking step-up: require challengeId+PIN, verify via StepUpVerificationPort
     * with amount/currency/payee binding. Throws StepUpRequiredException (403 STEP_UP_REQUIRED)
     * when proof missing, StepUpVerificationFailedException (AUTH_CHALLENGE_TAMPERED) on tampering.
     */
    void enforceStepUp(InitiateTransferCommand command, int riskScore) {
        String challengeId = command.stepUpChallengeId();
        String pin = command.transactionPin();
        if (challengeId == null || challengeId.isBlank() || pin == null || pin.isBlank()) {
            throw new StepUpRequiredException("riskScore=" + riskScore
                    + " amount=" + command.amount().getAmount()
                    + " requires step-up; missing challengeId or PIN (dynamic linking: amount+payee bound)");
        }
        String currency = command.amount().getCurrency() != null
                ? command.amount().getCurrency().getCurrencyCode() : "IDR";
        // dynamic linking payload: amount, currency, payeeAccountId, reference is implicit in digest
        stepUpVerificationPort.verify(command.userId(), challengeId, pin,
                command.senderAccountId(), command.recipientAccountNumber(),
                command.amount().getAmount(), currency);
        log.info("Step-up verified for user {} challenge {} (risk {} amount {} payee {})",
                command.userId(), challengeId, riskScore, command.amount().getAmount(), command.recipientAccountNumber());
    }

    private TransactionEntity createTransaction(InitiateTransferCommand command) {
        String referenceNumber = generateReferenceNumber();
        String requestHash = command.idempotencyKey() != null ? computeRequestHash(command) : null;
        return TransactionEntity.builder()
                .referenceNumber(referenceNumber)
                .senderAccountId(command.senderAccountId())
                .amount(command.amount())
                .description(command.description())
                .type(TransactionType.valueOf(command.type().name()))
                .status(TransactionStatus.PENDING)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .idempotencyKey(command.idempotencyKey())
                .idempotencyRequestHash(requestHash)
                .metadata("{\"recipientAccountNumber\":\""
                        + command.recipientAccountNumber().replace("\\", "\\\\").replace("\"", "\\\"")
                        + "\"}")
                .build();
    }

    // GLOBAL-IMP-007: SHA-256(canonical JSON) payload fingerprint — Stripe/Adyen benchmark
    // Canonical = sorted keys TreeMap → JSON → SHA-256 → Base64 (same as IdempotencyService.computeFingerprint)
    // Includes business-critical fields: amount/currency/recipient/sender/type/bankCode
    // Changing amount or recipient with same X-Idempotency-Key → 409 IDEMPOTENCY_PAYLOAD_MISMATCH
    String computeRequestHash(InitiateTransferCommand command) {
        try {
            TreeMap<String, Object> payload = new TreeMap<>();
            payload.put("amount", command.amount().getAmount().toPlainString());
            String currency = command.amount().getCurrency() != null ? command.amount().getCurrency().getCurrencyCode() : "IDR";
            payload.put("currency", currency);
            payload.put("recipientAccountNumber", command.recipientAccountNumber());
            payload.put("senderAccountId", command.senderAccountId().toString());
            payload.put("type", command.type().name());
            if (command.bankCode() != null) payload.put("bankCode", command.bankCode());
            String json = OBJECT_MAPPER.writeValueAsString(payload);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(json.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize payload for hash", e);
        }
    }

    private InitiateTransferCommandResult findByIdempotencyKey(String idempotencyKey) {
        return transactionPersistencePort.findByIdempotencyKey(idempotencyKey)
                .map(this::buildResult)
                .orElse(null);
    }

    private InitiateTransferCommandResult buildResult(TransactionEntity transaction) {
        return new InitiateTransferCommandResult(
                transaction.getId(),
                transaction.getReferenceNumber(),
                transaction.getStatus().name(),
                BigDecimal.ZERO,
                getEstimatedCompletionTime(transaction.getType())
        );
    }

    @Transactional
    public TransactionEntity settleInterbankTransfer(String referenceNumber, String status, String failureReason) {
        // TXN-HARDEN-003: inbox dedup — first claim wins via unique reference_no
        boolean firstTime = inboxService.tryMarkProcessed(referenceNumber, "{\"status\":\"" + status + "\"}");
        if (!firstTime) {
            log.info("Inbox dedup: duplicate callback for referenceNo={} ignored", referenceNumber);
            // return existing transaction without double-mutating
            return transactionPersistencePort.findByReferenceNumber(referenceNumber).stream().findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Transaction not found: " + referenceNumber));
        }
        // IMP-5: lock the row FOR UPDATE so concurrent callbacks serialize; the
        // terminal check below is then race-free (exactly one callback mutates).
        TransactionEntity transaction = transactionPersistencePort.findByReferenceNumberForUpdate(referenceNumber)
                .stream()
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Transaction not found: " + referenceNumber));

        if (transaction.getType() != TransactionType.BIFAST_TRANSFER
                && transaction.getType() != TransactionType.SKN_TRANSFER
                && transaction.getType() != TransactionType.RTGS_TRANSFER) {
            throw new IllegalArgumentException("Transaction is not an interbank transfer: " + referenceNumber);
        }

        if (transaction.getStatus() == TransactionStatus.COMPLETED
                || transaction.getStatus() == TransactionStatus.FAILED
                || transaction.getStatus() == TransactionStatus.CANCELLED) {
            // store aggregate result for already-terminal (idempotent replay)
            aggregateResultService.saveResult(referenceNumber, "{\"status\":\"" + status + "\",\"dedup\":true}", 1);
            return transaction;
        }

        String normalizedStatus = status.toUpperCase(Locale.ROOT);
        switch (normalizedStatus) {
            case "COMPLETED", "SUCCESS", "SETTLED", "ACCP", "ACSC" -> {
                requireReservation(transaction);
                walletServicePort.commitBalance(
                        transaction.getSenderAccountId(),
                        transaction.getId().toString(),
                        transaction.getReservationId(),
                        transaction.getAmount().getAmount());
                transaction.setStatus(TransactionStatus.COMPLETED);
                transaction.setCompletedAt(Instant.now());
                // Bank callback carries no user context; consumer attributes by sender account fallback.
                eventPublisherPort.publishTransactionCompleted(transaction, null);
            }
            case "FAILED", "REJECTED", "CANCELLED", "RJCT" -> {
                requireReservation(transaction);
                walletServicePort.releaseBalance(
                        transaction.getSenderAccountId(),
                        transaction.getId().toString(),
                        transaction.getReservationId(),
                        transaction.getAmount().getAmount());
                transaction.setStatus(TransactionStatus.FAILED);
                transaction.setFailureReason(failureReason != null ? failureReason : "Interbank transfer failed");
                eventPublisherPort.publishTransactionFailed(transaction, transaction.getFailureReason());
            }
            case "PENDING", "PROCESSING", "ACCEPTED", "PDNG" -> transaction.setStatus(TransactionStatus.PENDING);
            default -> throw new IllegalArgumentException("Unsupported interbank status: " + status);
        }

        TransactionEntity saved = transactionPersistencePort.save(transaction);
        // TXN-HARDEN-003: store aggregate result for LIFO compensation tracking
        int fanoutOrder = saved.getStatus() == TransactionStatus.COMPLETED ? 1 : 2;
        aggregateResultService.saveResult(referenceNumber,
                "{\"status\":\"" + status + "\",\"transactionStatus\":\"" + saved.getStatus().name() + "\"}", fanoutOrder);
        return saved;
    }

    /**
     * ISO 20022 pacs.002 entry point (ADR-0029): ACCP/ACSC settle, RJCT rejects.
     * Delegates to {@link #settleInterbankTransfer} so inbox dedup, row lock,
     * reservation checks and wallet commit/release are shared — exactly once.
     */
    public TransactionEntity settleFromPacs002(
            id.payu.transaction.adapter.messaging.Pacs002Status pacs002) {
        String reason = pacs002.reasonCode() != null ? pacs002.reasonCode() : "pacs.002 RJCT";
        return settleInterbankTransfer(pacs002.originalReference(), pacs002.statusCode(), reason);
    }

    private void requireReservation(TransactionEntity transaction) {
        if (transaction.getReservationId() == null || transaction.getReservationId().isBlank()) {
            throw new IllegalStateException("Missing wallet reservation for transaction: " + transaction.getReferenceNumber());
        }
    }

    private void processBiFastTransfer(TransactionEntity transaction, InitiateTransferCommand command, String reservationId) {
        try {
            BifastTransferRequest bifastRequest = BifastTransferRequest.builder()
                    .referenceNumber(transaction.getReferenceNumber())
                    .amount(command.amount().getAmount())
                    .currency(command.amount().getCurrency().getCurrencyCode())
                    .beneficiaryAccountNumber(command.recipientAccountNumber())
                    .beneficiaryBankCode(resolveBankCode(command))
                    .beneficiaryAccountName("Beneficiary")
                    .senderAccountNumber(command.senderAccountId().toString())
                    .senderAccountName("Sender")
                    .purposeCode("OTHR")
                    .build();

            bifastServicePort.initiateTransfer(bifastRequest);
            transaction.setStatus(TransactionStatus.PENDING);
        } catch (Exception e) {
            // Saga compensation: Release reserved balance on BiFast failure
            log.error("BiFast transfer failed, initiating compensation. TransactionEntity: {}, Error: {}",
                    transaction.getId(), e.getMessage());

            // Compensate: Release the reserved balance back to wallet
            try {
                walletServicePort.releaseBalance(
                        command.senderAccountId(),
                        transaction.getId().toString(),
                        reservationId,
                        command.amount().getAmount()
                );
                log.info("Balance released successfully for transaction: {}", transaction.getId());
            } catch (Exception compensationError) {
                log.error("Failed to release balance during compensation for transaction: {}. Error: {}",
                        transaction.getId(), compensationError.getMessage());
                // Continue with failure marking even if compensation fails
                // In production, this should trigger an alert for manual intervention
            }

            transaction.setStatus(TransactionStatus.FAILED);
            transaction.setFailureReason("BiFast transfer failed: " + e.getMessage());
            eventPublisherPort.publishTransactionFailed(transaction, e.getMessage());
        } finally {
            transactionPersistencePort.save(transaction);
        }
    }

    /**
     * Process internal transfer — atomic 1-hop (IMP-1): wallet debits the sender and
     * credits the recipient in one transaction, idempotent by reference, so a failure
     * leaves no money moved and a replay cannot double-mutate. The pre-IMP-1
     * reserve→commit→credit saga (with :REFUND compensation) is no longer needed.
     */
    private void processInternalTransfer(TransactionEntity transaction, InitiateTransferCommand command) {
        boolean transferSucceeded = false;
        try {
            // FE-AUDIT-006: recipient arrives as an account NUMBER (1001002001);
            // wallets are keyed by account UUID — resolve via the account port.
            // Unknown/unreachable recipient fails safe (no guessed destination).
            UUID recipientAccountId = accountServicePort
                    .getAccountIdByNumber(command.recipientAccountNumber())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Recipient account not found: " + command.recipientAccountNumber()));
            // GRPC-AUTH-001 leftover: persist the resolved UUID so history/
            // analytics queries by recipient work (was always null).
            transaction.setRecipientAccountId(recipientAccountId);
            walletServicePort.transferBalance(
                    command.senderAccountId().toString(),
                    recipientAccountId.toString(),
                    command.amount().getAmount(),
                    transaction.getId().toString()
            );
            transferSucceeded = true;
            transaction.setStatus(TransactionStatus.COMPLETED);
            transaction.setCompletedAt(java.time.Instant.now());
        } catch (Exception e) {
            log.error("Internal transfer failed, no compensation needed (atomic 1-hop). TransactionEntity: {}, Error: {}",
                    transaction.getId(), e.getMessage());
            transaction.setStatus(TransactionStatus.FAILED);
            transaction.setFailureReason("Internal transfer failed: " + e.getMessage());
            try {
                eventPublisherPort.publishTransactionFailed(transaction, e.getMessage());
            } catch (Exception pubEx) {
                log.warn("Failed to publish transaction failed event for {}: {}", transaction.getId(), pubEx.getMessage());
            }
        } finally {
            transactionPersistencePort.save(transaction);
        }

        if (transferSucceeded) {
            try {
                eventPublisherPort.publishTransactionCompleted(transaction, command.userId());
            } catch (Exception e) {
                log.warn("Failed to publish transaction completed event for {}: {}", transaction.getId(), e.getMessage());
            }
        }
    }

    /**
     * Process inter-bank transfer (SKN/RTGS) — sets to PENDING for downstream clearing.
     * BUG-BE-007 fix: Previously, SKN and RTGS were left stuck in VALIDATING status.
     */
    private void processInterBankTransfer(TransactionEntity transaction, InitiateTransferCommand command, String reservationId) {
        try {
            if (command.type() == id.payu.transaction.interfaces.dto.TransactionType.SKN_TRANSFER) {
                sknServicePort.initiateTransfer(SknTransferRequest.builder()
                        .referenceNumber(transaction.getReferenceNumber())
                        .amount(command.amount().getAmount())
                        .currency(command.amount().getCurrency().getCurrencyCode())
                        .beneficiaryAccountNumber(command.recipientAccountNumber())
                        .beneficiaryBankCode(resolveBankCode(command))
                        .beneficiaryAccountName("Beneficiary")
                        .senderAccountNumber(command.senderAccountId().toString())
                        .senderAccountName("Sender")
                        .beneficiaryBankName("Bank")
                        .purposeCode("OTHR")
                        .beneficiaryTypeCode("001")
                        .beneficiaryResidentCode("001")
                        .build());
            } else {
                RgsTransferRequest request = new RgsTransferRequest();
                request.setReferenceNumber(transaction.getReferenceNumber());
                request.setAmount(command.amount().getAmount());
                request.setCurrency(command.amount().getCurrency().getCurrencyCode());
                request.setBeneficiaryAccountNumber(command.recipientAccountNumber());
                request.setBeneficiaryBankCode(resolveBankCode(command));
                request.setBeneficiaryAccountName("Beneficiary");
                request.setBeneficiaryBankName("Bank");
                request.setSenderAccountNumber(command.senderAccountId().toString());
                request.setSenderAccountName("Sender");
                request.setPurposeCode("OTHR");
                request.setBeneficiaryTypeCode("001");
                request.setBeneficiaryResidentCode("001");
                rgsServicePort.initiateTransfer(request);
            }

            transaction.setStatus(TransactionStatus.PENDING);
            // ADR-0029: pacs.008 outbox emit for the clearing simulator/rail (reference = UETR)
            eventPublisherPort.publishPacs008(transaction);
            log.info("{} transfer submitted for clearing: {}", command.type(), transaction.getId());
        } catch (Exception e) {
            try {
                walletServicePort.releaseBalance(
                        command.senderAccountId(),
                        transaction.getId().toString(),
                        reservationId,
                        command.amount().getAmount());
            } catch (Exception compensationError) {
                log.error("Failed to release balance for interbank transfer: {}", transaction.getId(), compensationError);
            }
            transaction.setStatus(TransactionStatus.FAILED);
            transaction.setFailureReason("Interbank transfer failed: " + e.getMessage());
            eventPublisherPort.publishTransactionFailed(transaction, e.getMessage());
        } finally {
            transactionPersistencePort.save(transaction);
        }
    }
    private String resolveBankCode(InitiateTransferCommand command) {
        return command.bankCode() != null && !command.bankCode().isBlank() ? command.bankCode() : "014";
    }

    private String generateReferenceNumber() {
        return "TXN-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase();
    }

    private String getEstimatedCompletionTime(TransactionType type) {
        return switch (type) {
            case INTERNAL_TRANSFER, BIFAST_TRANSFER -> "2 seconds";
            case SKN_TRANSFER -> "Same day";
            case RTGS_TRANSFER -> "Real-time";
            default -> "Unknown";
        };
    }
}
