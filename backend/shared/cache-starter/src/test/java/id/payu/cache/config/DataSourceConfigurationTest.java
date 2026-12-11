package id.payu.cache.config;

import com.zaxxer.hikari.HikariDataSource;
import id.payu.cache.properties.DataSourceProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

import java.lang.annotation.Annotation;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Partial characterization of {@link DataSourceConfiguration} (loop 84):
 * the disabled-replica null path plus structural condition/bean pins.
 * The enabled pool paths ({@code primaryDataSource} and enabled
 * {@code readReplicaDataSource}) are deliberately EXCLUDED — they end in
 * {@code new HikariDataSource(config)} which synchronously initializes
 * the pool and hard-fails without a reachable PostgreSQL (no
 * initialization-fail-timeout knob in props, no H2/driver on the test
 * classpath). Ticketed CACHE-DS-ENABLED-HIKARI-001; covering them needs
 * a dedicated docker-gated Testcontainers IT. Never call the primary
 * factory with default (null-url) properties in a unit test.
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
