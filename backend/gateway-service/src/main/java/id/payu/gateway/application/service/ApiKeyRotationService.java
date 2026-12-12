package id.payu.gateway.application.service;

import id.payu.gateway.config.GatewayConfig;
import id.payu.gateway.adapter.cache.HotRodCacheClient;
import io.quarkus.logging.Log;
import io.quarkus.scheduler.Scheduled;
import io.smallrye.mutiny.Uni;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;

/**
 * Service to manage API key rotation.
 * Automatically generates and rotates API keys on a schedule.
 */
@ApplicationScoped
public class ApiKeyRotationService {

    private static final String API_KEY_PREFIX = "apikey:";
    private static final String API_KEY_METADATA_PREFIX = "apikey:meta:";
    private static final int KEY_LENGTH = 32; // 256 bits
    private final SecureRandom random = new SecureRandom();

    @Inject
    GatewayConfig config;

    @Inject
    HotRodCacheClient cache;

    @Inject
    GatewaySchedulerLockService schedulerLock;

    private boolean enabled;

    @PostConstruct
    void init() {
        this.enabled = config.apiKeys().enabled() && config.apiKeys().rotation().enabled();
        Log.infof("API Key Rotation service initialized (enabled: %s)", enabled);
    }

    /**
     * Generate a new API key.
     */
    public String generateApiKey(String userId) {
        byte[] keyBytes = new byte[KEY_LENGTH];
        random.nextBytes(keyBytes);
        String apiKey = Base64.getUrlEncoder().withoutPadding().encodeToString(keyBytes);

        String cacheKey = API_KEY_PREFIX + apiKey;
        Instant expiresAt = Instant.now().plus(config.apiKeys().rotation().autoRotateDays(), ChronoUnit.DAYS);

        cache.put(cacheKey, userId, java.time.Duration.ofDays(config.apiKeys().rotation().autoRotateDays()))
            .subscribe()
            .with(
                unused -> {
                    Log.infof("Generated new API key for user %s, expires at %s", userId, expiresAt);
                    storeMetadata(apiKey, userId, expiresAt);
                },
                failure -> Log.errorf(failure, "Failed to store API key for user %s", userId)
            );

        return apiKey;
    }

    /**
     * Validate an API key.
     */
    public Uni<String> validateApiKey(String apiKey) {
        if (!enabled) {
            return Uni.createFrom().item((String) null);
        }

        String cacheKey = API_KEY_PREFIX + apiKey;

        return cache.get(cacheKey)
            .map(userId -> {
                Log.debugf("API key validated for user: %s", userId);
                return userId;
            })
            .onFailure().recoverWithUni(throwable -> {
                Log.warnf(throwable, "Failed to validate API key");
                return Uni.createFrom().item((String) null);
            });
    }

    /**
     * Rotate an API key (generate new one, invalidate old).
     */
    public Uni<String> rotateApiKey(String oldApiKey) {
        String cacheKey = API_KEY_PREFIX + oldApiKey;

        return cache.get(cacheKey)
            .flatMap(userId -> {
                if (userId == null) {
                    return Uni.createFrom().failure(new IllegalArgumentException("Invalid API key"));
                }

                return cache.remove(cacheKey)
                    .flatMap(deleted -> {
                        String newApiKey = generateApiKey(userId);
                        return Uni.createFrom().item(newApiKey);
                    });
            })
            .onFailure().recoverWithUni(throwable -> {
                Log.errorf(throwable, "Failed to rotate API key");
                return Uni.createFrom().failure(throwable);
            });
    }

    /**
     * Scheduled task to check for expiring API keys.
     * ADR-0042: distributed lock via HotRod (ShedLock-lite)
     */
    @Scheduled(every = "1h")
    void checkExpiringKeys() {
        if (!enabled) {
            return;
        }
        if (!schedulerLock.tryAcquire("gateway-apiKeyRotation-checkExpiringKeys", Duration.ofMinutes(10))) {
            return;
        }

        Log.debug("Checking for expiring API keys...");

        // In production, query cache metadata for keys approaching expiration
        // and send notifications to users

        Instant warningThreshold = Instant.now().plus(
            config.apiKeys().rotation().warningDays(),
            ChronoUnit.DAYS
        );

        Log.debugf("API key warning threshold: %s", warningThreshold);
    }

    /**
     * Get API key metadata.
     */
    public Uni<ApiKeyMetadata> getApiKeyMetadata(String apiKey) {
        String metadataKey = API_KEY_METADATA_PREFIX + apiKey;

        return cache.get(metadataKey)
            .map(metadata -> {
                // APIKEY-METADATA-COLON-SPLIT-001 fixed (loop 156): '|' delimiter,
                // right-anchored parse (last two fields are the instants, which
                // never contain '|'); userId rejoins any leading fields, so a
                // userId containing '|' still parses. Legacy colon-format entries
                // yield <3 fields -> failure -> recovered null, exactly as before.
                String[] parts = metadata.split("\\|", -1);
                int n = parts.length;
                if (n < 3) {
                    // Explicit malformed guard (loop 156 audit): a two-field
                    // value of two instants would otherwise parse as an
                    // empty-userId metadata instead of recovering null.
                    throw new IllegalArgumentException("Malformed API key metadata");
                }
                return new ApiKeyMetadata(
                    String.join("|", Arrays.copyOfRange(parts, 0, n - 2)),
                    Instant.parse(parts[n - 2]),
                    Instant.parse(parts[n - 1])
                );
            })
            .onFailure().recoverWithItem((ApiKeyMetadata) null);
    }

    private void storeMetadata(String apiKey, String userId, Instant expiresAt) {
        String metadataKey = API_KEY_METADATA_PREFIX + apiKey;
        String metadata = String.format("%s|%s|%s",
            userId,
            Instant.now().toString(),
            expiresAt.toString()
        );

        cache.put(metadataKey, metadata, java.time.Duration.ofDays(config.apiKeys().rotation().autoRotateDays()))
            .subscribe()
            .with(
                unused -> Log.debugf("Stored API key metadata for %s", apiKey),
                failure -> Log.warnf(failure, "Failed to store API key metadata")
            );
    }

    /**
     * Record for API key metadata.
     */
    public record ApiKeyMetadata(
        String userId,
        Instant createdAt,
        Instant expiresAt
    ) {}
}
