package id.payu.notification.adapter.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import id.payu.notification.application.service.NotificationService;
import id.payu.notification.interfaces.dto.SendNotificationRequest;
import id.payu.notification.domain.NotificationChannel;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Plain-instantiation characterization of EventConsumer (notification-service).
 * No prior test exists. Fields are package-private @Inject — same-package test
 * assigns them directly; ObjectMapper is the same real instance a container
 * would supply unconfigured; MeterRegistry is a real SimpleMeterRegistry.
 *
 * <p>Pins include: (1) split-bill handlers send IN_APP notifications to the
 * producer-resolved recipientUserId (SPLITBILL-NOTIFY-WIREUP-001), use
 * templateId/idempotencyKey derived from the event type + envelope id, and
 * count "ignored" when recipientUserId is absent; unknown types "ignored";
 * (2) getNestedValue uses asText("") so a JSON-null
 * value reads as "" (treated as missing), and an empty-string data.* value
 * SHADOWS a valid top-level field of the same key.
 */
class EventConsumerTest {

    private NotificationService service;
    private SimpleMeterRegistry registry;
    private EventConsumer consumer;

    @BeforeEach
    void setUp() {
        service = mock(NotificationService.class);
        registry = new SimpleMeterRegistry();
        consumer = new EventConsumer();
        consumer.notificationService = service;
        consumer.objectMapper = new ObjectMapper();
        consumer.meterRegistry = registry;
    }

    private double metric(String topic, String status) {
        var counter = registry.find("notification.consumed.events")
                .tags("topic", topic, "status", status).counter();
        return counter == null ? 0.0 : counter.count();
    }

    private ArgumentCaptor<SendNotificationRequest> sentRequest() {
        ArgumentCaptor<SendNotificationRequest> captor = ArgumentCaptor.forClass(SendNotificationRequest.class);
        verify(service).send(captor.capture(), any());
        return captor;
    }

    // ---------- wallet ----------

    @Test
    void walletHappyDataPrecedenceAndCaptor() {
        consumer.onWalletEvent("""
                {"id":"evt-1","userId":"top-user","email":"top@x.id","balance":"5000",
                 "data":{"userId":"data-user","email":"data@x.id","balance":"7500"}}
                """);

        SendNotificationRequest req = sentRequest().getValue();
        assertEquals("data-user", req.userId());
        assertEquals(NotificationChannel.EMAIL, req.channel());
        assertEquals("data@x.id", req.recipient());
        assertEquals("Wallet Balance Updated", req.title());
        assertEquals("Your wallet balance has been updated to: Rp 7500", req.body());
        assertEquals("wallet-update", req.templateId());
        assertNull(req.data());
        assertEquals("wallet-evt-1", req.idempotencyKey());
        verify(service).send(any(SendNotificationRequest.class), eq("wallet-evt-1"));
        assertEquals(1.0, metric("wallet-events", "success"));
    }

    @Test
    void walletMissingUserOrEmailIgnored() {
        consumer.onWalletEvent("{\"id\":\"e1\",\"email\":\"a@b.id\",\"balance\":\"1\"}");
        consumer.onWalletEvent("{\"id\":\"e2\",\"userId\":\"u1\",\"balance\":\"1\"}");
        verify(service, never()).send(any(), any());
        assertEquals(2.0, metric("wallet-events", "ignored"));
        assertEquals(0.0, metric("wallet-events", "success"));
    }

    @Test
    void walletJsonNullAndEmptyShadowIgnored() {
        // asText("") on NullNode returns "" -> treated as missing
        consumer.onWalletEvent("{\"id\":\"e1\",\"userId\":null,\"email\":\"a@b.id\"}");
        // data.userId="" shadows valid top-level userId
        consumer.onWalletEvent("{\"id\":\"e2\",\"userId\":\"u1\",\"email\":\"a@b.id\",\"data\":{\"userId\":\"\"}}");
        verify(service, never()).send(any(), any());
        assertEquals(2.0, metric("wallet-events", "ignored"));
    }

    @Test
    void walletNoEventIdNullKeyNumericIdText() {
        consumer.onWalletEvent("{\"userId\":\"u1\",\"email\":\"a@b.id\",\"balance\":\"9\"}");
        verify(service).send(any(SendNotificationRequest.class), eq(null));
        ArgumentCaptor<SendNotificationRequest> c = ArgumentCaptor.forClass(SendNotificationRequest.class);
        verify(service, times(1)).send(c.capture(), eq(null));
        assertNull(c.getValue().idempotencyKey());

        consumer.onWalletEvent("{\"id\":42,\"userId\":\"u1\",\"email\":\"a@b.id\",\"balance\":\"9\"}");
        verify(service).send(any(SendNotificationRequest.class), eq("wallet-42"));
    }

    @Test
    void walletMalformedAndSendThrowsWrappedFailedMetric() {
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> consumer.onWalletEvent("not-json"));
        assertEquals("Failed to process wallet event", ex.getMessage());
        assertEquals(1.0, metric("wallet-events", "failed"));

        doThrow(new IllegalStateException("smtp down")).when(service).send(any(), any());
        RuntimeException ex2 = assertThrows(RuntimeException.class,
                () -> consumer.onWalletEvent("{\"userId\":\"u1\",\"email\":\"a@b.id\"}"));
        assertEquals("Failed to process wallet event", ex2.getMessage());
        assertTrue(ex2.getCause() instanceof IllegalStateException);
        assertEquals(2.0, metric("wallet-events", "failed"));
        assertEquals(0.0, metric("wallet-events", "success"));
    }

    // ---------- transaction / payment ----------

    @Test
    void transactionHappyAndIgnored() {
        consumer.onTransactionEvent("""
                {"id":"tx-evt","userId":"u9","email":"u9@x.id","transactionId":"TRX-77","amount":"125000"}
                """);
        SendNotificationRequest req = sentRequest().getValue();
        assertEquals("Transaction Completed", req.title());
        assertEquals("Your transaction TRX-77 of amount 125000 has been completed successfully.", req.body());
        assertEquals("transaction-completed", req.templateId());
        verify(service).send(any(SendNotificationRequest.class), eq("transaction-tx-evt"));

        consumer.onTransactionEvent("{\"email\":\"only@x.id\"}");
        assertEquals(1.0, metric("transaction-events", "ignored"));
        assertEquals(1.0, metric("transaction-events", "success"));
    }

    @Test
    void paymentHappyBillingDelegationKeepsPaymentTopicMetric() {
        String payload = """
                {"id":"pay-1","userId":"u2","email":"u2@x.id","billingId":"BILL-3","amount":"99000"}
                """;
        consumer.onPaymentEvent(payload);
        SendNotificationRequest req = sentRequest().getValue();
        assertEquals("Payment Event Notification", req.title());
        assertEquals("Payment status update for bill BILL-3, amount 99000.", req.body());
        assertEquals("payment-update", req.templateId());

        consumer.onBillingPaymentEvent(payload);
        assertEquals(2.0, metric("payment-events", "success"));
        assertEquals(0.0, metric("billing-payment-events", "success"));
        verify(service, times(2)).send(any(), any());
    }

    // ---------- split bill (SPLITBILL-NOTIFY-WIREUP-001) ----------

    @Test
    void splitBillKnownTypesSendInAppNotificationWithTypeKey() {
        String[] types = {"split-bill-activated", "participant-added", "payment-made",
                "split-bill-completed", "payment-reminder"};
        for (String type : types) {
            consumer.onSplitBillEvent("""
                    {"id":"env-%s","data":{"eventType":"%s","splitBillId":"sb1",
                     "recipientUserId":"user-%s","title":"Team lunch","currency":"IDR",
                     "totalAmount":"300000","paymentAmount":"150000","remainingAmount":"150000"}}
                    """.formatted(type, type, type));
        }
        ArgumentCaptor<SendNotificationRequest> captor = ArgumentCaptor.forClass(SendNotificationRequest.class);
        verify(service, times(5)).send(captor.capture(), any());
        for (int i = 0; i < types.length; i++) {
            String type = types[i];
            SendNotificationRequest req = captor.getAllValues().get(i);
            assertEquals("user-" + type, req.userId());
            assertEquals(NotificationChannel.IN_APP, req.channel());
            assertEquals("user-" + type, req.recipient());
            assertEquals("split-bill-" + type, req.templateId());
            assertNull(req.data());
            assertEquals("split-bill-" + type + "-env-" + type, req.idempotencyKey());
        }
        verify(service).send(any(SendNotificationRequest.class),
                eq("split-bill-split-bill-activated-env-split-bill-activated"));
        assertEquals(5.0, metric("split-bill-events", "success"));
        assertEquals(0.0, metric("split-bill-events", "noop"));
        assertEquals(0.0, metric("split-bill-events", "ignored"));
        assertEquals(0.0, metric("split-bill-events", "failed"));
    }

    @Test
    void splitBillMissingRecipientUserIdIgnoredNeverSend() {
        String[] types = {"split-bill-activated", "participant-added", "payment-made",
                "split-bill-completed", "payment-reminder"};
        for (String type : types) {
            consumer.onSplitBillEvent("""
                    {"id":"env-1","data":{"eventType":"%s","splitBillId":"sb1","accountId":"acc1"}}
                    """.formatted(type));
        }
        consumer.onSplitBillEvent("{\"data\":{\"eventType\":\"unknown-type\",\"recipientUserId\":\"u1\"}}");

        verify(service, never()).send(any(), any());
        // 5 known types missing recipientUserId + 1 unknown type.
        assertEquals(6.0, metric("split-bill-events", "ignored"));
        assertEquals(0.0, metric("split-bill-events", "success"));
        assertEquals(0.0, metric("split-bill-events", "noop"));
    }

    @Test
    void splitBillSendFailureCountsFailedAndWraps() {
        doThrow(new RuntimeException("db down")).when(service).send(any(), any());

        RuntimeException ex = assertThrows(RuntimeException.class, () -> consumer.onSplitBillEvent("""
                {"id":"env-1","data":{"eventType":"payment-reminder","recipientUserId":"user-1"}}
                """));

        assertEquals("Failed to process split bill event", ex.getMessage());
        assertEquals(1.0, metric("split-bill-events", "failed"));
        assertEquals(0.0, metric("split-bill-events", "success"));
    }

    @Test
    void splitBillMalformedFailedMetricWrapped() {
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> consumer.onSplitBillEvent("not-json"));
        assertEquals("Failed to process split bill event", ex.getMessage());
        assertEquals(1.0, metric("split-bill-events", "failed"));
    }

    // ---------- KYC ----------

    @Test
    void kycVerifiedHappyUserIdComponentNullRecipientResolved() {
        consumer.onKycVerified("{\"user_id\":\"kyc-user-1\",\"event_id\":\"kevt-1\"}");
        SendNotificationRequest req = sentRequest().getValue();
        assertNull(req.userId());
        assertEquals(NotificationChannel.IN_APP, req.channel());
        assertEquals("kyc-user-1", req.recipient());
        assertEquals("KYC Verification Approved", req.title());
        assertEquals("Your identity verification has been approved. Welcome to PayU!", req.body());
        assertNull(req.templateId());
        assertEquals("kyc-verified-kevt-1", req.idempotencyKey());
        verify(service).send(any(SendNotificationRequest.class), eq("kyc-verified-kevt-1"));
    }

    @Test
    void kycFallbacksAndNoGuardBothAbsentStillSends() {
        // userId fallback + top-level id fallback for event id
        consumer.onKycVerified("{\"userId\":\"fb-user\",\"id\":\"plain-1\"}");
        SendNotificationRequest req = sentRequest().getValue();
        assertEquals("fb-user", req.recipient());
        assertEquals("kyc-verified-plain-1", req.idempotencyKey());

        // empty data.user_id shadows within that call, but second call resolves top-level userId
        consumer.onKycVerified("{\"userId\":\"top-user\",\"event_id\":\"e2\",\"data\":{\"user_id\":\"\"}}");
        ArgumentCaptor<SendNotificationRequest> c = ArgumentCaptor.forClass(SendNotificationRequest.class);
        verify(service, times(2)).send(c.capture(), any());
        assertEquals("top-user", c.getAllValues().get(1).recipient());

        // both absent: still sends with recipient ""
        consumer.onKycVerified("{}");

        ArgumentCaptor<SendNotificationRequest> all = ArgumentCaptor.forClass(SendNotificationRequest.class);
        verify(service, times(3)).send(all.capture(), any());
        assertEquals("fb-user", all.getAllValues().get(0).recipient());
        assertEquals("top-user", all.getAllValues().get(1).recipient());
        assertEquals("", all.getAllValues().get(2).recipient());
        verify(service).send(all.getAllValues().get(2), null);
    }

    @Test
    void kycFailedReasonBodyAndKey() {
        consumer.onKycFailed("{\"user_id\":\"ku\",\"event_id\":\"kf-1\",\"reason\":\"blurry KTP\"}");
        SendNotificationRequest req = sentRequest().getValue();
        assertNull(req.userId());
        assertEquals("ku", req.recipient());
        assertEquals("KYC Verification Failed", req.title());
        assertEquals("Your identity verification was not approved. Reason: blurry KTP", req.body());
        assertEquals("kyc-failed-kf-1", req.idempotencyKey());
        assertEquals(1.0, metric("kyc-failed-events", "success"));
    }

    @Test
    void nullMeterRegistryStillSends() {
        consumer.meterRegistry = null;
        consumer.onWalletEvent("{\"userId\":\"u1\",\"email\":\"a@b.id\",\"balance\":\"1\"}");
        verify(service).send(any(SendNotificationRequest.class), any());
    }
}
