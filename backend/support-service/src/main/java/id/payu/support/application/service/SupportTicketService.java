package id.payu.support.application.service;

import id.payu.security.multitenancy.TenantContext;
import id.payu.support.domain.model.SupportTicket;
import id.payu.support.domain.port.out.SupportTicketEventPublisherPort;
import id.payu.support.domain.port.out.SupportTicketRepositoryPort;
import id.payu.support.interfaces.dto.SupportTicketResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Map;

@Service
public class SupportTicketService {
    private final SupportTicketRepositoryPort repo;
    private final SupportTicketEventPublisherPort publisher;
    public SupportTicketService(SupportTicketRepositoryPort repo, SupportTicketEventPublisherPort publisher) {
        this.repo = repo;
        this.publisher = publisher;
    }
    // Loop 174: ticket row + TicketCreated outbox event commit atomically
    // (OutboxService.createEvent joins this tx, REQUIRED propagation) — a
    // publish failure rolls back the ticket instead of stranding it event-less.
    @Transactional
    public SupportTicketResponse create(String userId, Map<String,String> body) {
        SupportTicket d = new SupportTicket();
        d.setUserId(userId);
        // Canonical tenant from context (filter/gateway header, else
        // 'default'): hardcoding 'payu' violated the RLS WITH CHECK for
        // default-context callers and stranded their tickets invisibly.
        d.setTenantId(TenantContext.getTenantId());
        d.setSubject(body.getOrDefault("subject","No subject"));
        d.setDescription(body.getOrDefault("description",""));
        d.setCategory(body.getOrDefault("category","OTHER"));
        d.setPriority(body.getOrDefault("priority","MEDIUM"));
        d.setStatus("OPEN");
        SupportTicket saved = repo.save(d);
        publisher.publishTicketCreated(saved.getId(), userId, body.getOrDefault("subject", ""));
        return toResponse(saved);
    }
    // RLS-DECLARED-QUERY-TX-001: without this tx the derived queries run
    // in autocommit, SET LOCAL is skipped, and FORCE RLS returns empty.
    @Transactional(readOnly = true)
    public List<SupportTicketResponse> list(String userId, String status) {
        List<SupportTicket> list = status == null ? repo.findByUserId(userId) : repo.findByUserIdAndStatus(userId, status);
        return list.stream().map(this::toResponse).toList();
    }
    private SupportTicketResponse toResponse(SupportTicket d){
        return new SupportTicketResponse(d.getId(), d.getTenantId(), d.getUserId(), d.getSubject(), d.getDescription(), d.getCategory(), d.getPriority(), d.getStatus(), d.getAssignedTo(), d.getCreatedAt(), d.getUpdatedAt(), d.getResolvedAt());
    }
}
