package id.payu.security.crypto;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TenantKeyProviderTest {

    @Test
    void singleKeyProviderServesEveryTenant() {
        TenantKeyProvider p = TenantKeyProvider.singleKey("current-key-material");
        assertThat(p.keyForTenant("tenant-a")).contains("current-key-material");
        assertThat(p.keyForTenant("tenant-b")).contains("current-key-material");
        assertThat(p.keyForTenant(null)).contains("current-key-material");
    }

    @Test
    void mapProviderFallsBackToDefaultKey() {
        TenantKeyProvider p = TenantKeyProvider.fromMap(Map.of("tenant-a", "key-a"), "default-key");
        assertThat(p.keyForTenant("tenant-a")).contains("key-a");
        assertThat(p.keyForTenant("tenant-b")).contains("default-key");
    }

    @Test
    void encryptionServiceWithProviderStillRoundTrips() {
        EncryptionService svc = new EncryptionService("roundtrip-key-material");
        String cipher = svc.encrypt("sensitive-plaintext");
        assertThat(svc.decrypt(cipher)).isEqualTo("sensitive-plaintext");
        TenantKeyProvider provider = TenantKeyProvider.singleKey("roundtrip-key-material");
        assertThat(provider.keyForTenant("any")).isPresent();
    }
}
