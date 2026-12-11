package id.payu.api.common.controller;

import id.payu.api.common.controller.HealthController;
import id.payu.api.common.response.ApiResponse;
import org.infinispan.client.hotrod.RemoteCache;
import org.infinispan.client.hotrod.RemoteCacheManager;
import org.infinispan.client.hotrod.configuration.Configuration;
import org.infinispan.client.hotrod.configuration.RemoteCacheConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.listener.ListenerContainerRegistry;
import org.springframework.kafka.listener.MessageListenerContainer;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link HealthController} (loop 76). Pinned contract:
 * HTTP 200 + success=true ALWAYS via BaseController.ok() — DOWN/NOT_READY
 * are payload states, not HTTP failures. Kafka via interface mocks;
 * DataGrid via the real HotRodCacheSupport.cache(manager) over a mocked
 * manager chain (pattern from cache-starter HotRodCacheSupportTest).
 * containsKey's boolean result is discarded by production code (false
 * still yields UP) — not pinned either way beyond the stubbed true.
 */
class HealthControllerTest {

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
        List<String> ids = java.util.stream.IntStream.range(0, running.length)
                .mapToObj(i -> "container-" + i).toList();
        when(registry.getListenerContainerIds()).thenReturn(new java.util.LinkedHashSet<>(ids));
        for (int i = 0; i < running.length; i++) {
            MessageListenerContainer container = mock(MessageListenerContainer.class);
            when(container.isRunning()).thenReturn(running[i]);
            when(registry.getListenerContainer("container-" + i)).thenReturn(container);
        }
        return registry;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> dataOf(ResponseEntity<ApiResponse<Map<String, Object>>> response) {
        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(response.getBody().isSuccess()).isTrue();
        return response.getBody().getData();
    }

    @Test
    void healthWithNoDependenciesConfiguredReportsUp() {
        HealthController controller = new HealthController(null, null);

        Map<String, Object> data = dataOf(controller.health());

        assertThat(data.get("status")).isEqualTo("UP");
        assertThat(data.get("service")).isEqualTo("payu-service");
        assertThat(data.get("timestamp")).isNotNull();
        Map<String, Object> details = (Map<String, Object>) data.get("details");
        assertThat(details)
                .containsEntry("datagrid", "NOT_CONFIGURED")
                .containsEntry("kafka", "NOT_CONFIGURED")
                .doesNotContainKeys("kafka.listeners", "kafka.latency_ms", "datagrid.latency_ms");
    }

    @Test
    void healthWithEmptyKafkaRegistryReportsNotConfigured() {
        HealthController controller = new HealthController(null, kafkaRegistry());

        Map<String, Object> data = dataOf(controller.health());

        assertThat(data.get("status")).isEqualTo("UP");
        assertThat(((Map<?, ?>) data.get("details")).get("kafka")).isEqualTo("NOT_CONFIGURED");
    }

    @Test
    void healthWithKafkaDownStillReturns200SuccessEnvelope() {
        HealthController controller = new HealthController(null, kafkaRegistry(true, false));

        Map<String, Object> data = dataOf(controller.health());

        assertThat(data.get("status")).isEqualTo("DOWN");
        Map<String, Object> details = (Map<String, Object>) data.get("details");
        assertThat(details)
                .containsEntry("kafka", "DOWN")
                .containsEntry("kafka.error", "Some Kafka listeners are not running")
                .containsKey("kafka.latency_ms");
    }

    @Test
    void healthWithAllKafkaRunningReportsUpWithListenerCount() {
        HealthController controller = new HealthController(null, kafkaRegistry(true, true));

        Map<String, Object> data = dataOf(controller.health());

        Map<String, Object> details = (Map<String, Object>) data.get("details");
        assertThat(details)
                .containsEntry("kafka", "UP")
                .containsEntry("kafka.listeners", 2);
    }

    @Test
    void healthWithMissingContainerReportsDown() {
        ListenerContainerRegistry registry = mock(ListenerContainerRegistry.class);
        when(registry.getListenerContainerIds()).thenReturn(java.util.Set.of("ghost"));
        when(registry.getListenerContainer("ghost")).thenReturn(null);
        HealthController controller = new HealthController(null, registry);

        Map<String, Object> data = dataOf(controller.health());

        assertThat(data.get("status")).isEqualTo("DOWN");
        assertThat(((Map<?, ?>) data.get("details")).get("kafka")).isEqualTo("DOWN");
    }

    @Test
    void healthWithDataGridUpReportsUp() {
        RemoteCacheManager manager = mock(RemoteCacheManager.class);
        remoteCache(manager, false);
        HealthController controller = new HealthController(manager, null);

        Map<String, Object> data = dataOf(controller.health());

        Map<String, Object> details = (Map<String, Object>) data.get("details");
        assertThat(details)
                .containsEntry("datagrid", "UP")
                .containsKey("datagrid.latency_ms");
        assertThat(data.get("status")).isEqualTo("UP");
    }

    @Test
    void healthWithDataGridThrowingReportsDownWithErrorString() {
        RemoteCacheManager manager = mock(RemoteCacheManager.class);
        remoteCache(manager, true);
        HealthController controller = new HealthController(manager, null);

        Map<String, Object> data = dataOf(controller.health());

        Map<String, Object> details = (Map<String, Object>) data.get("details");
        assertThat(details)
                .containsEntry("datagrid", "DOWN")
                .containsEntry("datagrid.error", "RuntimeException: boom");
        assertThat(data.get("status")).isEqualTo("DOWN");
    }

    @Test
    void readyReflectsAggregatedStateWithoutServiceKey() {
        HealthController ready = new HealthController(null, null);
        Map<String, Object> readyData = dataOf(ready.ready());
        assertThat(readyData.get("status")).isEqualTo("READY");
        assertThat(readyData).doesNotContainKey("service");

        HealthController notReady = new HealthController(null, kafkaRegistry(false));
        Map<String, Object> notReadyData = dataOf(notReady.ready());
        assertThat(notReadyData.get("status")).isEqualTo("NOT_READY");
    }

    @Test
    void liveAlwaysAliveWithTimestampOnly() {
        Map<String, Object> data = dataOf(new HealthController(null, null).live());

        assertThat(data).containsEntry("status", "ALIVE");
        assertThat(data).containsKey("timestamp");
        assertThat(data).hasSize(2);
    }

    @Test
    void serviceNameIsOverridableBySubclass() {
        HealthController controller = new HealthController(null, null) {
            @Override
            protected String getServiceName() {
                return "wallet-service";
            }
        };

        assertThat(dataOf(controller.health()).get("service")).isEqualTo("wallet-service");
    }
}
