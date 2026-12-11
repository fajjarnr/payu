package id.payu.cms.adapter.web.rest;

import org.infinispan.client.hotrod.RemoteCache;
import org.infinispan.client.hotrod.RemoteCacheManager;
import org.infinispan.client.hotrod.configuration.Configuration;
import org.infinispan.client.hotrod.configuration.RemoteCacheConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.listener.ListenerContainerRegistry;
import org.springframework.kafka.listener.MessageListenerContainer;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashSet;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Characterization of cms {@link HealthController} (loop 87) via direct
 * instantiation with mocked DataSource chain and the loop-76 HotRod
 * manager-chain helper. Contract: HTTP 200 ALWAYS; DOWN states are
 * payload, not HTTP failures. NOT_CONFIGURED datagrid/kafka count as
 * UP for the overall status.
 */
class CmsHealthControllerTest {

    @SuppressWarnings("unchecked")
    private RemoteCache<String, String> remoteCache(RemoteCacheManager manager, boolean containsThrows) {
        RemoteCache<String, String> cache = mock(RemoteCache.class);
        if (containsThrows) {
            when(cache.containsKey("__payu_health__")).thenThrow(new RuntimeException("boom"));
        } else {
            when(cache.containsKey("__payu_health__")).thenReturn(true);
        }
        Configuration configuration = mock(Configuration.class);
        when(configuration.remoteCaches())
                .thenReturn(Map.of("payu", mock(RemoteCacheConfiguration.class)));
        when(manager.isStarted()).thenReturn(true);
        when(manager.getConfiguration()).thenReturn(configuration);
        when(manager.getCache("payu")).thenReturn((RemoteCache) cache);
        return cache;
    }

    private ListenerContainerRegistry kafkaRegistry(boolean... running) {
        ListenerContainerRegistry registry = mock(ListenerContainerRegistry.class);
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        for (int i = 0; i < running.length; i++) {
            ids.add("container-" + i);
        }
        when(registry.getListenerContainerIds()).thenReturn(ids);
        for (int i = 0; i < running.length; i++) {
            MessageListenerContainer container = mock(MessageListenerContainer.class);
            when(container.isRunning()).thenReturn(running[i]);
            when(registry.getListenerContainer("container-" + i)).thenReturn(container);
        }
        return registry;
    }

    private Statement statement;
    private DataSource dbUp() throws Exception {
        statement = mock(Statement.class);
        Connection connection = mock(Connection.class);
        when(connection.createStatement()).thenReturn(statement);
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenReturn(connection);
        return dataSource;
    }

    private DataSource dbDown() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenThrow(new SQLException("conn refused"));
        return dataSource;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> details(HealthController controller) {
        var response = controller.health();
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> body = response.getBody();
        assertThat(body.get("service")).isEqualTo("cms-service");
        assertThat(body.get("timestamp")).isNotNull();
        return (Map<String, Object>) body.get("details");
    }

    @Test
    void allUpWhenDbDatagridAndKafkaHealthy() throws Exception {
        RemoteCacheManager manager = mock(RemoteCacheManager.class);
        remoteCache(manager, false);
        HealthController controller = new HealthController(dbUp(), manager, kafkaRegistry(true, true));

        Map<String, Object> details = details(controller);

        verify(statement).execute("SELECT 1");
        assertThat(details.get("database")).isEqualTo("UP");
        assertThat(details.get("datagrid")).isEqualTo("UP");
        assertThat(details.get("kafka")).isEqualTo("UP");
        assertThat(details.get("kafka.listeners")).isEqualTo(2);
        assertThat(details.get("database.latency_ms")).isInstanceOf(Number.class);
        assertThat(((Number) details.get("database.latency_ms")).longValue()).isGreaterThanOrEqualTo(0);
        assertThat(controller.health().getBody().get("status")).isEqualTo("UP");
    }

    @Test
    void dbDownReportsDownWithErrorStringButHttp200() throws Exception {
        HealthController controller = new HealthController(dbDown(), null, null);

        Map<String, Object> details = details(controller);

        assertThat(details.get("database")).isEqualTo("DOWN");
        assertThat(details.get("database.error")).isEqualTo("SQLException: conn refused");
        assertThat(controller.health().getBody().get("status")).isEqualTo("DOWN");
    }

    @Test
    void nullDatagridAndNullKafkaAreNotConfiguredButOverallUp() throws Exception {
        HealthController controller = new HealthController(dbUp(), null, null);

        Map<String, Object> details = details(controller);

        assertThat(details.get("datagrid")).isEqualTo("NOT_CONFIGURED");
        assertThat(details).doesNotContainKeys("datagrid.latency_ms", "datagrid.error");
        assertThat(details.get("kafka")).isEqualTo("NOT_CONFIGURED");
        assertThat(controller.health().getBody().get("status")).isEqualTo("UP");
    }

    @Test
    void datagridThrowReportsDownWithErrorString() throws Exception {
        RemoteCacheManager manager = mock(RemoteCacheManager.class);
        remoteCache(manager, true);
        HealthController controller = new HealthController(dbUp(), manager, null);

        Map<String, Object> details = details(controller);

        assertThat(details.get("datagrid")).isEqualTo("DOWN");
        assertThat(details.get("datagrid.error")).isEqualTo("RuntimeException: boom");
        assertThat(controller.health().getBody().get("status")).isEqualTo("DOWN");
    }

    @Test
    void kafkaEmptyRegistryIsNotConfigured() throws Exception {
        HealthController controller = new HealthController(dbUp(), null, kafkaRegistry());

        Map<String, Object> details = details(controller);

        assertThat(details.get("kafka")).isEqualTo("NOT_CONFIGURED");
        assertThat(controller.health().getBody().get("status")).isEqualTo("UP");
    }

    @Test
    void kafkaOneNotRunningIsDownWithoutListenersKey() throws Exception {
        HealthController controller = new HealthController(dbUp(), null, kafkaRegistry(true, false));

        Map<String, Object> details = details(controller);

        assertThat(details.get("kafka")).isEqualTo("DOWN");
        assertThat(details.get("kafka.error")).isEqualTo("Some Kafka listeners are not running");
        assertThat(details).doesNotContainKey("kafka.listeners");
        assertThat(controller.health().getBody().get("status")).isEqualTo("DOWN");
    }

    @Test
    void kafkaNullContainerInStreamIsDown() throws Exception {
        ListenerContainerRegistry registry = mock(ListenerContainerRegistry.class);
        when(registry.getListenerContainerIds()).thenReturn(new LinkedHashSet<>(java.util.Set.of("ghost")));
        when(registry.getListenerContainer("ghost")).thenReturn(null);
        HealthController controller = new HealthController(dbUp(), null, registry);

        Map<String, Object> details = details(controller);

        assertThat(details.get("kafka")).isEqualTo("DOWN");
        assertThat(details.get("kafka.error")).isEqualTo("Some Kafka listeners are not running");
    }
}
