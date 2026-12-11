package id.payu.security.converter;

import id.payu.security.crypto.EncryptionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link EncryptedStringConverter} (loop 70).
 *
 * <p>Static-state discipline is load-bearing: SecurityAutoConfigurationTest
 * writes these statics via bean methods (incl. disabled=true in its
 * fail-closed nested context) and nothing anywhere resets them. Both
 * statics are therefore reset in BOTH {@code @BeforeEach} and
 * {@code @AfterEach} so this class is hermetic regardless of fork order.
 */
@DisplayName("EncryptedStringConverter")
class EncryptedStringConverterTest {

    private final EncryptedStringConverter converter = new EncryptedStringConverter();
    private EncryptionService encryptionService;

    @BeforeEach
    void setUp() {
        resetStatics();
        encryptionService = mock(EncryptionService.class);
    }

    @AfterEach
    void tearDown() {
        resetStatics();
    }

    private void resetStatics() {
        converter.setEncryptionService(null);
        converter.setEncryptionDisabled(false);
    }

    @Nested
    @DisplayName("null/empty passthrough (service never consulted)")
    class EmptyPassthroughTests {

        @Test
        @DisplayName("null passes through both directions even uninitialized")
        void nullPassthrough() {
            assertThat(converter.convertToDatabaseColumn(null)).isNull();
            assertThat(converter.convertToEntityAttribute(null)).isNull();
        }

        @Test
        @DisplayName("empty string passes through both directions even uninitialized")
        void emptyPassthrough() {
            assertThat(converter.convertToDatabaseColumn("")).isEmpty();
            assertThat(converter.convertToEntityAttribute("")).isEmpty();
        }
    }

    @Nested
    @DisplayName("uninitialized service")
    class UninitializedTests {

        @Test
        @DisplayName("encrypt without service and not disabled throws")
        void encryptThrows() {
            assertThatThrownBy(() -> converter.convertToDatabaseColumn("secret"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("EncryptionService not initialized");
        }

        @Test
        @DisplayName("decrypt without service and not disabled throws")
        void decryptThrows() {
            assertThatThrownBy(() -> converter.convertToEntityAttribute("ciphertext"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("EncryptionService not initialized");
        }

        @Test
        @DisplayName("whitespace is not empty: delegates (does not pass through) when service present")
        void whitespaceDelegates() {
            converter.setEncryptionService(encryptionService);
            when(encryptionService.encryptForDatabase(" ")).thenReturn("enc-space");

            assertThat(converter.convertToDatabaseColumn(" ")).isEqualTo("enc-space");
            verify(encryptionService).encryptForDatabase(" ");
        }
    }

    @Nested
    @DisplayName("explicitly disabled pass-through")
    class DisabledTests {

        @Test
        @DisplayName("disabled without service passes plaintext both directions")
        void disabledPassthrough() {
            converter.setEncryptionDisabled(true);
            assertThat(converter.convertToDatabaseColumn("plain")).isEqualTo("plain");
            assertThat(converter.convertToEntityAttribute("plain")).isEqualTo("plain");
        }

        @Test
        @DisplayName("service present wins over disabled flag (branch order pin)")
        void serviceWinsOverDisabled() {
            converter.setEncryptionService(encryptionService);
            converter.setEncryptionDisabled(true);
            when(encryptionService.encryptForDatabase("secret")).thenReturn("cipher");

            assertThat(converter.convertToDatabaseColumn("secret")).isEqualTo("cipher");
        }
    }

    @Nested
    @DisplayName("service delegation")
    class DelegationTests {

        @Test
        @DisplayName("encrypt delegates to encryptForDatabase")
        void encryptDelegates() {
            converter.setEncryptionService(encryptionService);
            when(encryptionService.encryptForDatabase("4111111111111111")).thenReturn("v1:cipher");

            assertThat(converter.convertToDatabaseColumn("4111111111111111")).isEqualTo("v1:cipher");
            verify(encryptionService).encryptForDatabase("4111111111111111");
        }

        @Test
        @DisplayName("decrypt delegates to decryptFromDatabase")
        void decryptDelegates() {
            converter.setEncryptionService(encryptionService);
            when(encryptionService.decryptFromDatabase("v1:cipher")).thenReturn("4111111111111111");

            assertThat(converter.convertToEntityAttribute("v1:cipher")).isEqualTo("4111111111111111");
            verify(encryptionService).decryptFromDatabase("v1:cipher");
            verify(encryptionService, never()).encryptForDatabase(org.mockito.ArgumentMatchers.anyString());
        }
    }
}
