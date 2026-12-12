package id.payu.gateway.application.service;

import id.payu.gateway.adapter.cache.HotRodCacheClient;
import id.payu.gateway.config.GatewayConfig;
import io.smallrye.mutiny.Uni;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Characterization of {@link ApiKeyRotationService} (loop 93) with
 * mocked config/cache/lock and synchronous Unis.
 *
 * <p>APIKEY-METADATA-COLON-SPLIT-001 FIXED (loop 156): metadata format is
 * now "userId|createdIso|expiresIso" parsed right-anchored; legacy
 * colon-format entries still recover to null.
 */
class ApiKeyRotationServiceTest {

    private GatewayConfig.ApiKeyConfig apiKeyConfig;
    private GatewayConfig.ApiKeyConfig.RotationConfig rotationConfig;
    private HotRodCacheClient cache;
    private GatewaySchedulerLockService schedulerLock;
    private ApiKeyRotationService service;

    private ApiKeyRotationService newService(boolean apiEnabled, boolean rotationEnabled) {
        when(apiKeyConfig.enabled()).thenReturn(apiEnabled);
        when(rotationConfig.enabled()).thenReturn(rotationEnabled);
        ApiKeyRotationService svc = new ApiKeyRotationService();
        svc.config = mock(GatewayConfig.class);
        when(svc.config.apiKeys()).thenReturn(apiKeyConfig);
        svc.cache = cache;
        svc.schedulerLock = schedulerLock;
        svc.init();
        return svc;
    }

    @BeforeEach
    void setUp() {
        GatewayConfig config = mock(GatewayConfig.class);
        apiKeyConfig = mock(GatewayConfig.ApiKeyConfig.class);
        rotationConfig = mock(GatewayConfig.ApiKeyConfig.RotationConfig.class);
        when(config.apiKeys()).thenReturn(apiKeyConfig);
        when(apiKeyConfig.rotation()).thenReturn(rotationConfig);
        when(rotationConfig.autoRotateDays()).thenReturn(90);
        when(rotationConfig.warningDays()).thenReturn(7);
        cache = mock(HotRodCacheClient.class);
        when(cache.put(anyString(), anyString(), any(Duration.class)))
                .thenReturn(Uni.createFrom().voidItem());
        schedulerLock = mock(GatewaySchedulerLockService.class);
        service = newService(true, true);
    }

    @Test
    void generateReturns43CharKeyAndStoresWithMetadata() {
        Instant before = Instant.now();
        String key = service.generateApiKey("user-1");
        Instant after = Instant.now();

        assertTrue(key.matches("[A-Za-z0-9_-]{43}"), key);
        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> values = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Duration> ttls = ArgumentCaptor.forClass(Duration.class);
        verify(cache, org.mockito.Mockito.times(2)).put(keys.capture(), values.capture(), ttls.capture());
        assertEquals("apikey:" + key, keys.getAllValues().get(0));
        assertEquals("user-1", values.getAllValues().get(0));
        assertEquals(Duration.ofDays(90), ttls.getAllValues().get(0));

        assertEquals("apikey:meta:" + key, keys.getAllValues().get(1));
        assertEquals(Duration.ofDays(90), ttls.getAllValues().get(1));
        // Stored format (loop 156): userId|createdIso|expiresIso — instants carry
        // ':' internally, hence the '|' delimiter on both writer and reader.
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^user-1\\|([-\\dT:\\.]+Z)\\|([-\\dT:\\.]+Z)$")
                .matcher(values.getAllValues().get(1));
        assertTrue(m.matches(), values.getAllValues().get(1));
        Instant created = Instant.parse(m.group(1));
        Instant expires = Instant.parse(m.group(2));
        assertTrue(!created.isBefore(before) && !created.isAfter(after));
        assertTrue(!expires.isBefore(before.plus(Duration.ofDays(90)))
                && !expires.isAfter(after.plus(Duration.ofDays(90))));
    }

    @Test
    void generateReturnsKeyEvenWhenPutFailsAndSkipsMetadata() {
        when(cache.put(anyString(), anyString(), any(Duration.class)))
                .thenReturn(Uni.createFrom().failure(new RuntimeException("cache down")));

        String key = service.generateApiKey("user-1");

        assertTrue(key.matches("[A-Za-z0-9_-]{43}"), key);
        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        verify(cache).put(keys.capture(), anyString(), any(Duration.class));
        assertEquals(List.of("apikey:" + key), keys.getAllValues());
    }

    @Test
    void validateDisabledReturnsNullWithoutCache() {
        ApiKeyRotationService disabled = newService(false, true);

        assertNull(disabled.validateApiKey("k").await().indefinitely());
        verify(cache, never()).get(anyString());
    }

    @Test
    void validateHitMissAndFailure() {
        when(cache.get("apikey:good")).thenReturn(Uni.createFrom().item("user-1"));
        assertEquals("user-1", service.validateApiKey("good").await().indefinitely());

        when(cache.get("apikey:miss")).thenReturn(Uni.createFrom().nullItem());
        assertNull(service.validateApiKey("miss").await().indefinitely());

        when(cache.get("apikey:err")).thenReturn(Uni.createFrom().failure(new RuntimeException("down")));
        assertNull(service.validateApiKey("err").await().indefinitely());
    }

    @Test
    void rotateInvalidOldKeyFails() {
        when(cache.get("apikey:old")).thenReturn(Uni.createFrom().nullItem());

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.rotateApiKey("old").await().indefinitely());
        assertEquals("Invalid API key", ex.getMessage());
        verify(cache, never()).remove(anyString());
    }

    @Test
    void rotateValidRemovesOldAndReturnsNewKey() {
        when(cache.get("apikey:old")).thenReturn(Uni.createFrom().item("user-1"));
        when(cache.remove("apikey:old")).thenReturn(Uni.createFrom().voidItem());

        String newKey = service.rotateApiKey("old").await().indefinitely();

        assertTrue(newKey.matches("[A-Za-z0-9_-]{43}"), newKey);
        assertNotEquals("old", newKey);
        verify(cache).remove("apikey:old");
    }

    @Test
    void rotateGetFailureRefailsSameThrowable() {
        RuntimeException boom = new RuntimeException("cache exploded");
        when(cache.get("apikey:old")).thenReturn(Uni.createFrom().failure(boom));

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> service.rotateApiKey("old").await().indefinitely());
        org.junit.jupiter.api.Assertions.assertSame(boom, thrown);
    }

    @Test
    void metadataPipeFormatParses() {
        // APIKEY-METADATA-COLON-SPLIT-001 fixed (loop 156): first parse-success
        // pin for this path; round-trips the real writer format.
        String stored = "user-1|2026-01-01T10:00:00Z|2026-04-01T10:00:00Z";
        when(cache.get("apikey:meta:k1")).thenReturn(Uni.createFrom().item(stored));

        assertEquals(new ApiKeyRotationService.ApiKeyMetadata(
                        "user-1",
                        java.time.Instant.parse("2026-01-01T10:00:00Z"),
                        java.time.Instant.parse("2026-04-01T10:00:00Z")),
                service.getApiKeyMetadata("k1").await().indefinitely());
    }

    @Test
    void metadataLegacyColonFormatRecoversNull() {
        // Legacy decision (loop 156): pre-fix colon entries never parsed and
        // self-expire via TTL; reader keeps recovering them to null.
        String stored = "user-1:2026-01-01T10:00:00Z:2026-04-01T10:00:00Z";
        when(cache.get("apikey:meta:k1")).thenReturn(Uni.createFrom().item(stored));

        assertNull(service.getApiKeyMetadata("k1").await().indefinitely());
    }

    @Test
    void metadataUserIdContainingPipeParses() {
        // Right-anchored parse: last two fields are the instants; a userId
        // containing '|' rejoins intact (userId charset is unconstrained).
        String stored = "a|b|2026-01-01T10:00:00Z|2026-04-01T10:00:00Z";
        when(cache.get("apikey:meta:k2")).thenReturn(Uni.createFrom().item(stored));

        ApiKeyRotationService.ApiKeyMetadata metadata =
                service.getApiKeyMetadata("k2").await().indefinitely();
        assertEquals("a|b", metadata.userId());
        assertEquals(java.time.Instant.parse("2026-01-01T10:00:00Z"), metadata.createdAt());
        assertEquals(java.time.Instant.parse("2026-04-01T10:00:00Z"), metadata.expiresAt());
    }

    @Test
    void metadataTwoInstantsOnlyRecoversNull() {
        // Audit guard pin (loop 156): two instant fields without a userId
        // must recover null, not parse as empty-userId metadata.
        String stored = "2026-01-01T10:00:00Z|2026-04-01T10:00:00Z";
        when(cache.get("apikey:meta:k3")).thenReturn(Uni.createFrom().item(stored));

        assertNull(service.getApiKeyMetadata("k3").await().indefinitely());
    }

    @Test
    void metadataMalformedAndMissRecoverNull() {
        when(cache.get("apikey:meta:short")).thenReturn(Uni.createFrom().item("user-1:only-one"));
        assertNull(service.getApiKeyMetadata("short").await().indefinitely());

        when(cache.get("apikey:meta:miss")).thenReturn(Uni.createFrom().nullItem());
        assertNull(service.getApiKeyMetadata("miss").await().indefinitely());
    }

    @Test
    void checkExpiringKeysDisabledNeverLocks() {
        ApiKeyRotationService disabled = newService(true, false);

        disabled.checkExpiringKeys();

        verify(schedulerLock, never()).tryAcquire(anyString(), any(Duration.class));
    }

    @Test
    void checkExpiringKeysLockDeniedSkipsWarningDays() {
        when(schedulerLock.tryAcquire(anyString(), any(Duration.class))).thenReturn(false);
        clearInvocations(rotationConfig);

        service.checkExpiringKeys();

        verify(schedulerLock).tryAcquire(
                org.mockito.ArgumentMatchers.eq("gateway-apiKeyRotation-checkExpiringKeys"),
                org.mockito.ArgumentMatchers.eq(Duration.ofMinutes(10)));
        verify(rotationConfig, never()).warningDays();
    }

    @Test
    void checkExpiringKeysAcquiredReadsWarningDaysOnce() {
        when(schedulerLock.tryAcquire(anyString(), any(Duration.class))).thenReturn(true);
        clearInvocations(rotationConfig);

        service.checkExpiringKeys();

        verify(rotationConfig).warningDays();
    }
}
