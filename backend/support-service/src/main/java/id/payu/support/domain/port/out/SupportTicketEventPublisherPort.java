package id.payu.support.domain.port.out;

import java.util.UUID;

/**
 * Outbound port for ticket lifecycle events (loop 174).
 * Called inside SupportTicketService.create's transaction so the ticket row
 * and its outbox event commit — or roll back — atomically.
 */
public interface SupportTicketEventPublisherPort {

    void publishTicketCreated(UUID ticketId, String userId, String subject);
}
