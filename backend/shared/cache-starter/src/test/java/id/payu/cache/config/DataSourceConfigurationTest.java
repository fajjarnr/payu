package id.payu.cache.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import id.payu.cache.properties.DataSourceProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

import java.lang.annotation.Annotation;
import java.time.Duration;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Characterization of {@link DataSourceConfiguration} (loop 84 + loop 193):
 * the disabled-replica null path, structural condition/bean pins, and —
 * since CACHE-DS-ENABLED-HIKARI-001 (loop 193) — the props→pool mapping
 * of both enabled paths via the extracted {@code build*Config} factories
 * (HikariConfig construction opens no connections; pool initialization
 * lives in the two {@code new HikariDataSource(config)} sites per
 * HikariCP docs and remains uncovered — it needs a reachable PostgreSQL).
 * Never call the primary factory with default (null-url) properties in
 * a unit test.
 */
class DataSourceConfigurationTest {

    @Test
    void disabledReadReplicaReturnsNull() {
        DataSourceProperties props = new DataSourceProperties();
        assertThat(props.getReadReplica().isEnabled()).isFalse();

        assertThat(new DataSourceConfiguration().readReplicaDataSource(props)).isNull();
    }

    @Test
    void classConditionsPinned() {
        assertThat(DataSourceConfiguration.class.getAnnotation(Profile.class).value())
                .containsExactly("!container");
        assertThat(DataSourceConfiguration.class.getAnnotation(ConditionalOnClass.class).value())
                .containsExactly(HikariDataSource.class);
        assertThat(DataSourceConfiguration.class.getAnnotation(EnableConfigurationProperties.class).value())
                .containsExactly(DataSourceProperties.class);
    }

    private DataSourceProperties distinctProps() {
        DataSourceProperties props = new DataSourceProperties();
        props.getPrimary().setUrl("jdbc:postgresql://primary-host:5432/payu");
        props.getPrimary().setUsername("primary-user");
        props.getPrimary().setPassword("primary-pass");
        props.getPrimary().setDriverClassName("org.postgresql.Driver");

        props.getPool().setMaximumPoolSize(21);
        props.getPool().setMinimumIdle(7);
        props.getPool().setConnectionTimeout(11111L);
        props.getPool().setIdleTimeout(Duration.ofMinutes(7));
        props.getPool().setMaxLifetime(Duration.ofMinutes(17));
        props.getPool().setConnectionTestQuery("SELECT 1 /*primary*/");
        props.getPool().setValidationTimeout(1111L);
        props.getPool().setAutoCommit(true);
        props.getPool().setLeakDetectionThreshold(61000L);

        props.getReadReplica().setEnabled(true);
        props.getReadReplica().setUrl("jdbc:postgresql://replica-host:5432/payu");
        props.getReadReplica().setUsername("replica-user");
        props.getReadReplica().setPassword("replica-pass");
        props.getReadReplica().setDriverClassName("org.postgresql.Driver");
        props.getReadReplica().setMaximumPoolSize(31);
        props.getReadReplica().setMinimumIdle(13);
        props.getReadReplica().setConnectionTimeout(22222L);
        props.getReadReplica().setIdleTimeout(Duration.ofMinutes(9));
        props.getReadReplica().setMaxLifetime(Duration.ofMinutes(19));
        props.getReadReplica().setConnectionTestQuery("SELECT 1 /*replica*/");
        props.getReadReplica().setValidationTimeout(2222L);
        props.getReadReplica().setAutoCommit(false);
        props.getReadReplica().setLeakDetectionThreshold(62000L);
        return props;
    }

    @Test
    void primaryConfigMapsEveryProperty() {
        HikariConfig config = DataSourceConfiguration.buildPrimaryConfig(distinctProps());

        assertThat(config.getJdbcUrl()).isEqualTo("jdbc:postgresql://primary-host:5432/payu");
        assertThat(config.getUsername()).isEqualTo("primary-user");
        assertThat(config.getPassword()).isEqualTo("primary-pass");
        assertThat(config.getDriverClassName()).isEqualTo("org.postgresql.Driver");
        assertThat(config.getMaximumPoolSize()).isEqualTo(21);
        assertThat(config.getMinimumIdle()).isEqualTo(7);
        assertThat(config.getConnectionTimeout()).isEqualTo(11111L);
        assertThat(config.getIdleTimeout()).isEqualTo(Duration.ofMinutes(7).toMillis());
        assertThat(config.getMaxLifetime()).isEqualTo(Duration.ofMinutes(17).toMillis());
        assertThat(config.getConnectionTestQuery()).isEqualTo("SELECT 1 /*primary*/");
        assertThat(config.getValidationTimeout()).isEqualTo(1111L);
        assertThat(config.isAutoCommit()).isTrue();
        assertThat(config.isReadOnly()).isFalse();
        assertThat(config.getLeakDetectionThreshold()).isEqualTo(61000L);
        assertThat(config.getPoolName()).isEqualTo("primary-pool");
    }

    @Test
    void readReplicaConfigMapsEveryPropertyIndependently() {
        HikariConfig config = DataSourceConfiguration.buildReadReplicaConfig(distinctProps());

        assertThat(config.getJdbcUrl()).isEqualTo("jdbc:postgresql://replica-host:5432/payu");
        assertThat(config.getUsername()).isEqualTo("replica-user");
        assertThat(config.getPassword()).isEqualTo("replica-pass");
        assertThat(config.getDriverClassName()).isEqualTo("org.postgresql.Driver");
        assertThat(config.getMaximumPoolSize()).isEqualTo(31);
        assertThat(config.getMinimumIdle()).isEqualTo(13);
        assertThat(config.getConnectionTimeout()).isEqualTo(22222L);
        assertThat(config.getIdleTimeout()).isEqualTo(Duration.ofMinutes(9).toMillis());
        assertThat(config.getMaxLifetime()).isEqualTo(Duration.ofMinutes(19).toMillis());
        assertThat(config.getConnectionTestQuery()).isEqualTo("SELECT 1 /*replica*/");
        assertThat(config.getValidationTimeout()).isEqualTo(2222L);
        assertThat(config.isAutoCommit()).isFalse();
        assertThat(config.isReadOnly()).isTrue();
        assertThat(config.getLeakDetectionThreshold()).isEqualTo(62000L);
        assertThat(config.getPoolName()).isEqualTo("read-replica-pool");
    }

    @Test
    void leakDetectionGuardLeavesZeroUntouched() {
        DataSourceProperties props = distinctProps();
        props.getPool().setLeakDetectionThreshold(0L);
        props.getReadReplica().setLeakDetectionThreshold(0L);

        assertThat(DataSourceConfiguration.buildPrimaryConfig(props).getLeakDetectionThreshold()).isZero();
        assertThat(DataSourceConfiguration.buildReadReplicaConfig(props).getLeakDetectionThreshold()).isZero();
    }

    @Test
    void primaryBeanMarkedPrimary() throws Exception {
        assertThat(DataSourceConfiguration.class
                .getMethod("primaryDataSource", DataSourceProperties.class)
                .isAnnotationPresent(Primary.class)).isTrue();
        // ConditionalOnClass also guards the replica bean method.
        assertThat(Arrays.stream(DataSourceConfiguration.class
                        .getMethod("readReplicaDataSource", DataSourceProperties.class)
                        .getAnnotations())
                .map(Annotation::annotationType))
                .contains(ConditionalOnClass.class);
    }
}
