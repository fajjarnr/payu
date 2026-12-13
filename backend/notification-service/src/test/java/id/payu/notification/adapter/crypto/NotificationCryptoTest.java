package id.payu.notification.adapter.crypto;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Plain unit tests for NotificationCrypto (no Quarkus runtime): the
 * package-private key/salt fields are set directly and @PostConstruct
 * validation is never invoked, matching the SimpleTest precedent.
 * Behavior pinned: null/empty pass-through, short-ciphertext pass-through,
 * decrypt-failure plaintext fallback, round-trip, random IV per encrypt.
 */
class NotificationCryptoTest {

    private NotificationCrypto crypto;

    @BeforeEach
    void setUp() {
        crypto = new NotificationCrypto();
        crypto.encryptionKey = "unit-test-encryption-key";
        crypto.salt = "unit-test-salt";
    }

    @Test
    void roundTrip_decryptsToOriginalPlaintext() {
        String plain = "budi@example.com — halo, café";

        String cipherText = crypto.encrypt(plain);

        assertNotEquals(plain, cipherText);
        assertEquals(plain, crypto.decrypt(cipherText));
    }

    @Test
    void encrypt_nullAndEmpty_passThrough() {
        assertNull(crypto.encrypt(null));
        assertEquals("", crypto.encrypt(""));
    }

    @Test
    void decrypt_nullAndEmpty_passThrough() {
        assertNull(crypto.decrypt(null));
        assertEquals("", crypto.decrypt(""));
    }

    @Test
    void decrypt_shortCiphertext_passesThroughUnchanged() {
        String shortCipherText = Base64.getEncoder()
                .encodeToString("short".getBytes(StandardCharsets.UTF_8));

        assertEquals(shortCipherText, crypto.decrypt(shortCipherText));
    }

    @Test
    void decrypt_invalidBase64_returnsInputUnchanged() {
        assertEquals("not-base64!!!", crypto.decrypt("not-base64!!!"));
    }

    @Test
    void decrypt_tamperedCiphertext_fallsBackToInput() {
        byte[] combined = Base64.getDecoder().decode(crypto.encrypt("secret"));
        combined[combined.length - 1] ^= 0x01;
        String tampered = Base64.getEncoder().encodeToString(combined);

        assertEquals(tampered, crypto.decrypt(tampered));
    }

    @Test
    void encrypt_randomIv_distinctCiphertextsSamePlaintext() {
        String first = crypto.encrypt("same-body");
        String second = crypto.encrypt("same-body");

        assertNotEquals(first, second);
        assertEquals("same-body", crypto.decrypt(first));
        assertEquals("same-body", crypto.decrypt(second));
    }
}
