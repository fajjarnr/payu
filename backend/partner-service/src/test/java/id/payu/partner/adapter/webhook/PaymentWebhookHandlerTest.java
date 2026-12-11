package id.payu.partner.adapter.webhook;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import id.payu.api.common.webhook.WebhookValidationException;
 import org.junit.jupiter.api.BeforeEach;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Characterization of PaymentWebhookHandler (BI-FAST/QRIS payment webhooks).
 *
 * <p>Plain new ObjectMapper() per house precedent (FinancialEventConsumerTest):
 * numeric JSON amounts therefore arrive as DoubleNodes — exact scale-sensitive
 * assertions are reserved for textual amounts; numeric amounts are asserted
 * with compareTo. processWebhook never calls validatePayload internally.
 * SoapRouteBuilder/SandboxDataSeederService were evaluated and rejected as
 * loop companions at the design gate (Camel-DSL infeasible plain-unit;
 * sandbox already covered end-to-end).
 */
class PaymentWebhookHandlerTest {

    private PaymentWebhookHandler handler;
    private PaymentNotificationService notificationService;

    @BeforeEach
    void setUp() {
        notificationService = mock(PaymentNotificationService.class);
        handler = new PaymentWebhookHandler(new ObjectMapper(), notificationService);
    }

    private ArgumentCaptor<BigDecimal> amountCaptor() {
        return ArgumentCaptor.forClass(BigDecimal.class);
    }

    // ---------- supportedEventTypes ----------

    @Test
    void supportedEventTypesExactOrder() {
        assertArrayEquals(new String[]{
                "payment.completed", "payment.failed", "payment.pending", "payment.refunded"},
                handler.supportedEventTypes());
    }

    // ---------- validatePayload ----------

    @Test
    void validateHappyTrue() {
        String payload = "{\"event\":\"payment.completed\",\"data\":{\"transactionId\":\"T1\",\"amount\":\"100.00\"}}";
        assertTrue(handler.validatePayload("w1", payload));
    }

    @Test
 void validateMissingFieldOutcomes() {
        assertFalse(handler.validatePayload("w1", "{\"data\":{\"transactionId\":\"T\",\"amount\":1}}"));
        assertFalse(handler.validatePayload("w1", "{\"event\":\"payment.completed\"}"));
        assertFalse(handler.validatePayload("w1",
                "{\"event\":\"payment.completed\",\"data\":{\"amount\":1}}"));
        assertFalse(handler.validatePayload("w1",
                "{\"event\":\"payment.completed\",\"data\":{\"transactionId\":\"T\"}}"));
    }

    @Test
    void validateUnsupportedEventWithOtherwiseValidPayload() {
        String payload = "{\"event\":\"payment.unknown\",\"data\":{\"transactionId\":\"T\",\"amount\":1}}";
        assertFalse(handler.validatePayload("w1", payload));
    }

    @Test
    void validateMalformedAndNullPayloadFalse() {
        assertFalse(handler.validatePayload("w1", "not-json{"));
        assertFalse(handler.validatePayload("w1", null));
    }

    @Test
    void validateExplicitNullsHasSemantics() {
        // has() is true for JSON null: event null -> asText "null" -> unsupported.
        assertFalse(handler.validatePayload("w1",
                "{\"event\":null,\"data\":{\"transactionId\":\"T\",\"amount\":1}}"));
        // data null -> NullNode.has(transactionId) false.
        assertFalse(handler.validatePayload("w1",
                "{\"event\":\"payment.completed\",\"data\":null}"));
    }

    // ---------- processWebhook: completed ----------

    @Test
    void completedHappyPathTextualAmountExactScaleAndSettlement() {
        String payload = """
                {"event":"payment.completed","data":{
                  "transactionId":"TXN-1","referenceId":"REF-1","amount":"1000.00",
                  "currency":"IDR","sourceAccount":"SRC-1","destinationAccount":"DST-1",
                  "settlementTime":"2026-01-30T10:30:00Z"}}
                """;

        handler.processWebhook("wh-1", payload);

        verify(notificationService).updateTransactionStatus(
                eq("TXN-1"), eq(TransactionStatus.COMPLETED), eq(Instant.parse("2026-01-30T10:30:00Z")));
        ArgumentCaptor<BigDecimal> amounts = amountCaptor();
        verify(notificationService).creditWallet(eq("DST-1"), amounts.capture(), eq("TXN-1"));
        assertEquals(new BigDecimal("1000.00"), amounts.getValue());
        verify(notificationService).sendUserNotification(
                eq("DST-1"), eq("Payment Received"), eq("You received 1000.00 IDR"));

 org.mockito.InOrder ord = org.mockito.Mockito.inOrder(notificationService);
 ord.verify(notificationService).updateTransactionStatus(eq("TXN-1"), eq(TransactionStatus.COMPLETED), any());
 ord.verify(notificationService).creditWallet(eq("DST-1"), any(), eq("TXN-1"));
 ord.verify(notificationService).sendUserNotification(eq("DST-1"), eq("Payment Received"), any());
    }

    @Test
    void completedNumericAmountCompareToOnly() {
        String payload = "{\"event\":\"payment.completed\",\"data\":{"
                + "\"transactionId\":\"TXN-2\",\"amount\":150000.00,\"currency\":\"IDR\","
                + "\"destinationAccount\":\"DST-2\"}}";

        handler.processWebhook("wh-2", payload);

        ArgumentCaptor<BigDecimal> amounts = amountCaptor();
        verify(notificationService).creditWallet(eq("DST-2"), amounts.capture(), eq("TXN-2"));
        assertEquals(0, new BigDecimal("150000.00").compareTo(amounts.getValue()));
    }

    @Test
    void completedAmountObjectValueExtractedAndAbsentDefaultsZero() {
        String objectAmount = "{\"event\":\"payment.completed\",\"data\":{"
                + "\"transactionId\":\"TXN-3\",\"amount\":{\"value\":\"750.25\"},\"destinationAccount\":\"D\"}}";
        handler.processWebhook("wh-3", objectAmount);
        ArgumentCaptor<BigDecimal> amounts = amountCaptor();
        verify(notificationService).creditWallet(eq("D"), amounts.capture(), eq("TXN-3"));
        assertEquals(new BigDecimal("750.25"), amounts.getValue());

        String absent = "{\"event\":\"payment.completed\",\"data\":{"
                + "\"transactionId\":\"TXN-4\",\"destinationAccount\":\"D\"}}";
        handler.processWebhook("wh-4", absent);
        verify(notificationService).creditWallet(eq("D"), eq(new BigDecimal("0")), eq("TXN-4"));
    }

    @Test
    void rootAmountObjectYieldsZeroAsymmetry() {
        // data present without amount; root amount is an object -> root branch has no value extraction -> "0".
        String payload = "{\"event\":\"payment.completed\",\"amount\":{\"value\":\"999\"},"
                + "\"data\":{\"transactionId\":\"TXN-5\",\"destinationAccount\":\"D\"}}";

        handler.processWebhook("wh-5", payload);

        verify(notificationService).creditWallet(eq("D"), eq(new BigDecimal("0")), eq("TXN-5"));
    }

    @Test
    void invalidTextualAmountWrapsRuntimeWithNumberFormatCause() {
        String payload = "{\"event\":\"payment.completed\",\"data\":{"
                + "\"transactionId\":\"TXN-6\",\"amount\":\"abc\",\"destinationAccount\":\"D\"}}";

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> handler.processWebhook("wh-6", payload));

        assertEquals(RuntimeException.class, thrown.getClass());
        assertEquals("Payment processing failed", thrown.getMessage());
        assertTrue(thrown.getCause() instanceof NumberFormatException, String.valueOf(thrown.getCause()));
    }

    @Test
    void transactionIdPrecedenceChain() {
        // data.transactionId wins over payuReferenceNo
        handler.processWebhook("wh-a",
                "{\"event\":\"payment.pending\",\"data\":{\"transactionId\":\"T-A\",\"payuReferenceNo\":\"P-A\",\"amount\":\"1\"}}");
        verify(notificationService).updateTransactionStatus(eq("T-A"), eq(TransactionStatus.PENDING), any());

        // payuReferenceNo next
        handler.processWebhook("wh-b",
                "{\"event\":\"payment.pending\",\"data\":{\"payuReferenceNo\":\"P-B\",\"amount\":\"1\"}}");
        verify(notificationService).updateTransactionStatus(eq("P-B"), eq(TransactionStatus.PENDING), any());

        // payu_reference_no next
        handler.processWebhook("wh-c",
                "{\"event\":\"payment.pending\",\"data\":{\"payu_reference_no\":\"P-C\",\"amount\":\"1\"}}");
        verify(notificationService).updateTransactionStatus(eq("P-C"), eq(TransactionStatus.PENDING), any());

        // root payuReferenceNo when data lacks all
        handler.processWebhook("wh-d",
                "{\"event\":\"payment.pending\",\"payuReferenceNo\":\"P-D\",\"data\":{\"amount\":\"1\"}}");
        verify(notificationService).updateTransactionStatus(eq("P-D"), eq(TransactionStatus.PENDING), any());

        // webhookId itself as last resort
        handler.processWebhook("wh-E",
                "{\"event\":\"payment.pending\",\"data\":{\"amount\":\"1\"}}");
        verify(notificationService).updateTransactionStatus(eq("wh-E"), eq(TransactionStatus.PENDING), any());

 // Competing middle levels: data payuReferenceNo beats snake_case and root;
 // data snake_case beats root payuReferenceNo.
 handler.processWebhook("wh-F",
 "{\"event\":\"payment.pending\",\"payuReferenceNo\":\"ROOT-F\",\"data\":{\"payuReferenceNo\":\"P-F\",\"payu_reference_no\":\"S-F\",\"amount\":\"1\"}}");
 verify(notificationService).updateTransactionStatus(eq("P-F"), eq(TransactionStatus.PENDING), any());
 handler.processWebhook("wh-G",
 "{\"event\":\"payment.pending\",\"payuReferenceNo\":\"ROOT-G\",\"data\":{\"payu_reference_no\":\"S-G\",\"amount\":\"1\"}}");
 verify(notificationService).updateTransactionStatus(eq("S-G"), eq(TransactionStatus.PENDING), any());
    }

    @Test
    void eventInferenceFromWebhookIdSuffixRules() {
        // No event field; suffix after last ':' with idx>0 -> failed branch.
        handler.processWebhook("PAYU-1:payment.failed",
                "{\"data\":{\"transactionId\":\"T-1\",\"amount\":\"5\",\"sourceAccount\":\"SRC\"}}");
        verify(notificationService).updateTransactionStatus(eq("T-1"), eq(TransactionStatus.FAILED), any());

        // Colon at index 0 is NOT > 0 -> defaults to completed.
        handler.processWebhook(":payment.failed",
                "{\"data\":{\"transactionId\":\"T-2\",\"amount\":\"5\",\"destinationAccount\":\"DST\"}}");
        verify(notificationService).updateTransactionStatus(eq("T-2"), eq(TransactionStatus.COMPLETED), any());

        // No colon at all -> completed.
        handler.processWebhook("plain-id",
                "{\"data\":{\"transactionId\":\"T-3\",\"amount\":\"5\",\"destinationAccount\":\"DST\"}}");
        verify(notificationService).updateTransactionStatus(eq("T-3"), eq(TransactionStatus.COMPLETED), any());
    }

    @Test
    void flatPayloadUsesRootAsDataAndCurrencyDefaultIdr() {
        String payload = "{\"event\":\"payment.completed\",\"transactionId\":\"FLAT-1\","
                + "\"amount\":\"42.50\",\"destinationAccount\":\"DST-F\",\"sourceAccount\":\"SRC-F\"}";

        handler.processWebhook("wh-flat", payload);

        verify(notificationService).creditWallet(eq("DST-F"), eq(new BigDecimal("42.50")), eq("FLAT-1"));
        verify(notificationService).sendUserNotification(
                eq("DST-F"), eq("Payment Received"), eq("You received 42.50 IDR"));
    }

    @Test
    void nestedDataCurrencyFallsBackToRootOnlyForCurrency() {
        String payload = "{\"event\":\"payment.completed\",\"currency\":\"USD\","
                + "\"data\":{\"transactionId\":\"T-7\",\"amount\":\"9\",\"destinationAccount\":\"D\"}}";

        handler.processWebhook("wh-7", payload);

        verify(notificationService).sendUserNotification(
                eq("D"), eq("Payment Received"), eq("You received 9 USD"));
    }

    @Test
    void completedAbsentSettlementTimeBracketsNow() {
        Instant before = Instant.now();
        handler.processWebhook("wh-8",
                "{\"event\":\"payment.completed\",\"data\":{\"transactionId\":\"T-8\",\"amount\":\"1\",\"destinationAccount\":\"D\"}}");
        Instant after = Instant.now();

        ArgumentCaptor<Instant> times = ArgumentCaptor.forClass(Instant.class);
        verify(notificationService).updateTransactionStatus(eq("T-8"), eq(TransactionStatus.COMPLETED), times.capture());
        assertTrue(!times.getValue().isBefore(before) && !times.getValue().isAfter(after),
                times.getValue().toString());
    }

    @Test
    void unknownEventThrowsWebhookValidationExactMessageAndId() {
        String payload = "{\"event\":\"payment.unknown\",\"data\":{\"transactionId\":\"T-9\",\"amount\":\"1\"}}";

        WebhookValidationException thrown = assertThrows(WebhookValidationException.class,
                () -> handler.processWebhook("wh-9", payload));

        assertEquals("wh-9", thrown.getWebhookId());
        assertEquals("Unsupported event type: payment.unknown", thrown.getMessage());
    }

    // ---------- failed / pending / refunded ----------

    @Test
    void failedWithSourceReleasesHoldAndFormatsReason() {
        String payload = "{\"event\":\"payment.failed\",\"data\":{"
                + "\"transactionId\":\"T-F1\",\"amount\":\"77.00\",\"currency\":\"IDR\","
                + "\"sourceAccount\":\"SRC-F\",\"failureReason\":\"Insufficient funds\"}}";

        Instant before = Instant.now();
        handler.processWebhook("wh-f1", payload);
        Instant after = Instant.now();

        ArgumentCaptor<Instant> times = ArgumentCaptor.forClass(Instant.class);
        verify(notificationService).updateTransactionStatus(eq("T-F1"), eq(TransactionStatus.FAILED), times.capture());
        assertTrue(!times.getValue().isBefore(before) && !times.getValue().isAfter(after),
                times.getValue().toString());
        verify(notificationService).releaseHold("SRC-F", "T-F1");
        verify(notificationService).sendUserNotification(eq("SRC-F"), eq("Payment Failed"),
                eq("Your payment of 77.00 IDR failed: Insufficient funds"));

 org.mockito.InOrder ford = org.mockito.Mockito.inOrder(notificationService);
 ford.verify(notificationService).updateTransactionStatus(eq("T-F1"), eq(TransactionStatus.FAILED), any());
 ford.verify(notificationService).releaseHold("SRC-F", "T-F1");
 ford.verify(notificationService).sendUserNotification(eq("SRC-F"), eq("Payment Failed"), any());
    }

    @Test
    void failedWithoutSourceSkipsReleaseHoldAndDefaultsReasonUnknown() {
        String payload = "{\"event\":\"payment.failed\",\"data\":{"
                + "\"transactionId\":\"T-F2\",\"amount\":\"77.00\",\"currency\":\"IDR\"}}";

        handler.processWebhook("wh-f2", payload);

        verify(notificationService, never()).releaseHold(any(), any());
        verify(notificationService).sendUserNotification(isNull(), eq("Payment Failed"),
                eq("Your payment of 77.00 IDR failed: Unknown"));
    }

    @Test
    void pendingBracketsStatusNowAndTimeoutPlus300Independently() {
        Instant before = Instant.now();
        handler.processWebhook("wh-p1",
                "{\"event\":\"payment.pending\",\"data\":{\"transactionId\":\"T-P1\",\"amount\":\"1\"}}");
        Instant after = Instant.now();

        ArgumentCaptor<Instant> statusTimes = ArgumentCaptor.forClass(Instant.class);
        verify(notificationService).updateTransactionStatus(eq("T-P1"), eq(TransactionStatus.PENDING), statusTimes.capture());
        assertTrue(!statusTimes.getValue().isBefore(before) && !statusTimes.getValue().isAfter(after),
                statusTimes.getValue().toString());

        ArgumentCaptor<Instant> timeouts = ArgumentCaptor.forClass(Instant.class);
        verify(notificationService).schedulePendingTimeout(eq("T-P1"), timeouts.capture());

 org.mockito.InOrder pord = org.mockito.Mockito.inOrder(notificationService);
 pord.verify(notificationService).updateTransactionStatus(eq("T-P1"), eq(TransactionStatus.PENDING), any());
 pord.verify(notificationService).schedulePendingTimeout(eq("T-P1"), any());
        Instant shifted = timeouts.getValue().minusSeconds(300);
        assertTrue(!shifted.isBefore(before) && !shifted.isAfter(after), timeouts.getValue().toString());
    }

    @Test
    void refundedUsesRefundAmountAndReturnedRefundIdAcrossDebitCredit() {
        when(notificationService.createRefundTransaction(eq("T-R1"), eq(new BigDecimal("250.00")), eq("Duplicate charge")))
                .thenReturn("refund-9");
        String payload = "{\"event\":\"payment.refunded\",\"data\":{"
                + "\"transactionId\":\"T-R1\",\"amount\":\"300.00\",\"currency\":\"IDR\","
                + "\"sourceAccount\":\"SRC-R\",\"destinationAccount\":\"DST-R\","
                + "\"refundAmount\":\"250.00\",\"refundReason\":\"Duplicate charge\"}}";

        handler.processWebhook("wh-r1", payload);

        verify(notificationService).debitWallet("DST-R", new BigDecimal("250.00"), "refund-9");
        verify(notificationService).creditWallet("SRC-R", new BigDecimal("250.00"), "refund-9");
        verify(notificationService).sendUserNotification(eq("SRC-R"), eq("Payment Refunded"),
                eq("Your payment of 250.00 IDR has been refunded"));

 org.mockito.InOrder rord = org.mockito.Mockito.inOrder(notificationService);
 rord.verify(notificationService).createRefundTransaction(eq("T-R1"), any(), any());
 rord.verify(notificationService).debitWallet(eq("DST-R"), any(), eq("refund-9"));
 rord.verify(notificationService).creditWallet(eq("SRC-R"), any(), eq("refund-9"));
 rord.verify(notificationService).sendUserNotification(eq("SRC-R"), eq("Payment Refunded"), any());
    }

    @Test
    void refundedDefaultsAmountToEventAmountAndReasonCustomerRequest() {
        when(notificationService.createRefundTransaction(eq("T-R2"), eq(new BigDecimal("300.00")), eq("Customer request")))
                .thenReturn("refund-10");
        String payload = "{\"event\":\"payment.refunded\",\"data\":{"
                + "\"transactionId\":\"T-R2\",\"amount\":\"300.00\",\"currency\":\"IDR\","
                + "\"sourceAccount\":\"SRC-R\",\"destinationAccount\":\"DST-R\"}}";

        handler.processWebhook("wh-r2", payload);

        verify(notificationService).debitWallet(eq("DST-R"), eq(new BigDecimal("300.00")), eq("refund-10"));
        verify(notificationService).creditWallet(eq("SRC-R"), eq(new BigDecimal("300.00")), eq("refund-10"));
    }

    // ---------- callbacks ----------

    @Test
    void onSuccessDelegatesNotifySuccessIgnoringResult() {
        handler.onSuccess("wh-ok", new Object());
        verify(notificationService).notifySuccess("wh-ok");
    }

    @Test
    void onErrorDelegatesMessageAndNullMessageIncident() {
        handler.onError("wh-bad", new RuntimeException("kaboom"));
        verify(notificationService).notifyFailure("wh-bad", "kaboom");

        handler.onError("wh-bad2", new RuntimeException());
        verify(notificationService).notifyFailure(eq("wh-bad2"), isNull());
    }

    @Test
    void alternativeAccountFieldNamesReadFromData() {
        String payload = "{\"event\":\"payment.failed\",\"data\":{"
                + "\"transactionId\":\"T-ALT\",\"amount\":\"3\",\"currency\":\"IDR\","
                + "\"sourceAccountNo\":\"SRC-ALT\",\"failureReason\":\"x\"}}";

        handler.processWebhook("wh-alt", payload);

        verify(notificationService).releaseHold("SRC-ALT", "T-ALT");
    }
}
