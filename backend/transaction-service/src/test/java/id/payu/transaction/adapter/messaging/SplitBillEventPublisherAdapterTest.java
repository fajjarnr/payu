package id.payu.transaction.adapter.messaging;

import id.payu.outbox.service.OutboxService;
import id.payu.transaction.adapter.persistence.entity.SplitBillEntity;
import id.payu.transaction.adapter.persistence.entity.SplitBillParticipantEntity;
import id.payu.transaction.domain.model.ParticipantStatus;
import id.payu.transaction.domain.model.SplitStatus;
import id.payu.transaction.domain.model.SplitType;
import id.payu.transaction.domain.port.out.AccountServicePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * SPLITBILL-NOTIFY-WIREUP-001: the outbox payload must carry a resolvable
 * recipientUserId (account -> user via AccountServicePort) plus the title and
 * currency the notification consumer renders. Resolution failure is fail-open:
 * the financial operation must not fail because account-service is unreachable.
 */
class SplitBillEventPublisherAdapterTest {

    private static final String TOPIC = "payu.transaction";
    private static final UUID BILL_ID = UUID.randomUUID();
    private static final UUID CREATOR_ACCOUNT = UUID.randomUUID();
    private static final UUID PARTICIPANT_ACCOUNT = UUID.randomUUID();

    private OutboxService outboxService;
    private AccountServicePort accountServicePort;
    private SplitBillEventPublisherAdapter adapter;
    private SplitBillEntity bill;
    private SplitBillParticipantEntity participant;

    @BeforeEach
    void setUp() {
        outboxService = mock(OutboxService.class);
        accountServicePort = mock(AccountServicePort.class);
        adapter = new SplitBillEventPublisherAdapter(outboxService, accountServicePort);

        participant = SplitBillParticipantEntity.builder()
                .id(UUID.randomUUID())
                .splitBillId(BILL_ID)
                .accountId(PARTICIPANT_ACCOUNT)
                .accountNumber("0987654321")
                .accountName("Debtor")
                .amountOwed(new BigDecimal("150000.0000"))
                .amountPaid(BigDecimal.ZERO)
                .status(ParticipantStatus.PENDING)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();

        bill = SplitBillEntity.builder()
                .id(BILL_ID)
                .referenceNumber("SPL-0000000000000001")
                .creatorAccountId(CREATOR_ACCOUNT)
                .totalAmount(new BigDecimal("300000.0000"))
                .currency("IDR")
                .title("Team lunch")
                .splitType(SplitType.EQUAL)
                .status(SplitStatus.ACTIVE)
                .participants(List.of(participant))
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> capturePayload(String eventType, String topic) {
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(outboxService).createEvent(eq("SplitBillEntity"), eq(BILL_ID.toString()), eq(eventType),
                captor.capture(), isNull(), eq(topic));
        return captor.getValue();
    }

    @Test
    void participantAddedNotifiesCreatorWithTitleAndCurrency() {
        when(accountServicePort.getUserIdByAccountId(CREATOR_ACCOUNT)).thenReturn(Optional.of("user-creator"));

        adapter.publishParticipantAdded(bill, participant);

        Map<String, Object> payload = capturePayload("ParticipantAdded", TOPIC + ".participant-added.v1");
        assertThat(payload).containsEntry("recipientUserId", "user-creator");
        assertThat(payload).containsEntry("creatorAccountId", CREATOR_ACCOUNT.toString());
        assertThat(payload).containsEntry("currency", "IDR");
        assertThat(payload).containsEntry("title", "Team lunch");
        assertThat(payload).containsEntry("accountId", PARTICIPANT_ACCOUNT.toString());
    }

    @Test
    void paymentMadeNotifiesCreatorWithTitleAndCurrency() {
        when(accountServicePort.getUserIdByAccountId(CREATOR_ACCOUNT)).thenReturn(Optional.of("user-creator"));

        adapter.publishPaymentMade(bill, participant, new BigDecimal("75000.0000"));

        Map<String, Object> payload = capturePayload("PaymentMade", TOPIC + ".payment-made.v1");
        assertThat(payload).containsEntry("recipientUserId", "user-creator");
        assertThat(payload).containsEntry("creatorAccountId", CREATOR_ACCOUNT.toString());
        assertThat(payload).containsEntry("paymentAmount", new BigDecimal("75000.0000"));
        assertThat(payload).containsEntry("currency", "IDR");
        assertThat(payload).containsEntry("title", "Team lunch");
    }

    @Test
    void completedNotifiesCreatorWithTitleAndCurrency() {
        when(accountServicePort.getUserIdByAccountId(CREATOR_ACCOUNT)).thenReturn(Optional.of("user-creator"));

        adapter.publishSplitBillCompleted(bill);

        Map<String, Object> payload = capturePayload("SplitBillCompleted", TOPIC + ".split-bill-completed.v1");
        assertThat(payload).containsEntry("recipientUserId", "user-creator");
        assertThat(payload).containsEntry("creatorAccountId", CREATOR_ACCOUNT.toString());
        assertThat(payload).containsEntry("currency", "IDR");
        assertThat(payload).containsEntry("title", "Team lunch");
    }

    @Test
    void paymentReminderNotifiesDebtorNotCreator() {
        when(accountServicePort.getUserIdByAccountId(PARTICIPANT_ACCOUNT)).thenReturn(Optional.of("user-debtor"));
        when(accountServicePort.getUserIdByAccountId(CREATOR_ACCOUNT)).thenReturn(Optional.of("user-creator"));

        adapter.publishSplitBillPaymentReminder(bill, participant);

        Map<String, Object> payload = capturePayload("PaymentReminder", TOPIC + ".payment-reminder.v1");
        assertThat(payload).containsEntry("recipientUserId", "user-debtor");
        assertThat(payload).containsEntry("currency", "IDR");
        assertThat(payload).containsEntry("title", "Team lunch");
    }

    @Test
    void activatedEmitsOneEventPerResolvableParticipant() {
        UUID secondAccount = UUID.randomUUID();
        SplitBillParticipantEntity second = SplitBillParticipantEntity.builder()
                .id(UUID.randomUUID())
                .splitBillId(BILL_ID)
                .accountId(secondAccount)
                .accountName("Second")
                .amountOwed(new BigDecimal("150000.0000"))
                .amountPaid(BigDecimal.ZERO)
                .status(ParticipantStatus.PENDING)
                .build();
        bill.setParticipants(List.of(participant, second));
        when(accountServicePort.getUserIdByAccountId(PARTICIPANT_ACCOUNT)).thenReturn(Optional.of("user-1"));
        when(accountServicePort.getUserIdByAccountId(secondAccount)).thenReturn(Optional.of("user-2"));

        adapter.publishSplitBillActivated(bill);

        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(outboxService, times(2)).createEvent(eq("SplitBillEntity"), eq(BILL_ID.toString()),
                eq("SplitBillActivated"), captor.capture(), isNull(), eq(TOPIC + ".split-bill-activated.v1"));
        assertThat(captor.getAllValues())
                .extracting(p -> p.get("recipientUserId"))
                .containsExactly("user-1", "user-2");
        for (Map<String, Object> payload : captor.getAllValues()) {
            assertThat(payload).containsEntry("currency", "IDR");
            assertThat(payload).containsEntry("title", "Team lunch");
            assertThat(payload).containsEntry("splitBillId", BILL_ID.toString());
        }
    }

    @Test
    void unresolvedRecipientIsFailOpenWithoutRecipientField() {
        when(accountServicePort.getUserIdByAccountId(CREATOR_ACCOUNT)).thenReturn(Optional.empty());

        adapter.publishSplitBillCompleted(bill);

        Map<String, Object> payload = capturePayload("SplitBillCompleted", TOPIC + ".split-bill-completed.v1");
        assertThat(payload).doesNotContainKey("recipientUserId");
        assertThat(payload).containsEntry("currency", "IDR");
        assertThat(payload).containsEntry("title", "Team lunch");
    }

    @Test
    void resolutionFailureIsFailOpenAndEventStillPublished() {
        when(accountServicePort.getUserIdByAccountId(CREATOR_ACCOUNT))
                .thenThrow(new RuntimeException("account-service unavailable"));

        assertThatCode(() -> adapter.publishPaymentMade(bill, participant, new BigDecimal("1.0000")))
                .doesNotThrowAnyException();

        Map<String, Object> payload = capturePayload("PaymentMade", TOPIC + ".payment-made.v1");
        assertThat(payload).doesNotContainKey("recipientUserId");
        assertThat(payload).containsEntry("creatorAccountId", CREATOR_ACCOUNT.toString());
    }

    @Test
    void activatedWithNoResolvedRecipientStillEmitsEventWithoutRecipientField() {
        // Existing participant lists may be empty/null in legacy rows.
        bill.setParticipants(List.of(participant));
        when(accountServicePort.getUserIdByAccountId(any())).thenReturn(Optional.empty());

        assertThatCode(() -> adapter.publishSplitBillActivated(bill)).doesNotThrowAnyException();

        Map<String, Object> payload = capturePayload("SplitBillActivated", TOPIC + ".split-bill-activated.v1");
        assertThat(payload).doesNotContainKey("recipientUserId");
        // Empty list is explicit: no participant payload from legacy rows.
        assertThat(payload).containsEntry("title", "Team lunch");
    }
}
