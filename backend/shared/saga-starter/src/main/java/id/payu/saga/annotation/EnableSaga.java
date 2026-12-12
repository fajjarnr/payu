package id.payu.saga.annotation;

import id.payu.saga.config.SagaAutoConfiguration;
import org.springframework.context.annotation.Import;

import java.lang.annotation.*;

/**
 * Annotation to enable saga pattern support in a Spring Boot application.
 * Add this to your main application class or configuration.
 *
 * <p>Marker only (loop 166): configuration lives in {@code payu.saga.*}
 * properties ({@code SagaProperties}). The former behavior-promising
 * attributes ({@code basePackages}, {@code enablePersistence},
 * {@code enableMonitoring}, {@code enableCompensation}) were never read
 * by any code and duplicated that property channel — deleted under
 * SAGA-ANNOTATION-UNREAD-001.
 */
@Target({ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Import(SagaAutoConfiguration.class)
public @interface EnableSaga {
}
