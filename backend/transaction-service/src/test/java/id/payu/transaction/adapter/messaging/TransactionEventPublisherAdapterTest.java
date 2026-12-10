package id.payu.transaction.adapter.messaging;

import id.payu.transaction.application.service.DeferredOutboxService;
import id.payu.transaction.adapter.persistence.entity.TransactionEntity;
import id.payu.transaction.domain.model.Money;
import id.payu.transaction.domain.model.TransactionStatus;
import id.payu.transaction.domain.model.TransactionType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class TransactionEventPublisherAdapterTest {

    @Mock
    private DeferredOutboxService deferredOutboxService;

    @Test
    void publishesInitiatedTransactionToVersionedDomainTopic() {
        UUID transactionId = UUID.randomUUID();
        TransactionEntity transaction = TransactionEntity.builder()
                .id(transactionId)
                .referenceNumber("TXN-TOPIC-001")
                .senderAccountId(UUID.randomUUID())
                .amount(Money.idr("100"))
                .type(TransactionType.INTERNAL_TRANSFER)
                .status(TransactionStatus.PENDING)
                .createdAt(Instant.parse("2026-08-04T00:00:00Z"))
                .build();

        new TransactionEventPublisherAdapter(deferredOutboxService, new Pacs008MessageBuilder()).publishTransactionInitiated(transaction, "user-001");

        verify(deferredOutboxService).publishAfterCommit(
                eq("TransactionEntity"),
                eq(transactionId.toString()),
                eq("TransactionInitiated"),
                argThat(envelope ->
                        envelope.get("data") instanceof java.util.Map<?, ?> data
                                && "user-001".equals(data.get("user_id"))
                                && transaction.getSenderAccountId().toString().equals(data.get("senderAccountId"))),
                eq("payu.transaction.initiated.v1"));
    }

    @Test
    void publishesPacs008XmlToVersionedClearingTopic() {
        UUID transactionId = UUID.randomUUID();
        TransactionEntity transaction = TransactionEntity.builder()
                .id(transactionId)
                .referenceNumber("TXN-PACS8-001")
                .senderAccountId(UUID.randomUUID())
                .amount(Money.idr("250000"))
                .type(TransactionType.SKN_TRANSFER)
                .status(TransactionStatus.PENDING)
                .createdAt(Instant.parse("2026-12-10T00:00:00Z"))
                .build();
        new TransactionEventPublisherAdapter(deferredOutboxService, new Pacs008MessageBuilder())
                .publishPacs008(transaction);
        verify(deferredOutboxService).publishAfterCommit(
                eq("TransactionEntity"),
                eq(transactionId.toString()),
                eq("TransactionPacs008"),
                argThat(envelope ->
                        envelope.get("data") instanceof java.util.Map<?, ?> data
                                && "TXN-PACS8-001".equals(data.get("uetr"))
                                && String.valueOf(data.get("pacs008Xml")).contains("<UETR>TXN-PACS8-001</UETR>")
                                && String.valueOf(data.get("pacs008Xml")).contains("pacs.008.001.08")),
                eq("payu.transaction.pacs008.v1"));
    }
}
