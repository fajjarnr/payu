package id.payu.quarkus.commons.money;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Behavioral characterization of {@link Money} (loop 53) mirroring the
 * Spring sibling's MoneyTest contract: scale-4 HALF_EVEN normalization
 * (AGENTS.md money rule), arithmetic guards, currency validation.
 * Plain JUnit assertions; AssertJ joined test scope in loop 78, Mockito still absent.
 */
class MoneyTest {

    private static void assertAmount(String expectedPlain, Money money) {
        assertEquals(new BigDecimal(expectedPlain).setScale(4), money.getAmount());
    }

    @Test
    void factoryNormalizesScale4HalfEven() {
        assertAmount("100.5556", Money.of("100.55555", "IDR")); // tie, 5 is odd -> up
        assertAmount("100.5454", Money.of("100.54545", "IDR")); // tie, 4 is even -> stay
        assertAmount("100.5454", Money.of("100.54535", "IDR")); // tie, 3 is odd -> up
        assertAmount("100.0000", Money.of(new BigDecimal("100")));
        assertEquals("IDR", Money.of("100", "idr").getCurrencyCode());
        assertEquals("IDR", Money.of(new BigDecimal("100")).getCurrencyCode());
    }

    @Test
    void factoryRejectsNullsBadAmountAndBadCurrency() {
        assertThrows(NullPointerException.class, () -> Money.of((BigDecimal) null, "IDR"));
        assertThrows(NullPointerException.class, () -> Money.of(new BigDecimal("1"), (String) null));
        assertThrows(IllegalArgumentException.class, () -> Money.of("not-a-number", "IDR"));
        assertThrows(IllegalArgumentException.class, () -> Money.of("100", "ZZ"));
    }

    @Test
    void addAndSubtractSameCurrency() {
        Money hundred = Money.of("100", "IDR");
        assertAmount("150.0000", hundred.add(Money.of("50", "IDR")));
        assertAmount("50.0000", hundred.subtract(Money.of("50", "IDR")));
        assertAmount("0.0000", hundred.subtract(hundred));
    }

    @Test
    void subtractBelowZeroThrows() {
        // Intentional non-negative-balance business rule (pinned, loop 53):
        // subtract() specifically refuses a negative result.
        assertThrows(IllegalArgumentException.class,
                () -> Money.of("50", "IDR").subtract(Money.of("100", "IDR")));
    }

    @Test
    void currencyMismatchThrows() {
        Money idr = Money.of("100", "IDR");
        Money usd = Money.of("100", "USD");
        assertThrows(IllegalArgumentException.class, () -> idr.add(usd));
        assertThrows(IllegalArgumentException.class, () -> idr.subtract(usd));
        assertThrows(IllegalArgumentException.class, () -> idr.compareTo(usd));
    }

    @Test
    void multiplyAndDivideApplyScale4HalfEven() {
        assertAmount("150.0000", Money.of("100", "IDR").multiply(new BigDecimal("1.5")));
        assertAmount("33.3333", Money.of("100", "IDR").divide(new BigDecimal("3")));
        assertAmount("33.3333", Money.of("100", "IDR").divide(3L));
        assertAmount("25.0000", Money.of("100", "IDR").divide(4L));
    }

    @Test
    void divideByZeroThrowsInBothOverloads() {
        Money hundred = Money.of("100", "IDR");
        assertThrows(ArithmeticException.class, () -> hundred.divide(BigDecimal.ZERO));
        assertThrows(ArithmeticException.class, () -> hundred.divide(0L));
    }

    @Test
    void predicatesAndComparisons() {
        Money hundred = Money.of("100", "IDR");
        Money fifty = Money.of("50", "IDR");
        assertTrue(hundred.isPositive());
        assertTrue(hundred.isPositiveOrZero());
        assertFalse(hundred.isZero());
        assertFalse(hundred.isNegative());
        assertTrue(Money.ZERO.isZero());
        assertTrue(Money.of("-1", "IDR").isNegative());
        assertTrue(hundred.isGreaterThan(fifty));
        assertTrue(hundred.isGreaterThanOrEqualTo(hundred));
        assertTrue(fifty.isLessThan(hundred));
        assertTrue(fifty.isLessThanOrEqualTo(fifty));
        assertSame(fifty, hundred.min(fifty));
        assertSame(hundred, hundred.max(fifty));
        assertEquals(0, hundred.compareTo(Money.of("100.0000", "IDR")));
    }

    @Test
    void equalsIsScaleInsensitiveAndHashConsistent() {
        Money a = Money.of("100.0", "IDR");
        Money b = Money.of("100.00", "IDR");
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertFalse(a.equals(null));
        assertFalse(a.equals(Money.of("100", "USD")));
    }

    @Test
    void percentagesOnCleanValues() {
        Money thousand = Money.of("1000", "IDR");
        assertAmount("1100.0000", thousand.addPercentage(new BigDecimal("10")));
        assertAmount("900.0000", thousand.subtractPercentage(new BigDecimal("10")));
        assertAmount("100.0000", thousand.percentage(new BigDecimal("10")));
    }

    @Test
    void convertToSameCurrencyReturnsThisWithoutCallingConverter() {
        AtomicInteger calls = new AtomicInteger();
        CurrencyConverter counting = (amount, from, to) -> {
            calls.incrementAndGet();
            return amount;
        };
        Money idr = Money.of("100", "IDR");
        assertSame(idr, idr.convertTo("IDR", counting));
        // Loop 53 fix: lower-case target must also short-circuit (normalized before compare)
        assertSame(idr, idr.convertTo("idr", counting));
        assertEquals(0, calls.get());
    }

    @Test
    void convertToInvalidTargetRejectedBeforeConverterRuns() {
        AtomicInteger calls = new AtomicInteger();
        CurrencyConverter counting = (amount, from, to) -> {
            calls.incrementAndGet();
            return amount;
        };
        assertThrows(IllegalArgumentException.class,
                () -> Money.of("100", "IDR").convertTo("ZZ", counting));
        assertEquals(0, calls.get());
    }

    @Test
    void convertToOtherCurrencyDelegatesAndNormalizesTarget() {
        Money converted = Money.of("10000", "IDR")
                .convertTo("usd", (amount, from, to) -> {
                    assertEquals("IDR", from);
                    assertEquals("USD", to);
                    return amount.divide(new BigDecimal("16000"), 4, java.math.RoundingMode.HALF_EVEN);
                });
        assertEquals("USD", converted.getCurrencyCode());
        assertAmount("0.6250", converted);
    }

    @Test
    void negateAbsAndToString() {
        assertAmount("-5.0000", Money.of("5", "IDR").negate());
        assertAmount("5.0000", Money.of("-5", "IDR").abs());
        assertEquals("IDR 100.0000", Money.of("100", "IDR").toString());
    }
}
