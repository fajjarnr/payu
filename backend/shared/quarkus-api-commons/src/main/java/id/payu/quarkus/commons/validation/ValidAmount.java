package id.payu.quarkus.commons.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.PARAMETER;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

/**
 * Validates monetary amount for transactions.
 * Ensures amount is positive and within allowed range.
 * <p>
 * Ported from the Spring twin in loop 191 (QUARKUS-VALIDAMOUNT-PARITY-001):
 * enforcement now lives in {@link AmountValidator} with configurable
 * min/max/currency instead of the former {@code @DecimalMin}/{@code @Digits}
 * composition. Amounts in {@code min}/{@code max} are expressed in cents
 * (effective defaults 10.00–2,500,000.00 IDR), and generic digits/scale
 * enforcement is dropped — exactly like the Spring twin.
 */
@Target({FIELD, PARAMETER})
@Retention(RUNTIME)
@Constraint(validatedBy = AmountValidator.class)
@Documented
public @interface ValidAmount {

    String message() default "Invalid amount";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /**
     * Minimum allowed amount (inclusive), in cents.
     */
    long min() default 1000;

    /**
     * Maximum allowed amount (inclusive), in cents.
     * Use Long.MAX_VALUE for no upper limit.
     */
    long max() default 250000000;

    /**
     * Currency code for the amount.
     */
    String currency() default "IDR";
}
