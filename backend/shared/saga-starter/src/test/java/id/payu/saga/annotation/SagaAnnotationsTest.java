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
 * Reflection contract pins for {@link SagaOrchestration} and
 * {@link EnableSaga} (loop 84). Both annotations currently have zero
 * consumers/reads in saga-starter main (SagaAutoConfiguration binds
 * SagaProperties, not EnableSaga attributes) — ticketed
 * SAGA-ANNOTATION-UNREAD-001; pins record today's contract as-is.
 */
class SagaAnnotationsTest {

    @Test
    void sagaOrchestrationStructureAndDefaults() throws Exception {
        assertThat(SagaOrchestration.class.getAnnotation(Target.class).value())
                .containsExactly(ElementType.TYPE);
        assertThat(SagaOrchestration.class.getAnnotation(Retention.class).value())
                .isEqualTo(RetentionPolicy.RUNTIME);
        assertThat(SagaOrchestration.class.isAnnotationPresent(Documented.class)).isTrue();

        // value() is required — no default exists.
        assertThat(SagaOrchestration.class.getMethod("value").getDefaultValue()).isNull();
        assertThat(SagaOrchestration.class.getMethod("description").getDefaultValue()).isEqualTo("");
        assertThat(SagaOrchestration.class.getMethod("persistent").getDefaultValue()).isEqualTo(true);
        assertThat(SagaOrchestration.class.getMethod("compensating").getDefaultValue()).isEqualTo(true);
        assertThat(SagaOrchestration.class.getMethod("timeoutMs").getDefaultValue()).isEqualTo(300000L);
        assertThat(SagaOrchestration.class.getMethod("publishEvents").getDefaultValue()).isEqualTo(true);
        assertThat(SagaOrchestration.class.getMethod("eventTopic").getDefaultValue())
                .isEqualTo("saga.events");
    }

    @Test
    void enableSagaImportsAutoConfigurationWithTrueDefaults() throws Exception {
        assertThat(EnableSaga.class.getAnnotation(Target.class).value())
                .containsExactly(ElementType.TYPE);
        assertThat(EnableSaga.class.getAnnotation(Retention.class).value())
                .isEqualTo(RetentionPolicy.RUNTIME);
        assertThat(EnableSaga.class.isAnnotationPresent(Documented.class)).isTrue();
        assertThat(EnableSaga.class.getAnnotation(Import.class).value())
                .containsExactly(SagaAutoConfiguration.class);

        assertThat(((String[]) EnableSaga.class.getMethod("basePackages").getDefaultValue()))
                .isEmpty();
        assertThat(EnableSaga.class.getMethod("enablePersistence").getDefaultValue()).isEqualTo(true);
        assertThat(EnableSaga.class.getMethod("enableMonitoring").getDefaultValue()).isEqualTo(true);
        assertThat(EnableSaga.class.getMethod("enableCompensation").getDefaultValue()).isEqualTo(true);
    }
}
