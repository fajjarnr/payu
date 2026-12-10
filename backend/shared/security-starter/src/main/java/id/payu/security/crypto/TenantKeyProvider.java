package id.payu.security.crypto;

import java.util.Map;
import java.util.Optional;

/**
 * ADR-0061 seam: resolves the encryption key material for a tenant.
 * Default implementation returns the single existing key for every tenant —
 * zero behaviour change (ciphertexts remain readable). Per-tenant BYOK maps
 * tenantId -> key reference here without touching callers or rotating keys.
 */
public interface TenantKeyProvider {

    Optional<String> keyForTenant(String tenantId);

    /** Default: same key for all tenants (current production behaviour). */
    static TenantKeyProvider singleKey(String key) {
        return tenantId -> Optional.ofNullable(key);
    }

    /** Config-map backed: tenant->keyRef entries; unknown tenant falls back to defaultKey. */
    static TenantKeyProvider fromMap(Map<String, String> tenantKeys, String defaultKey) {
        Map<String, String> copy = tenantKeys == null ? Map.of() : Map.copyOf(tenantKeys);
        return tenantId -> Optional.ofNullable(copy.getOrDefault(tenantId, defaultKey));
    }
}
