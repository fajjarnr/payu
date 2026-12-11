package id.payu.investment.adapter.messaging;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import id.payu.investment.interfaces.dto.InvestmentEvent;
import id.payu.outbox.service.OutboxService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Characterization of KafkaInvestmentEventPublisherAdapter (investment-service).
 *
 * <p>Despite the name, the adapter publishes via OutboxService (transactional
 * outbox, MSG-011) — no KafkaTemplate is involved. Each publish delegates to
 * the 6-arg createEventFromObject with aggregate "Investment", aggregateId =
 * event.id().toString(), literal event type and topic, the SAME event
 * instance, and null headers/metadata. A null event NPEs at the log-line
 * argument evaluation; a null event.id() NPEs at toString() — in both cases
 * the outbox is never touched.
 */
@ExtendWith(MockitoExtension.class)
class KafkaInvestmentEventPublisherAdapterTest {

    private KafkaInvestmentEventPublisherAdapter adapter;
    private OutboxService outboxService;

    @BeforeEach
    void setUp() {
        outboxService = mock(OutboxService.class);
        adapter = new KafkaInvestmentEventPublisherAdapter(outboxService);
    }

    private InvestmentEvent event(UUID id) {
        return new InvestmentEvent(id, "user-1", "INVESTMENT", "GOLD", new BigDecimal("100.00"),
                "COMPLETED", LocalDateTime.of(2026, 3, 1, 10, 0));
    }

    @Test
    void publishCreatedDelegatesExactArgs() {
        UUID id = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");
        InvestmentEvent event = event(id);

        adapter.publishInvestmentCreated(event);

        verify(outboxService).createEventFromObject(
                eq("Investment"),
                eq(id.toString()),
                eq("InvestmentCreated"),
                same(event),
                isNull(),
                eq("payu.investment.created.v1"));
    }

    @Test
    void publishCompletedDelegatesExactArgs() {
        UUID id = UUID.randomUUID();
        InvestmentEvent event = event(id);

        adapter.publishInvestmentCompleted(event);

        verify(outboxService).createEventFromObject(
                eq("Investment"),
                eq(id.toString()),
                eq("InvestmentCompleted"),
                same(event),
                isNull(),
                eq("payu.investment.completed.v1"));
    }

    @Test
    void publishFailedDelegatesExactArgs() {
        UUID id = UUID.randomUUID();
        InvestmentEvent event = event(id);

        adapter.publishInvestmentFailed(event);

        verify(outboxService).createEventFromObject(
                eq("Investment"),
                eq(id.toString()),
                eq("InvestmentFailed"),
                same(event),
                isNull(),
                eq("payu.investment.failed.v1"));
    }

    @Test
    void nullEventNpesOutboxNever() {
        assertThrows(NullPointerException.class, () -> adapter.publishInvestmentCreated(null));

        verify(outboxService, never()).createEventFromObject(
                anyString(), anyString(), anyString(), any(), any(), anyString());
    }

    @Test
    void nullEventIdNpesOutboxNever() {
        InvestmentEvent event = event(null);

        assertThrows(NullPointerException.class, () -> adapter.publishInvestmentCreated(event));

        verify(outboxService, never()).createEventFromObject(
                anyString(), anyString(), anyString(), any(), any(), anyString());
    }
}
