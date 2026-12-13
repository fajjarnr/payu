package id.payu.notification.integration;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import org.testcontainers.kafka.ConfluentKafkaContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.util.Map;

/**
 * Loop 40 (NOTIFICATION-KAFKA-PROFILE-001): starts the Kafka broker BEFORE
 * the Quarkus app boots and returns {@code kafka.bootstrap.servers} as a
 * config override — the documented Quarkus pattern for Testcontainers Kafka.
 *
 * <p>Replaces the previous wiring where {@code KafkaIntegrationTestProfile}
 * set {@code kafka.bootstrap.servers=${kafka.bootstrap.servers}} (a
 * self-reference nothing substituted, causing SRCFG00025 at boot) and the
 * test class's {@code @Container} started too late to feed app config.
 * Tests must call the static accessors at test time, never cache the
 * container at class-load time (it is null until {@code start()} runs).
 */
public class NotificationKafkaTestResource implements QuarkusTestResourceLifecycleManager {

    private static ConfluentKafkaContainer kafka;

    public static String bootstrapServers() {
        return kafka.getBootstrapServers();
    }

    public static boolean isRunning() {
        return kafka != null && kafka.isRunning();
    }

    @Override
    public synchronized Map<String, String> start() {
        if (kafka == null || !kafka.isRunning()) {
            kafka = new ConfluentKafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.5.0"))
                    .withStartupTimeout(Duration.ofSeconds(120));
            kafka.start();
        }
        return Map.of("kafka.bootstrap.servers", kafka.getBootstrapServers());
    }

    @Override
    public void stop() {
        if (kafka != null) {
            kafka.stop();
            kafka = null;
        }
    }
}
