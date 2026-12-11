package id.payu.cache.properties;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Default-value characterization of {@link DataSourceProperties}
 * (loop 84) — nested objects pre-instantiated, credentials null.
 * Direct instantiation only (no Spring context: the prefix collides
 * with Spring Boot's own {@code spring.datasource} binding).
 */
class DataSourcePropertiesTest {

    @Test
    void prefixIsSpringDatasource() {
        assertThat(DataSourceProperties.class.getAnnotation(ConfigurationProperties.class).prefix())
                .isEqualTo("spring.datasource");
    }

    @Test
    void primaryDefaults() {
        var primary = new DataSourceProperties().getPrimary();

        assertThat(primary.getUrl()).isNull();
        assertThat(primary.getUsername()).isNull();
        assertThat(primary.getPassword()).isNull();
        assertThat(primary.getDriverClassName()).isEqualTo("org.postgresql.Driver");
    }

    @Test
    void poolDefaults() {
        var pool = new DataSourceProperties().getPool();

        assertThat(pool.getMaximumPoolSize()).isEqualTo(20);
        assertThat(pool.getMinimumIdle()).isEqualTo(10);
        assertThat(pool.getConnectionTimeout()).isEqualTo(30000L);
        assertThat(pool.getIdleTimeout()).isEqualTo(Duration.ofMinutes(10));
        assertThat(pool.getMaxLifetime()).isEqualTo(Duration.ofMinutes(30));
        assertThat(pool.getConnectionTestQuery()).isEqualTo("SELECT 1");
        assertThat(pool.getValidationTimeout()).isEqualTo(5000L);
        assertThat(pool.isAutoCommit()).isTrue();
        assertThat(pool.getLeakDetectionThreshold()).isEqualTo(60000L);
    }

    @Test
    void readReplicaDefaultsDisabledWithLargerPool() {
        var replica = new DataSourceProperties().getReadReplica();

        assertThat(replica.isEnabled()).isFalse();
        assertThat(replica.getUrl()).isNull();
        assertThat(replica.getUsername()).isNull();
        assertThat(replica.getPassword()).isNull();
        assertThat(replica.getDriverClassName()).isEqualTo("org.postgresql.Driver");
        assertThat(replica.getMaximumPoolSize()).isEqualTo(30);
        assertThat(replica.getMinimumIdle()).isEqualTo(15);
        assertThat(replica.getConnectionTimeout()).isEqualTo(30000L);
        assertThat(replica.getIdleTimeout()).isEqualTo(Duration.ofMinutes(10));
        assertThat(replica.getMaxLifetime()).isEqualTo(Duration.ofMinutes(30));
        assertThat(replica.getConnectionTestQuery()).isEqualTo("SELECT 1");
        assertThat(replica.getValidationTimeout()).isEqualTo(5000L);
        assertThat(replica.isAutoCommit()).isTrue();
        assertThat(replica.getLeakDetectionThreshold()).isEqualTo(60000L);
    }

    @Test
    void nestedInstancesIsolatedPerPropertyObject() {
        DataSourceProperties first = new DataSourceProperties();
        DataSourceProperties second = new DataSourceProperties();

        first.getPool().setMaximumPoolSize(99);

        assertThat(second.getPool().getMaximumPoolSize()).isEqualTo(20);
    }
}
