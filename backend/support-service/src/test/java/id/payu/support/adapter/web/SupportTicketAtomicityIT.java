package id.payu.support.adapter.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import id.payu.support.adapter.persistence.repository.SupportTicketRepository;
import id.payu.support.application.service.SupportTicketService;
import id.payu.support.config.TestSecurityConfig;
import id.payu.support.domain.port.out.SupportTicketEventPublisherPort;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Loop 174 atomicity proof (H2 test profile): SupportTicketService.create is
 * @Transactional with the TicketCreated publish inside the same boundary —
 * a publisher failure rolls the ticket row back (no event-less ticket), and
 * success commits the row with exactly one publish. Deliberately NOT
 * @Transactional at test level (that would mask the commit/rollback).
 */
@SpringBootTest
@Import(TestSecurityConfig.class)
@ActiveProfiles("test")
class SupportTicketAtomicityIT {

    @Autowired
    private SupportTicketService ticketService;

    @Autowired
    private SupportTicketRepository ticketRepository;

    @MockitoBean
    private SupportTicketEventPublisherPort publisher;

    @Test
    void publisherFailureRollsBackTicketRow() {
        long before = ticketRepository.count();
        doThrow(new IllegalStateException("outbox down"))
                .when(publisher).publishTicketCreated(
                        ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any());

        assertThatThrownBy(() -> ticketService.create("user-atomic", Map.of("subject", "x")))
                .isInstanceOf(IllegalStateException.class);

        assertThat(ticketRepository.count()).isEqualTo(before);
    }

    @Test
    void successfulCreateCommitsRowAndPublishesOnce() {
        long before = ticketRepository.count();

        var response = ticketService.create("user-atomic-ok", Map.of("subject", "hello"));

        assertThat(ticketRepository.count()).isEqualTo(before + 1);
        assertThat(ticketRepository.findById(response.id())).isPresent();
        verify(publisher).publishTicketCreated(response.id(), "user-atomic-ok", "hello");
    }
}
