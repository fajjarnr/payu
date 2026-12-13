package id.payu.cache.config;

import com.zaxxer.hikari.HikariDataSource;
import id.payu.cache.properties.DataSourceProperties;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * CACHE-DS-POOLINIT-IT-001: real pool initialization proof for the two
 * {@code new HikariDataSource(config)} sites in {@link DataSourceConfiguration}
 * (loop 193 covered only the props-to-config mapping; HikariConfig
 * construction opens no connections). Mirrors
 * {@code TenantDataSourceRlsTest} (Testcontainers PG,
 * {@code disabledWithoutDocker}).
 */
@Testcontainers(disabledWithoutDocker = true)
class DataSourcePoolInitTest {

    @Container
    static final PostgreSQLContainer PG = new PostgreSQLContainer("postgres:16-alpine");

    private DataSourceProperties properties() {
        DataSourceProperties props = new DataSourceProperties();
        props.getPool().setMaximumPoolSize(4);
        props.getPool().setMinimumIdle(1);
        props.getPool().setConnectionTimeout(10_000L);
        return props;
    }

    private void pointPrimaryAtContainer(DataSourceProperties props) {
        props.getPrimary().setUrl(PG.getJdbcUrl());
        props.getPrimary().setUsername(PG.getUsername());
        props.getPrimary().setPassword(PG.getPassword());
    }

    private void pointReplicaAtContainer(DataSourceProperties props) {
        props.getReadReplica().setUrl(PG.getJdbcUrl());
        props.getReadReplica().setUsername(PG.getUsername());
        props.getReadReplica().setPassword(PG.getPassword());
    }

    private static void assertSelectOneServes(DataSource ds) throws Exception {
        assertThat(ds).isInstanceOf(HikariDataSource.class);
        try (Connection c = ds.getConnection();
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT 1")) {
            assertThat(rs.next()).isTrue();
            assertThat(rs.getInt(1)).isEqualTo(1);
        }
    }

    @Test
    void primaryPoolInitializesAgainstPostgres() throws Exception {
        DataSourceProperties props = properties();
        pointPrimaryAtContainer(props);

        DataSource ds = new DataSourceConfiguration().primaryDataSource(props);

        assertThat(ds).isInstanceOf(HikariDataSource.class);
        try {
            assertThat(((HikariDataSource) ds).getMaximumPoolSize()).isEqualTo(4);
            assertSelectOneServes(ds);
        } finally {
            ((HikariDataSource) ds).close();
        }
    }

    @Test
    void enabledReplicaPoolInitializesAgainstPostgres() throws Exception {
        DataSourceProperties props = properties();
        props.getReadReplica().setEnabled(true);
        // Replica sizing comes from the replica's own pool fields
        // (buildReadReplicaConfig), not the shared Pool properties —
        // set distinct values so a regression to the shared Pool fails here.
        props.getPool().setMaximumPoolSize(9);
        props.getReadReplica().setMaximumPoolSize(4);
        props.getReadReplica().setMinimumIdle(1);
        pointReplicaAtContainer(props);

        DataSource ds = new DataSourceConfiguration().readReplicaDataSource(props);

        assertThat(ds).isNotNull();
        try {
            assertThat(((HikariDataSource) ds).getMaximumPoolSize()).isEqualTo(4);
            assertSelectOneServes(ds);
        } finally {
            ((HikariDataSource) ds).close();
        }
    }
}
