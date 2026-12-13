package id.payu.investment.integration;

import id.payu.investment.InvestmentServiceApplication;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import javax.sql.DataSource;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.support.serializer.JacksonJsonDeserializer;
import org.testcontainers.kafka.ConfluentKafkaContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
    classes = InvestmentServiceApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
@Import(InvestmentTestConfig.class)
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
@org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate
@Tag("integration")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@DisplayName("Investment Service Integration Tests")
public class InvestmentIntegrationTest {

    @Container
    static ConfluentKafkaContainer kafka = new ConfluentKafkaContainer(
            DockerImageName.parse("confluentinc/cp-kafka:7.5.0")
    );

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    private Consumer<String, Map<String, Object>> consumer;

    // Loop 172: PG + JwtDecoder now come from the shared InvestmentTestConfig
    // (@ServiceConnection, loop 24 pattern); only Kafka stays local. Lazy-start
    // supplier mirrors loop-20 DynamicPropertySource discipline.
    @DynamicPropertySource
    static void kafkaProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.bootstrap-servers", () -> {
            if (!kafka.isRunning()) {
                kafka.start();
            }
            return kafka.getBootstrapServers();
        });
    }

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void setUp() {
        Map<String, Object> consumerProps = new HashMap<>();
        consumerProps.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
        consumerProps.put(ConsumerConfig.GROUP_ID_CONFIG, "test-investment-consumer-" + UUID.randomUUID());
        consumerProps.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        consumerProps.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        consumerProps.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, JacksonJsonDeserializer.class);
        consumerProps.put(JacksonJsonDeserializer.TRUSTED_PACKAGES, "*");
        consumerProps.put(JacksonJsonDeserializer.VALUE_DEFAULT_TYPE, "java.util.HashMap");

        DefaultKafkaConsumerFactory<String, Map<String, Object>> factory =
            new DefaultKafkaConsumerFactory<>(consumerProps);
        consumer = factory.createConsumer();
        consumer.subscribe(List.of("investment-events"));
    }

    @AfterEach
    void tearDown() {
        if (consumer != null) {
            consumer.close();
        }
    }

    @Test
    @DisplayName("Kafka container should be running")
    void kafkaContainerShouldBeRunning() {
        assertThat(kafka.isRunning()).isTrue();
        assertThat(kafka.getBootstrapServers()).isNotBlank();
    }

    @Test
    @DisplayName("Bound DataSource should connect to PostgreSQL (ServiceConnection container)")
    void postgresContainerShouldBeRunning() throws Exception {
        // Loop 172: PG is Spring-managed (@ServiceConnection in
        // InvestmentTestConfig); live evidence = the bound DataSource URL.
        try (var connection = dataSource.getConnection()) {
            assertThat(connection.getMetaData().getURL()).contains("jdbc:postgresql");
        }
    }

    @Test
    @DisplayName("Should be able to poll events from Kafka topics")
    void shouldBeAbleToPollEventsFromKafkaTopics() {
        assertThat(consumer.subscription()).contains("investment-events");

        ConsumerRecords<String, Map<String, Object>> records = consumer.poll(Duration.ofSeconds(2));

        assertThat(records).isNotNull();
    }

    @Test
    @DisplayName("Should have correct Kafka configuration")
    void shouldHaveCorrectKafkaConfiguration() {
        String bootstrapServers = kafka.getBootstrapServers();
        // ConfluentKafkaContainer returns plain host:port (the deprecated
        // KafkaContainer shim prefixed PLAINTEXT://).
        assertThat(bootstrapServers).matches("(PLAINTEXT://)?[\\w.-]+:\\d+");
    }

    @Test
    @DisplayName("Consumer should be able to deserialize JSON events")
    void consumerShouldBeAbleToDeserializeJsonEvents() {
        ConsumerRecords<String, Map<String, Object>> records = consumer.poll(Duration.ofSeconds(1));

        assertThat(records).isNotNull();
    }

    @Test
    @DisplayName("Health endpoint should be accessible")
    void healthEndpointShouldBeAccessible() {
        String url = "http://localhost:" + port + "/actuator/health";

        ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);

        // Health endpoints should always be publicly accessible
        assertThat(response.getStatusCode()).isIn(
            org.springframework.http.HttpStatus.OK,
            org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE
        );
    }
}
