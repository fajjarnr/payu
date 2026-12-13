package id.payu.saga.config;

import id.payu.saga.config.SagaAutoConfiguration.SagaCleanupService;
import id.payu.saga.config.SagaAutoConfiguration.SagaConfigurationValidator;
import id.payu.saga.repository.SagaRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.lang.reflect.Method;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Characterization of {@link SagaAutoConfiguration} internals (loop 67):
 * {@code SagaCleanupService} runtime gate + threshold computation,
 * {@code SagaConfigurationValidator} fail-fast rules (boundaries pinned),
 * {@code SagaProperties} defaults (minus the removed decorative
 * {@code persistent} knob, loop 190), and the bean-condition reflection
 * contract. Direct instantiation is deliberate — the auto-configuration
 * carries component/JPA scanning that a context runner would drag in;
 * {@code SagaEventPublisher} is already covered by
 * SagaEventPublisherOutboxTest. Note the cleanup has TWO gates: bean-level
 * {@code cleanup-enabled} (reflection-pinned below) and the runtime guard
 * exercised here.
 */
class SagaAutoConfigurationInternalsTest {

    // ---------- SagaProperties defaults ----------

    @Test
    void propertiesDefaultsArePinned() {
        SagaProperties props = new SagaProperties();
        assertThat(props.isEnabled()).isTrue();
        // SAGA-PERSISTENT-PROPERTY-UNREAD-001 (loop 190): `persistent` was
        // declared and pinned here but read by no production code — saga
        // persistence is unconditional (@EntityScan/@EnableJpaRepositories on
        // SagaAutoConfiguration). Field removed; pin keeps it from regrowing
        // as another decorative knob.
        assertThatCode(() -> SagaProperties.class.getDeclaredField("persistent"))
                .isInstanceOf(NoSuchFieldException.class);
        assertThat(props.isCompensationEnabled()).isTrue();
        assertThat(props.getDefaultTimeout()).isEqualTo(Duration.ofMinutes(5));
        assertThat(props.getDefaultStepTimeout()).isEqualTo(Duration.ofSeconds(30));
        assertThat(props.getDefaultMaxRetries()).isEqualTo(3);
        assertThat(props.getDefaultRetryDelay()).isEqualTo(Duration.ofSeconds(1));
        assertThat(props.isMonitoringEnabled()).isTrue();
        assertThat(props.isEventsEnabled()).isTrue();
        assertThat(props.getEventTopic()).isEqualTo("saga.events");
        assertThat(props.isCleanupEnabled()).isTrue();
        assertThat(props.getRetentionPeriod()).isEqualTo(Duration.ofDays(30));
        assertThat(props.getCleanupSchedule()).isEqualTo("0 0 2 * * ?");
        assertThat(props.isOptimisticLocking()).isTrue();
        assertThat(props.getMaxParallelSagas()).isEqualTo(100);
        assertThat(props.getThreadPoolSize()).isEqualTo(10);
        assertThat(props.isReactiveEnabled()).isTrue();
    }

    // ---------- SagaCleanupService ----------

    @Test
    void cleanupEnabledDeletesWithThresholdWithinBoundsAroundCall() {
        SagaRepository repository = mock(SagaRepository.class);
        SagaProperties props = new SagaProperties();
        Duration retention = Duration.ofDays(7);
        props.setRetentionPeriod(retention);
        SagaCleanupService service = new SagaCleanupService(repository, props);

        Instant before = Instant.now();
        service.cleanupOldSagas();
        Instant after = Instant.now();

        ArgumentCaptor<Instant> captor = ArgumentCaptor.forClass(Instant.class);
        verify(repository, times(1)).deleteOldCompletedSagas(captor.capture());
        assertThat(captor.getValue()).satisfies(t -> {
            assertThat(t.isBefore(before.minus(retention))).isFalse();
            assertThat(t.isAfter(after.minus(retention))).isFalse();
        });
    }

    @Test
    void cleanupDisabledNeverTouchesRepository() {
        SagaRepository repository = mock(SagaRepository.class);
        SagaProperties props = new SagaProperties();
        props.setCleanupEnabled(false);
        new SagaCleanupService(repository, props).cleanupOldSagas();
        verify(repository, never()).deleteOldCompletedSagas(org.mockito.ArgumentMatchers.any());
    }

    // ---------- SagaConfigurationValidator ----------

    @Test
    void validatorAcceptsDefaultsAndBoundaries() {
        assertThatCode(() -> new SagaConfigurationValidator(new SagaProperties()).validate())
                .doesNotThrowAnyException();

        SagaProperties zeroRetries = new SagaProperties();
        zeroRetries.setDefaultMaxRetries(0);
        assertThatCode(() -> new SagaConfigurationValidator(zeroRetries).validate())
                .doesNotThrowAnyException();

        SagaProperties oneMillis = new SagaProperties();
        oneMillis.setDefaultTimeout(Duration.ofMillis(1));
        assertThatCode(() -> new SagaConfigurationValidator(oneMillis).validate())
                .doesNotThrowAnyException();
    }

    @Test
    void validatorRejectsNegativeRetriesWithExactMessage() {
        SagaProperties props = new SagaProperties();
        props.setDefaultMaxRetries(-1);
        assertThatThrownBy(() -> new SagaConfigurationValidator(props).validate())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Saga defaultMaxRetries must be >= 0");
    }

    @Test
    void validatorRejectsZeroAndNegativeTimeoutWithExactMessage() {
        SagaProperties zero = new SagaProperties();
        zero.setDefaultTimeout(Duration.ZERO);
        assertThatThrownBy(() -> new SagaConfigurationValidator(zero).validate())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Saga defaultTimeout must be positive");

        SagaProperties negative = new SagaProperties();
        negative.setDefaultTimeout(Duration.ofSeconds(-5));
        assertThatThrownBy(() -> new SagaConfigurationValidator(negative).validate())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Saga defaultTimeout must be positive");
    }

    @Test
    void validatorRejectsNullTimeoutWithSameMessage() {
        SagaProperties props = new SagaProperties();
        props.setDefaultTimeout(null);
        assertThatThrownBy(() -> new SagaConfigurationValidator(props).validate())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Saga defaultTimeout must be positive");
    }

    // ---------- Bean-condition reflection contract ----------

    @Test
    void classLevelConditionsPinSagaGate() {
        ConditionalOnProperty onProperty = SagaAutoConfiguration.class.getAnnotation(ConditionalOnProperty.class);
        assertThat(onProperty).isNotNull();
        assertThat(onProperty.prefix()).isEqualTo("payu.saga");
        assertThat(onProperty.name()).containsExactly("enabled");
        assertThat(onProperty.havingValue()).isEqualTo("true");
        assertThat(onProperty.matchIfMissing()).isTrue();

        ConditionalOnClass onClass = SagaAutoConfiguration.class.getAnnotation(ConditionalOnClass.class);
        assertThat(onClass).isNotNull();
        assertThat(onClass.value()).contains(SagaRepository.class);
    }

    @Test
    void featureBeansCarryPropertyGatesAndTypeBackOff() throws Exception {
        assertFeatureGate("sagaMonitorService", SagaRepository.class, "monitoring-enabled");
        assertFeatureGate("sagaRecoveryService", SagaRepository.class, "compensation-enabled");
        assertFeatureGate("sagaCleanupService", SagaRepository.class, "cleanup-enabled");

        Method publisher = SagaAutoConfiguration.class.getMethod("sagaEventPublisher", id.payu.outbox.service.OutboxService.class);
        ConditionalOnProperty gate = publisher.getAnnotation(ConditionalOnProperty.class);
        assertThat(gate).isNotNull();
        assertThat(gate.prefix()).isEqualTo("payu.saga");
        assertThat(gate.havingValue()).isEqualTo("true");
        assertThat(gate.name()).containsExactly("events-enabled");
        assertThat(gate.matchIfMissing()).isTrue();
        // SAGA-KAFKA-CONDITION-001 fixed: vestigial @ConditionalOnClass(KafkaTemplate)
        // removed — publisher routes through OutboxService only (AUDIT-048).
        assertThat(publisher.getAnnotation(ConditionalOnClass.class)).isNull();
        assertTypeBackOff(publisher);
    }

    @Test
    void validatorBeanIsUnconditional() throws Exception {
        Method validator = SagaAutoConfiguration.class.getMethod("sagaConfigurationValidator");
        assertThat(validator.getAnnotation(ConditionalOnProperty.class)).isNull();
        assertThat(validator.getAnnotation(ConditionalOnMissingBean.class)).isNull();
        assertThat(validator.getAnnotation(ConditionalOnClass.class)).isNull();
    }

    private void assertFeatureGate(String methodName, Class<?> paramType, String expectedProperty) throws Exception {
        Method method = SagaAutoConfiguration.class.getMethod(methodName, paramType);
        ConditionalOnProperty gate = method.getAnnotation(ConditionalOnProperty.class);
        assertThat(gate).as(methodName).isNotNull();
        assertThat(gate.prefix()).as(methodName).isEqualTo("payu.saga");
        assertThat(gate.name()).as(methodName).containsExactly(expectedProperty);
        assertThat(gate.havingValue()).as(methodName).isEqualTo("true");
        assertThat(gate.matchIfMissing()).as(methodName).isTrue();
        assertTypeBackOff(method);
    }

    private void assertTypeBackOff(Method method) {
        ConditionalOnMissingBean backOff = method.getAnnotation(ConditionalOnMissingBean.class);
        assertThat(backOff).as(method.getName()).isNotNull();
        assertThat(backOff.value()).as(method.getName()).isEmpty();
        assertThat(backOff.type()).as(method.getName()).isEmpty();
    }
}
