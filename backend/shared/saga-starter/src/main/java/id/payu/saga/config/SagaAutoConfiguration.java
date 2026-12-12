package id.payu.saga.config;

import id.payu.outbox.service.OutboxService;
import id.payu.saga.repository.SagaRepository;
import id.payu.saga.service.SagaMonitorService;
import id.payu.saga.service.SagaRecoveryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * Auto-configuration for saga pattern support.
 * Automatically configures saga infrastructure when the starter is added to the classpath.
 */
@Slf4j
@AutoConfiguration
@EnableConfigurationProperties(SagaProperties.class)
@ConditionalOnProperty(prefix = "payu.saga", name = "enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnClass(SagaRepository.class)
@ComponentScan(basePackages = "id.payu.saga")
@EntityScan(basePackages = "id.payu.saga.entity")
@EnableJpaRepositories(basePackages = "id.payu.saga.repository")
public class SagaAutoConfiguration {

    private final SagaProperties properties;

    public SagaAutoConfiguration(SagaProperties properties) {
        this.properties = properties;
        log.info("Saga pattern support auto-configured with properties: {}", properties);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "payu.saga", name = "monitoring-enabled", havingValue = "true", matchIfMissing = true)
    public SagaMonitorService sagaMonitorService(SagaRepository sagaRepository) {
        return new SagaMonitorService(sagaRepository, properties);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "payu.saga", name = "compensation-enabled", havingValue = "true", matchIfMissing = true)
    public SagaRecoveryService sagaRecoveryService(SagaRepository sagaRepository) {
        return new SagaRecoveryService(sagaRepository, properties);
    }

    /**
     * Saga event publisher bean (AUDIT-048: routes through outbox-starter, not direct KafkaTemplate.send).
     */
    // SAGA-KAFKA-CONDITION-001 fixed: vestigial @ConditionalOnClass(KafkaTemplate)
    // removed — publisher routes through OutboxService only (AUDIT-048) and
    // spring-kafka is a compile dependency, so the condition was always true.
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "payu.saga", name = "events-enabled", havingValue = "true", matchIfMissing = true)
    public SagaEventPublisher sagaEventPublisher(OutboxService outboxService) {
        return new SagaEventPublisher(outboxService, properties);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "payu.saga", name = "cleanup-enabled", havingValue = "true", matchIfMissing = true)
    public SagaCleanupService sagaCleanupService(SagaRepository sagaRepository) {
        return new SagaCleanupService(sagaRepository, properties);
    }

    @Bean
    public SagaConfigurationValidator sagaConfigurationValidator() {
        return new SagaConfigurationValidator(properties);
    }

    /**
     * Inner class for event publishing.
     *
     * <p>AUDIT-048 fix: events are routed through {@link OutboxService} (Rule #4)
     * so they survive Kafka outages and gain replay semantics. The publisher
     * is no longer responsible for direct {@code KafkaTemplate.send()} calls.</p>
     */
    @RequiredArgsConstructor
    public static class SagaEventPublisher {
        private final OutboxService outboxService;
        private final SagaProperties properties;

        public void publishSagaEvent(String sagaId, String eventType, Object payload) {
            if (properties.isEventsEnabled()) {
                outboxService.createEvent(
                    "Saga",
                    sagaId,
                    eventType,
                    Map.of(
                        "sagaId", sagaId,
                        "eventType", eventType,
                        "payload", payload
                    ),
                    null,
                    properties.getEventTopic()
                );
            }
        }
    }

    @RequiredArgsConstructor
    public static class SagaCleanupService {
        private final SagaRepository sagaRepository;
        private final SagaProperties properties;

        @org.springframework.scheduling.annotation.Scheduled(cron = "${payu.saga.cleanup-schedule:0 0 2 * * ?}")
        @Transactional
        public void cleanupOldSagas() {
            if (properties.isCleanupEnabled()) {
                java.time.Instant threshold = java.time.Instant.now().minus(properties.getRetentionPeriod());
                int deleted = sagaRepository.deleteOldCompletedSagas(threshold);
                log.info("Cleaned up {} old completed saga instances", deleted);
            }
        }
    }

    @RequiredArgsConstructor
    public static class SagaConfigurationValidator {
        private final SagaProperties properties;

        @jakarta.annotation.PostConstruct
        public void validate() {
            if (properties.getDefaultMaxRetries() < 0) {
                throw new IllegalArgumentException("Saga defaultMaxRetries must be >= 0");
            }
            if (properties.getDefaultTimeout() == null || properties.getDefaultTimeout().isNegative() || properties.getDefaultTimeout().isZero()) {
                throw new IllegalArgumentException("Saga defaultTimeout must be positive");
            }
            log.info("Saga configuration validated successfully");
        }
    }
}
