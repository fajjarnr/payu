package id.payu.wallet.adapter.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import id.payu.outbox.service.OutboxService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Characterization of WalletEventPublisherAdapter (wallet-service).
 *
 * <p>Plain instantiation with a mocked OutboxService; real CloudEventBuilder
 * runs, so envelope assertions observe genuine builder defaults
 * (specversion "1.0.2", source "/services/wallet-service",
 * datacontenttype "application/json", random UUID id, OffsetDateTime time).
 *
 * <p>Pinned irregularities (literal, do not normalize): publishBalanceChanged
 * alone uses a HashMap payload (null values tolerated, snake_case keys
 * change_amount/change_type, subject omitted when accountId null) while the
 * nine Map.of methods NPE on any null payload value before the outbox call;
 * publishEscrowSettled's amount key is "netAmount"; publishWalletCreated's
 * type/topic are wallet.created (not wallet-created); null
 * externalReferenceId/reason substitute "" (the only two guarded sites).
 * Envelope ids are random per call (parseable + distinct pinned, never equal).
 */
class WalletEventPublisherAdapterTest {

    private WalletEventPublisherAdapter adapter;
    private OutboxService outboxService;

    private static final UUID ESCROW_ID = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");

    @BeforeEach
    void setUp() {
        outboxService = mock(OutboxService.class);
        adapter = new WalletEventPublisherAdapter(outboxService);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> captureEnvelope(String aggregateType, String aggregateId,
                                                String eventType, String topic) {
        ArgumentCaptor<Map> captor = ArgumentCaptor.forClass(Map.class);
        verify(outboxService).createEvent(eq(aggregateType), eq(aggregateId), eq(eventType),
                captor.capture(), isNull(), eq(topic));
        return (Map<String, Object>) captor.getValue();
    }

    private Map<String, Object> assertEnvelope(Map<String, Object> env, String ceType, String subject) {
        assertEquals("1.0.2", env.get("specversion"));
        assertEquals("/services/wallet-service", env.get("source"));
        assertEquals(ceType, env.get("type"));
        assertEquals("application/json", env.get("datacontenttype"));
        UUID.fromString(env.get("id").toString());
        OffsetDateTime.parse(env.get("time").toString());
        if (subject != null) {
            assertEquals(subject, env.get("subject"));
        }
        assertFalse(env.containsKey("payucorrelationid"));
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) env.get("data");
        LocalDateTime.parse(data.get("timestamp").toString());
        return data;
    }

    // ---------- wallet events ----------

    @Test
    void balanceChangedHashMapPayloadSnakeCaseKeys() {
        BigDecimal newBalance = new BigDecimal("1000.00");
        BigDecimal available = new BigDecimal("900.00");
        BigDecimal change = new BigDecimal("100.00");

        adapter.publishBalanceChanged("acc-1", newBalance, available, change, "CREDIT");

        Map<String, Object> data = assertEnvelope(
                captureEnvelope("Wallet", "acc-1", "BalanceChanged", "payu.wallet.balance-changed.v1"),
                "id.payu.wallet.balance-changed", "acc-1");
        assertEquals("acc-1", data.get("accountId"));
        assertSame(newBalance, data.get("newBalance"));
        assertSame(available, data.get("availableBalance"));
        assertSame(change, data.get("change_amount"));
        assertEquals("CREDIT", data.get("change_type"));
        assertFalse(data.containsKey("changeAmount"));
    }

    @Test
    void balanceChangedNullsToleratedSubjectOmitted() {
        adapter.publishBalanceChanged(null, null, null, null, null);

        ArgumentCaptor<Map> captor = ArgumentCaptor.forClass(Map.class);
        verify(outboxService).createEvent(eq("Wallet"), isNull(), eq("BalanceChanged"),
                captor.capture(), isNull(), eq("payu.wallet.balance-changed.v1"));
        @SuppressWarnings("unchecked")
        Map<String, Object> env = (Map<String, Object>) captor.getValue();
        assertFalse(env.containsKey("subject"));
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) env.get("data");
        assertTrue(data.containsKey("newBalance"));
        assertNull(data.get("newBalance"));
        assertTrue(data.containsKey("change_amount"));
        assertNull(data.get("change_amount"));
    }

    @Test
    void balanceReservedHappyEnvelopeIdsDistinctAcrossCalls() {
        BigDecimal amount = new BigDecimal("250.00");

        adapter.publishBalanceReserved("acc-1", "res-1", amount);
        adapter.publishBalanceReserved("acc-1", "res-1", amount);

        ArgumentCaptor<Map> captor = ArgumentCaptor.forClass(Map.class);
        verify(outboxService, org.mockito.Mockito.times(2)).createEvent(
                eq("Wallet"), eq("acc-1"), eq("BalanceReserved"), captor.capture(), isNull(),
                eq("payu.wallet.balance-reserved.v1"));
        @SuppressWarnings("unchecked")
        Map<String, Object> first = (Map<String, Object>) captor.getAllValues().get(0);
        @SuppressWarnings("unchecked")
        Map<String, Object> second = (Map<String, Object>) captor.getAllValues().get(1);
        Map<String, Object> data = assertEnvelope(first, "id.payu.wallet.balance-reserved", "acc-1");
        assertEquals("acc-1", data.get("accountId"));
        assertEquals("res-1", data.get("reservationId"));
        assertSame(amount, data.get("amount"));
        assertNotEquals(first.get("id"), second.get("id"));
    }

    @Test
    void balanceReservedNullAmountNpesBeforeOutbox() {
        assertThrows(NullPointerException.class,
                () -> adapter.publishBalanceReserved("acc-1", "res-1", null));
        verify(outboxService, never()).createEvent(any(), any(), any(), any(), any(), any());
    }

    @Test
    void reservationCommittedHappy() {
        BigDecimal amount = new BigDecimal("250.00");

        adapter.publishReservationCommitted("acc-1", "res-1", amount);

        Map<String, Object> data = assertEnvelope(
                captureEnvelope("Wallet", "acc-1", "ReservationCommitted", "payu.wallet.reservation-committed.v1"),
                "id.payu.wallet.reservation-committed", "acc-1");
        assertEquals("acc-1", data.get("accountId"));
        assertEquals("res-1", data.get("reservationId"));
        assertSame(amount, data.get("amount"));
    }

    @Test
    void reservationReleasedHappy() {
        BigDecimal amount = new BigDecimal("250.00");

        adapter.publishReservationReleased("acc-1", "res-1", amount);

        Map<String, Object> data = assertEnvelope(
                captureEnvelope("Wallet", "acc-1", "ReservationReleased", "payu.wallet.reservation-released.v1"),
                "id.payu.wallet.reservation-released", "acc-1");
        assertEquals("acc-1", data.get("accountId"));
        assertEquals("res-1", data.get("reservationId"));
        assertSame(amount, data.get("amount"));
    }

    @Test
    void walletCreatedTypeAndTopicAreCreatedNotWalletCreated() {
        adapter.publishWalletCreated("acc-1", "wallet-9");

        Map<String, Object> data = assertEnvelope(
                captureEnvelope("Wallet", "acc-1", "WalletCreated", "payu.wallet.created.v1"),
                "id.payu.wallet.created", "acc-1");
        assertEquals("acc-1", data.get("accountId"));
        assertEquals("wallet-9", data.get("walletId"));
    }

    @Test
    void outboxThrowPropagatesSameInstanceWallet() {
        RuntimeException boom = new RuntimeException("outbox down");
        doThrow(boom).when(outboxService).createEvent(any(), any(), any(), any(), any(), any());

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> adapter.publishBalanceReserved("acc-1", "res-1", new BigDecimal("1.00")));
        assertSame(boom, thrown);
    }

    // ---------- escrow events ----------

    @Test
    void escrowHeldHappyAndNullExternalReferenceBecomesEmpty() {
        BigDecimal amount = new BigDecimal("500000.00");

        adapter.publishEscrowHeld(ESCROW_ID, "buyer-1", "seller-1", "partner-1", amount, "IDR", "ext-1");
        Map<String, Object> data = assertEnvelope(
                captureEnvelope("Escrow", ESCROW_ID.toString(), "EscrowHeld", "payu.wallet.escrow-held.v1"),
                "id.payu.escrow.held", ESCROW_ID.toString());
        assertEquals(ESCROW_ID.toString(), data.get("escrowId"));
        assertEquals("buyer-1", data.get("buyerAccountId"));
        assertEquals("seller-1", data.get("sellerAccountId"));
        assertEquals("partner-1", data.get("partnerId"));
        assertSame(amount, data.get("amount"));
        assertEquals("IDR", data.get("currency"));
        assertEquals("ext-1", data.get("externalReferenceId"));

        adapter.publishEscrowHeld(ESCROW_ID, "buyer-1", "seller-1", "partner-1", amount, "IDR", null);
        ArgumentCaptor<Map> captor = ArgumentCaptor.forClass(Map.class);
        verify(outboxService, org.mockito.Mockito.times(2)).createEvent(any(), any(), eq("EscrowHeld"),
                captor.capture(), any(), any());
        @SuppressWarnings("unchecked")
        Map<String, Object> second = (Map<String, Object>) captor.getAllValues().get(1);
        @SuppressWarnings("unchecked")
        Map<String, Object> secondData = (Map<String, Object>) second.get("data");
        assertEquals("", secondData.get("externalReferenceId"));
    }

    @Test
    void escrowReleasedHappy() {
        BigDecimal amount = new BigDecimal("500000.00");

        adapter.publishEscrowReleased(ESCROW_ID, "partner-1", amount, "IDR");

        Map<String, Object> data = assertEnvelope(
                captureEnvelope("Escrow", ESCROW_ID.toString(), "EscrowReleased", "payu.wallet.escrow-released.v1"),
                "id.payu.escrow.released", ESCROW_ID.toString());
        assertEquals(ESCROW_ID.toString(), data.get("escrowId"));
        assertEquals("partner-1", data.get("partnerId"));
        assertSame(amount, data.get("amount"));
        assertEquals("IDR", data.get("currency"));
    }

    @Test
    void escrowSettledPayloadKeyIsNetAmountNotAmount() {
        BigDecimal net = new BigDecimal("490000.00");

        adapter.publishEscrowSettled(ESCROW_ID, "seller-1", "partner-1", net, "IDR");

        Map<String, Object> data = assertEnvelope(
                captureEnvelope("Escrow", ESCROW_ID.toString(), "EscrowSettled", "payu.wallet.escrow-settled.v1"),
                "id.payu.escrow.settled", ESCROW_ID.toString());
        assertEquals("seller-1", data.get("sellerAccountId"));
        assertEquals(ESCROW_ID.toString(), data.get("escrowId"));
        assertEquals("partner-1", data.get("partnerId"));
        assertEquals("IDR", data.get("currency"));
        assertSame(net, data.get("netAmount"));
        assertFalse(data.containsKey("amount"));
    }

    @Test
    void escrowRefundedHappyAndNullReasonBecomesEmpty() {
        BigDecimal amount = new BigDecimal("500000.00");

        adapter.publishEscrowRefunded(ESCROW_ID, "buyer-1", "partner-1", amount, "IDR", "buyer-cancelled");
        Map<String, Object> data = assertEnvelope(
                captureEnvelope("Escrow", ESCROW_ID.toString(), "EscrowRefunded", "payu.wallet.escrow-refunded.v1"),
                "id.payu.escrow.refunded", ESCROW_ID.toString());
        assertEquals("buyer-1", data.get("buyerAccountId"));
        assertEquals(ESCROW_ID.toString(), data.get("escrowId"));
        assertEquals("partner-1", data.get("partnerId"));
        assertSame(amount, data.get("amount"));
        assertEquals("IDR", data.get("currency"));
        assertEquals("buyer-cancelled", data.get("reason"));

        adapter.publishEscrowRefunded(ESCROW_ID, "buyer-1", "partner-1", amount, "IDR", null);
        ArgumentCaptor<Map> captor = ArgumentCaptor.forClass(Map.class);
        verify(outboxService, org.mockito.Mockito.times(2)).createEvent(any(), any(), eq("EscrowRefunded"),
                captor.capture(), any(), any());
        @SuppressWarnings("unchecked")
        Map<String, Object> second = (Map<String, Object>) captor.getAllValues().get(1);
        @SuppressWarnings("unchecked")
        Map<String, Object> secondData = (Map<String, Object>) second.get("data");
        assertEquals("", secondData.get("reason"));
    }

    @Test
    void escrowExpiredHappy() {
        BigDecimal amount = new BigDecimal("500000.00");

        adapter.publishEscrowExpired(ESCROW_ID, "partner-1", amount, "IDR");

        Map<String, Object> data = assertEnvelope(
                captureEnvelope("Escrow", ESCROW_ID.toString(), "EscrowExpired", "payu.wallet.escrow-expired.v1"),
                "id.payu.escrow.expired", ESCROW_ID.toString());
        assertEquals(ESCROW_ID.toString(), data.get("escrowId"));
        assertEquals("partner-1", data.get("partnerId"));
        assertSame(amount, data.get("amount"));
        assertEquals("IDR", data.get("currency"));
    }

    @Test
    void escrowNullIdNpesAtToStringBeforeOutbox() {
        assertThrows(NullPointerException.class,
                () -> adapter.publishEscrowReleased(null, "partner-1", new BigDecimal("1.00"), "IDR"));
        verify(outboxService, never()).createEvent(any(), any(), any(), any(), any(), any());
    }

    @Test
    void outboxThrowPropagatesSameInstanceEscrow() {
        RuntimeException boom = new RuntimeException("outbox down");
        doThrow(boom).when(outboxService).createEvent(any(), any(), any(), any(), any(), any());

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> adapter.publishEscrowReleased(ESCROW_ID, "partner-1", new BigDecimal("1.00"), "IDR"));
        assertSame(boom, thrown);
    }
}
