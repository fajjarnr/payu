package id.payu.investment.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Characterization of InvestmentOperation (investment-service domain).
 *
 * <p>Pinned semantics: requested() derives debit/compensation references from
 * one random id and reuses a single now (nextAttemptAt == createdAt+1min
 * exactly). Transitions are unconditional — the domain has NO status guards
 * (guards live in callers, e.g. ensureOperationCanContinue); this test pins
 * field effects only and does not enshrine terminal-state overwrites.
 * matches() amount comparison is compareTo-based (scale-insensitive) with a
 * null asymmetry: this.amount null -> false (short-circuit, even for null
 * arg), this.amount non-null + arg null -> NullPointerException.
 * scheduleRetry delay = min(3600, 30 << min(retryCount,6)) seconds — the
 * 3600 cap never binds (max shift yields 1920), pinned as a plateau.
 */
class InvestmentOperationTest {

    private InvestmentOperation op() {
        return InvestmentOperation.builder()
                .id(UUID.randomUUID())
                .accountId("acc-1")
                .userId("user-1")
                .operationType(InvestmentOperationType.GOLD_PURCHASE)
                .productCode("GOLD-24K")
                .tenure(12)
                .amount(new BigDecimal("100.00"))
                .price(new BigDecimal("950000"))
                .currency("IDR")
                .status(InvestmentOperationStatus.DEBIT_REQUESTED)
                .retryCount(0)
                .build();
    }

    // ---------- requested() ----------

    @Test
    void requestedDerivesRefsAndInitialState() {
        InvestmentOperation op = InvestmentOperation.requested(
                "idem-1", "acc-1", "user-1", InvestmentOperationType.GOLD_PURCHASE,
                "GOLD-24K", 12, new BigDecimal("100.00"), new BigDecimal("950000"), "IDR");

        assertNotNull(op.getId());
        assertEquals("idem-1", op.getIdempotencyKey());
        assertEquals("acc-1", op.getAccountId());
        assertEquals("user-1", op.getUserId());
        assertEquals(InvestmentOperationType.GOLD_PURCHASE, op.getOperationType());
        assertEquals("GOLD-24K", op.getProductCode());
        assertEquals(12, op.getTenure());
        assertEquals(new BigDecimal("100.00"), op.getAmount());
        assertEquals(new BigDecimal("950000"), op.getPrice());
        assertEquals("IDR", op.getCurrency());
        assertEquals(InvestmentOperationStatus.DEBIT_REQUESTED, op.getStatus());
        assertEquals("INVESTMENT_DEBIT:" + op.getId(), op.getDebitReference());
        assertEquals("INVESTMENT_COMPENSATION:" + op.getId(), op.getCompensationReference());
        assertEquals(0, op.getRetryCount());
        assertNull(op.getTargetId());
    }

    @Test
    void requestedReusesSingleNowForNextAttemptExact() {
        LocalDateTime before = LocalDateTime.now();
        InvestmentOperation op = InvestmentOperation.requested(
                "k", "a", "u", InvestmentOperationType.DEPOSIT_PURCHASE,
                "DEP", null, BigDecimal.ONE, null, "IDR");
        LocalDateTime after = LocalDateTime.now();

        assertEquals(op.getCreatedAt(), op.getUpdatedAt());
        assertEquals(op.getCreatedAt().plusMinutes(1), op.getNextAttemptAt());
        assertFalse(op.getCreatedAt().isBefore(before) || op.getCreatedAt().isAfter(after));
    }

    @Test
    void requestedIdsAreRandomPerCall() {
        InvestmentOperation a = InvestmentOperation.requested(
                "k", "a", "u", InvestmentOperationType.DEPOSIT_PURCHASE, "D", null, BigDecimal.ONE, null, "IDR");
        InvestmentOperation b = InvestmentOperation.requested(
                "k", "a", "u", InvestmentOperationType.DEPOSIT_PURCHASE, "D", null, BigDecimal.ONE, null, "IDR");

        assertNotEquals(a.getId(), b.getId());
        assertNotEquals(a.getDebitReference(), b.getDebitReference());
    }

    // ---------- matches() ----------

    @Test
    void matchesHappyAndScaleInsensitiveAmount() {
        InvestmentOperation op = op();

        assertTrue(op.matches("acc-1", "user-1", InvestmentOperationType.GOLD_PURCHASE,
                "GOLD-24K", 12, new BigDecimal("100.00")));
        assertTrue(op.matches("acc-1", "user-1", InvestmentOperationType.GOLD_PURCHASE,
                "GOLD-24K", 12, new BigDecimal("100.0")));
        assertTrue(op.matches("acc-1", "user-1", InvestmentOperationType.GOLD_PURCHASE,
                "GOLD-24K", 12, new BigDecimal("100")));
    }

    @Test
    void matchesMismatchesPerDimension() {
        InvestmentOperation op = op();

        assertFalse(op.matches("acc-2", "user-1", InvestmentOperationType.GOLD_PURCHASE,
                "GOLD-24K", 12, new BigDecimal("100.00")));
        assertFalse(op.matches("acc-1", "user-2", InvestmentOperationType.GOLD_PURCHASE,
                "GOLD-24K", 12, new BigDecimal("100.00")));
        assertFalse(op.matches("acc-1", "user-1", InvestmentOperationType.DEPOSIT_PURCHASE,
                "GOLD-24K", 12, new BigDecimal("100.00")));
        assertFalse(op.matches("acc-1", "user-1", InvestmentOperationType.GOLD_PURCHASE,
                "OTHER", 12, new BigDecimal("100.00")));
        assertFalse(op.matches("acc-1", "user-1", InvestmentOperationType.GOLD_PURCHASE,
                "GOLD-24K", 6, new BigDecimal("100.00")));
        assertFalse(op.matches("acc-1", "user-1", InvestmentOperationType.GOLD_PURCHASE,
                "GOLD-24K", 12, new BigDecimal("100.01")));
    }

    @Test
    void matchesNullAmountAsymmetry() {
        InvestmentOperation nullAmount = InvestmentOperation.builder()
                .accountId("acc-1").userId("user-1")
                .operationType(InvestmentOperationType.GOLD_PURCHASE)
                .productCode("GOLD-24K").tenure(12).amount(null)
                .build();

        // this.amount null -> false via short-circuit, even when arg is null
        assertFalse(nullAmount.matches("acc-1", "user-1", InvestmentOperationType.GOLD_PURCHASE,
                "GOLD-24K", 12, null));

        // this.amount non-null + arg null -> NPE at compareTo
        assertThrows(NullPointerException.class, () -> op().matches(
                "acc-1", "user-1", InvestmentOperationType.GOLD_PURCHASE,
                "GOLD-24K", 12, null));
    }

    // ---------- transitions ----------

    @Test
    void markDebitedSetsStatusAndDueNow() {
        InvestmentOperation op = op();
        LocalDateTime before = LocalDateTime.now();
        op.markDebited();
        LocalDateTime after = LocalDateTime.now();

        assertEquals(InvestmentOperationStatus.DEBITED, op.getStatus());
        assertFalse(op.getNextAttemptAt().isBefore(before) || op.getNextAttemptAt().isAfter(after));
        assertFalse(op.getUpdatedAt().isBefore(before) || op.getUpdatedAt().isAfter(after));
    }

    @Test
    void completeSetsTargetClearsSchedule() {
        InvestmentOperation op = InvestmentOperation.builder().nextAttemptAt(LocalDateTime.now().plusMinutes(5)).build();
        assertNotNull(op.getNextAttemptAt());
        UUID target = UUID.randomUUID();

        op.complete(target);

        assertEquals(InvestmentOperationStatus.COMPLETED, op.getStatus());
        assertEquals(target, op.getTargetId());
        assertNull(op.getNextAttemptAt());
    }

    @Test
    void markCompensationPendingSetsReasonAndDueNow() {
        InvestmentOperation op = op();
        LocalDateTime before = LocalDateTime.now();

        op.markCompensationPending("debit failed downstream");
        LocalDateTime after = LocalDateTime.now();

        assertEquals(InvestmentOperationStatus.COMPENSATION_PENDING, op.getStatus());
        assertEquals("debit failed downstream", op.getFailureReason());
        assertFalse(op.getNextAttemptAt().isBefore(before) || op.getNextAttemptAt().isAfter(after));
    }

    @Test
    void markCompensatedClearsScheduleKeepsReason() {
        InvestmentOperation op = op();
        op.markCompensationPending("reason-x");

        op.markCompensated();

        assertEquals(InvestmentOperationStatus.COMPENSATED, op.getStatus());
        assertNull(op.getNextAttemptAt());
        assertEquals("reason-x", op.getFailureReason());
    }

    // ---------- scheduleRetry() ----------

    private void assertRetryDelay(InvestmentOperation op, int expectedCount, long expectedDelaySeconds) {
        LocalDateTime before = LocalDateTime.now();
        op.scheduleRetry("transient failure");
        LocalDateTime after = LocalDateTime.now();

        assertEquals(expectedCount, op.getRetryCount());
        assertEquals("transient failure", op.getFailureReason());
        assertFalse(op.getNextAttemptAt().isBefore(before.plusSeconds(expectedDelaySeconds)),
                "nextAttemptAt " + op.getNextAttemptAt() + " before window");
        assertFalse(op.getNextAttemptAt().isAfter(after.plusSeconds(expectedDelaySeconds)),
                "nextAttemptAt " + op.getNextAttemptAt() + " after window");
    }

    @Test
    void scheduleRetryNullCountBecomesOneWith60sDelay() {
        InvestmentOperation op = InvestmentOperation.builder().retryCount(null).build();
        assertNull(op.getRetryCount(), "precondition: explicit null must override @Builder.Default");

        assertRetryDelay(op, 1, 60L);
    }

    @Test
    void scheduleRetryDelaysDoubleUntilPlateau1920() {
        assertRetryDelay(InvestmentOperation.builder().retryCount(1).build(), 2, 120L);
        assertRetryDelay(InvestmentOperation.builder().retryCount(2).build(), 3, 240L);
        assertRetryDelay(InvestmentOperation.builder().retryCount(3).build(), 4, 480L);
        assertRetryDelay(InvestmentOperation.builder().retryCount(4).build(), 5, 960L);
        assertRetryDelay(InvestmentOperation.builder().retryCount(5).build(), 6, 1920L);
        // plateau: rc 6 -> 7 still 1920s; the 3600s cap can never bind (30<<6 = 1920 max)
        assertRetryDelay(InvestmentOperation.builder().retryCount(6).build(), 7, 1920L);
        assertRetryDelay(InvestmentOperation.builder().retryCount(9).build(), 10, 1920L);
    }

    @Test
    void scheduleRetryDoesNotChangeStatus() {
        InvestmentOperation op = op();
        op.scheduleRetry("retry me");

        assertEquals(InvestmentOperationStatus.DEBIT_REQUESTED, op.getStatus());
    }
}
