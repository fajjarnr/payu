package id.payu.quarkus.commons.exception;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Constructor-matrix characterization of {@link InsufficientFundsException}
 * (loop 83). The 3-arg message is client-visible payload and formats
 * amounts via BigDecimal.toString (%s) — scale-sensitive by contract.
 */
class InsufficientFundsExceptionTest {

    @Test
    void threeArgFormatsScaleSensitiveMessageAndPinsCode() {
        InsufficientFundsException ex = new InsufficientFundsException(
                "acc-1", new BigDecimal("100.00"), new BigDecimal("40.00"));

        assertThat(ex.getCode()).isEqualTo("INSUFFICIENT_FUNDS");
        assertThat(ex.getMessage())
                .isEqualTo("Insufficient funds for account acc-1. Required: 100.00, Available: 40.00");
        assertThat(ex.getAccountId()).isEqualTo("acc-1");
        assertThat(ex.getRequiredAmount()).isEqualByComparingTo(new BigDecimal("100.00"));
        assertThat(ex.getAvailableBalance()).isEqualByComparingTo(new BigDecimal("40.00"));
    }

    @Test
    void threeArgScaleOneVectorStaysDistinct() {
        InsufficientFundsException ex = new InsufficientFundsException(
                "acc-2", new BigDecimal("100.0"), new BigDecimal("1E+2"));

        assertThat(ex.getMessage())
                .isEqualTo("Insufficient funds for account acc-2. Required: 100.0, Available: 1E+2");
    }

    @Test
    void twoArgLeavesAccountFieldsNull() {
        InsufficientFundsException ex = new InsufficientFundsException("CUSTOM_CODE", "custom msg");

        assertThat(ex.getCode()).isEqualTo("CUSTOM_CODE");
        assertThat(ex.getMessage()).isEqualTo("custom msg");
        assertThat(ex.getAccountId()).isNull();
        assertThat(ex.getRequiredAmount()).isNull();
        assertThat(ex.getAvailableBalance()).isNull();
    }

    @Test
    void fiveArgPassesCodeMessageAndFieldsVerbatim() {
        InsufficientFundsException ex = new InsufficientFundsException(
                "MY_CODE", "my message", "acc-9",
                new BigDecimal("5.00"), new BigDecimal("2.00"));

        assertThat(ex.getCode()).isEqualTo("MY_CODE");
        assertThat(ex.getMessage()).isEqualTo("my message");
        assertThat(ex.getAccountId()).isEqualTo("acc-9");
        assertThat(ex.getRequiredAmount()).isEqualByComparingTo(new BigDecimal("5.00"));
        assertThat(ex.getAvailableBalance()).isEqualByComparingTo(new BigDecimal("2.00"));
    }
}
