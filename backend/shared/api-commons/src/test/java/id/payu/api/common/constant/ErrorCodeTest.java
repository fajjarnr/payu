package id.payu.api.common.constant;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Registry invariant pins for {@link ErrorCode} (loop 82) via declared-field
 * reflection (getDeclaredFields, not getFields — a field losing `public`
 * is exactly the regression this guards). Relational invariants across the
 * whole registry, not per-literal echoes: count, modifiers, code == field
 * name, non-blank code/message, code uniqueness. Message uniqueness is
 * deliberately NOT pinned (duplicate messages are legitimate; codes are
 * the identifiers). Bare Tags-style literals are likewise not echoed here —
 * only the cross-field invariants and two semantic spot pins.
 */
class ErrorCodeTest {

    private List<Field> errorInfoFields() {
        List<Field> fields = new ArrayList<>();
        for (Field field : ErrorCode.class.getDeclaredFields()) {
            if (field.getType() == ErrorCode.ErrorInfo.class) {
                fields.add(field);
            }
        }
        return fields;
    }

    private ErrorCode.ErrorInfo value(Field field) {
        try {
            return (ErrorCode.ErrorInfo) field.get(null);
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void registryHasExactly105Entries() {
        assertThat(errorInfoFields()).hasSize(105);
    }

    @Test
    void everyEntryIsPublicStaticFinalWithCodeMatchingFieldName() {
        for (Field field : errorInfoFields()) {
            assertThat(Modifier.isPublic(field.getModifiers())).as(field.getName()).isTrue();
            assertThat(Modifier.isStatic(field.getModifiers())).as(field.getName()).isTrue();
            assertThat(Modifier.isFinal(field.getModifiers())).as(field.getName()).isTrue();

            ErrorCode.ErrorInfo info = value(field);
            assertThat(info.getCode()).as(field.getName()).isEqualTo(field.getName());
            assertThat(info.getCode()).as(field.getName()).isNotBlank();
            assertThat(info.getMessage()).as(field.getName()).isNotBlank();
        }
    }

    @Test
    void codesAreUniqueAcrossRegistry() {
        Set<String> codes = new HashSet<>();
        for (Field field : errorInfoFields()) {
            codes.add(value(field).getCode());
        }
        assertThat(codes).hasSize(errorInfoFields().size());
    }

    @Test
    void spotPinsValidationAndServiceUnavailable() {
        assertThat(ErrorCode.VALIDATION_ERROR.getCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(ErrorCode.VALIDATION_ERROR.getMessage()).isEqualTo("Request validation failed");
        assertThat(ErrorCode.SERVICE_UNAVAILABLE.getCode()).isEqualTo("SERVICE_UNAVAILABLE");
        assertThat(ErrorCode.SERVICE_UNAVAILABLE.getMessage())
                .isEqualTo("Service temporarily unavailable");
    }
}
