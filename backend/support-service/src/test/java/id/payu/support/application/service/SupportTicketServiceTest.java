package id.payu.support.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.support.domain.model.SupportTicket;
import id.payu.support.domain.port.out.SupportTicketEventPublisherPort;
import id.payu.support.domain.port.out.SupportTicketRepositoryPort;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Loop 174 pins: create() saves the ticket AND publishes TicketCreated
 * inside the same service call (transactional boundary on the method), so a
 * publisher failure propagates instead of leaving a committed ticket with
 * no event. Subject contract preserved: raw-body subject ("" if absent),
 * not the domain default.
 */
class SupportTicketServiceTest {

    private static final UUID TICKET_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    private SupportTicketRepositoryPort repo;
    private SupportTicketEventPublisherPort publisher;
    private SupportTicketService service;

    @BeforeEach
    void setUp() {
        repo = mock(SupportTicketRepositoryPort.class);
        publisher = mock(SupportTicketEventPublisherPort.class);
        when(repo.save(any(SupportTicket.class))).thenAnswer(inv -> {
            SupportTicket ticket = inv.getArgument(0);
            ticket.setId(TICKET_ID);
            return ticket;
        });
        service = new SupportTicketService(repo, publisher);
    }

    @Test
    void createPublishesTicketCreatedWithSavedIdAndRawSubject() {
        var response = service.create("user-1", Map.of("subject", "Cannot login"));

        verify(publisher).publishTicketCreated(TICKET_ID, "user-1", "Cannot login");
        assertThat(response.id()).isEqualTo(TICKET_ID);
        assertThat(response.subject()).isEqualTo("Cannot login");
    }

    @Test
    void createMissingSubjectPublishesEmptySubjectButDefaultsDomainSubject() {
        var response = service.create("user-1", Map.of());

        verify(publisher).publishTicketCreated(TICKET_ID, "user-1", "");
        assertThat(response.subject()).isEqualTo("No subject");
    }

    @Test
    void publisherFailurePropagatesOutOfCreate() {
        org.mockito.Mockito.doThrow(new IllegalStateException("outbox down"))
                .when(publisher).publishTicketCreated(any(), any(), any());

        assertThatThrownBy(() -> service.create("user-1", Map.of("subject", "x")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("outbox down");
    }
}
