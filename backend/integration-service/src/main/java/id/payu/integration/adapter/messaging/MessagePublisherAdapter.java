package id.payu.integration.adapter.messaging;

import id.payu.integration.application.port.out.MessagePublisherPort;
import id.payu.integration.domain.model.IntegrationMessage;
import id.payu.outbox.service.OutboxService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.apache.camel.ProducerTemplate;

import java.util.HashMap;
import java.util.Map;

/**
 * Adapter for publishing messages to external systems.
 * Implements MessagePublisherPort for Kafka, gRPC, and HTTP.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class MessagePublisherAdapter implements MessagePublisherPort {

    private final OutboxService outboxService;
    private final RestTemplate restTemplate;
    private final ProducerTemplate producerTemplate;

    @Override
    public void publishToKafka(String topic, IntegrationMessage message) {
        log.debug("Publishing message {} to Kafka topic via Outbox: {}", message.getMessageId(), topic);
        try {
            Map<String, Object> payloadMap = new HashMap<>();
            payloadMap.put("messageId", message.getMessageId());
            payloadMap.put("type", message.getType());
            payloadMap.put("status", message.getStatus());
            payloadMap.put("payload", message.getTransformedPayload() != null ? message.getTransformedPayload() : message.getRawPayload());

            outboxService.createEvent(
                "IntegrationMessage",
                message.getMessageId(),
                message.getType() != null ? message.getType().name() : "IntegrationMessagePublished",
                payloadMap,
                null,
                topic
            );
            log.info("Created outbox event for integration message: {}", message.getMessageId());
        } catch (Exception e) {
            log.error("Error publishing integration message to outbox", e);
            throw new MessagePublishException("Outbox publish failed", e);
        }
    }

    @Override
    public void publishEvent(String aggregateType, String aggregateId, String eventType,
                             Map<String, Object> payload, String topic) {
        outboxService.createEvent(aggregateType, aggregateId, eventType, payload, null, topic);
    }

    @Override
    public String sendHttp(String url, String payload) {
        log.debug("Sending HTTP request to: {}", url);
        try {
            // Loop 171: null body (204/empty) coalesces to "" — callers treat
            // the return value as a present string, never null.
            String body = restTemplate.postForObject(url, payload, String.class);
            return body != null ? body : "";
        } catch (Exception e) {
            log.error("HTTP request failed", e);
            throw new MessagePublishException("HTTP request failed", e);
        }
    }

    @Override
    public String routeInternal(String routeId, IntegrationMessage message, Map<String, Object> headers) {
        log.debug("Routing message {} to internal route: {}", message.getMessageId(), routeId);
        try {
            // Loop 171: port contract promises "empty string otherwise" — the
            // unchecked Camel cast yields null for empty bodies; coalesce here
            // (the contract-owning layer) instead of leaking null downstream.
            String body = (headers == null || headers.isEmpty())
                    ? producerTemplate.requestBody(routeId, message, String.class)
                    : producerTemplate.requestBodyAndHeaders(routeId, message, headers, String.class);
            return body != null ? body : "";
        } catch (Exception e) {
            log.error("Internal route {} dispatch failed for message {}", routeId, message.getMessageId(), e);
            throw new MessagePublishException("Internal route dispatch failed: " + routeId, e);
        }
    }

    public static class MessagePublishException extends RuntimeException {
        public MessagePublishException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
