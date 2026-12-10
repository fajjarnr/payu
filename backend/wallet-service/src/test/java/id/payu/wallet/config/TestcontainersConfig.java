package id.payu.wallet.config;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Testcontainers configuration for integration tests.
 *
 * This configuration class provides the PostgreSQL container for integration testing:
 *
 *
 * Usage: Import this configuration in integration tests that need Docker containers.
 *
 * @author PayU Backend Team
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfig {

    public static final PostgreSQLContainer<?> POSTGRESQL = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("wallet_test")
            .withUsername("test")
            .withPassword("test");

    /**
     * PostgreSQL container for database integration tests.
     * The @ServiceConnection annotation enables Spring Boot to automatically
     * configure the datasource with the container's connection details.
     */
    @Bean
    @ServiceConnection
    public PostgreSQLContainer<?> postgreSQLContainer() {
        return POSTGRESQL;
    }

}
