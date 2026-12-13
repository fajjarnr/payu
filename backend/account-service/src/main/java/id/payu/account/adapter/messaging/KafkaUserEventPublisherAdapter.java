package id.payu.account.adapter.messaging;

import id.payu.security.multitenancy.TenantContext;
import id.payu.account.domain.port.out.UserEventPublisherPort;
import id.payu.account.interfaces.dto.UserCreatedEvent;
import id.payu.outbox.service.OutboxService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Outbox-based UserEventPublisherPort (MSG-007): events persist to
 * outbox_events in the caller's transaction, then publish to Kafka asynchronously.
 */
@Component
@RequiredArgsConstructor
public class KafkaUserEventPublisherAdapter implements UserEventPublisherPort {

    private static final Logger log = LoggerFactory.getLogger(KafkaUserEventPublisherAdapter.class);

    private final OutboxService outboxService;

    private static final String AGGREGATE_TYPE = "User";
    private static final String TOPIC_USER_CREATED = "payu.account.user-created.v1";
    private static final String TOPIC_USER_UPDATED = "payu.account.user-updated.v1";

    @Override
    public void publishUserCreated(UserCreatedEvent event) {
        log.info("Creating outbox event for UserCreated: userId={}", event.userId());
        outboxService.createEvent(
                AGGREGATE_TYPE,
                event.userId().toString(),
                "UserCreated",
                buildPayload(event),
                null,
                TOPIC_USER_CREATED
        );
    }

    @Override
    public void publishUserUpdated(UserCreatedEvent event) {
        log.info("Creating outbox event for UserUpdated: userId={}", event.userId());
        outboxService.createEvent(
                AGGREGATE_TYPE,
                event.userId().toString(),
                "UserUpdated",
                buildPayload(event),
                null,
                TOPIC_USER_UPDATED
        );
    }

    private Map<String, Object> buildPayload(UserCreatedEvent event) {
        Map<String, Object> payload = new java.util.HashMap<>();
        payload.put("userId", event.userId().toString());
        payload.put("externalId", event.externalId() != null ? event.externalId() : "");
        payload.put("createdAt", event.createdAt() != null ? event.createdAt().toString() : "");
        // Tenant propagation (wallet consumer binds it): the caller's
        // tenant at publish time; 'default' when unset (never null).
        payload.put("tenantId", TenantContext.getTenantId());
        return payload;
    }
}
