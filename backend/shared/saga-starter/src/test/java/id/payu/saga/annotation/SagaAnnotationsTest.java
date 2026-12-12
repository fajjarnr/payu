package id.payu.saga.annotation;

import id.payu.saga.config.SagaAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reflection contract pins for the bare {@link EnableSaga} marker
 * (loop 166): {@code @SagaOrchestration} was deleted outright (zero
 * consumers ever; behavior promises duplicated the {@code payu.saga.*}
 * property channel) and {@code @EnableSaga} keeps no attributes.
 */
class SagaAnnotationsTest {

    @Test
    void enableSagaIsBareImportMarker() throws Exception {
        assertThat(EnableSaga.class.getAnnotation(Target.class).value())
                .containsExactly(ElementType.TYPE);
        assertThat(EnableSaga.class.getAnnotation(Retention.class).value())
                .isEqualTo(RetentionPolicy.RUNTIME);
        assertThat(EnableSaga.class.isAnnotationPresent(Documented.class)).isTrue();
        assertThat(EnableSaga.class.getAnnotation(Import.class).value())
                .containsExactly(SagaAutoConfiguration.class);

        // Bare marker: no attributes at all (loop 166 deletion).
        assertThat(EnableSaga.class.getDeclaredMethods()).isEmpty();
    }
}
