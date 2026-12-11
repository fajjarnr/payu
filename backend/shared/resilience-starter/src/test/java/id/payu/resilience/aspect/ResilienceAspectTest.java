package id.payu.resilience.aspect;

import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.core.EventConsumer;
import io.github.resilience4j.core.Registry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryRegistry;
import io.github.resilience4j.timelimiter.TimeLimiter;
import io.github.resilience4j.core.registry.EntryAddedEvent;
import io.github.resilience4j.timelimiter.TimeLimiterRegistry;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Wiring characterization for {@link ResilienceAspect} (loop 54).
 * Scope honesty: the aspect bean is NOT registered by
 * ResilienceAutoConfiguration (no bean, no component scan in the
 * starter); the only live path today is consumers whose broad scan
 * picks up the @Component — backoffice (basePackages="id.payu").
 * These tests pin listener registration on that path, not fleet-wide
 * activation (a separate release decision, recorded in L-573).
 * Verify-only: subscription lambdas are not fired (event construction
 * per type is disproportionate), except the BUG-BE-099 dynamic-entry
 * consumer, which is captured and fired.
 */
class ResilienceAspectTest {

    @Test
    void registerCircuitBreakerSubscribesAllSevenEventTypes() {
        CircuitBreakerRegistry registry = mock(CircuitBreakerRegistry.class);
        CircuitBreaker.EventPublisher publisher = mock(CircuitBreaker.EventPublisher.class);
        CircuitBreaker breaker = mock(CircuitBreaker.class);
        when(breaker.getEventPublisher()).thenReturn(publisher);
        when(registry.getAllCircuitBreakers()).thenReturn(Set.of(breaker));

        aspectWith(registry, null, null, null).registerCircuitBreakerEventPublisher();

        verify(publisher).onEvent(any());
        verify(publisher).onSuccess(any());
        verify(publisher).onError(any());
        verify(publisher).onStateTransition(any());
        verify(publisher).onCallNotPermitted(any());
        verify(publisher).onFailureRateExceeded(any());
        verify(publisher).onSlowCallRateExceeded(any());
    }

    @Test
    void registerRetrySubscribesAllFourEventTypes() {
        RetryRegistry registry = mock(RetryRegistry.class);
        Retry.EventPublisher publisher = mock(Retry.EventPublisher.class);
        Retry retry = mock(Retry.class);
        when(retry.getEventPublisher()).thenReturn(publisher);
        when(registry.getAllRetries()).thenReturn(Set.of(retry));

        aspectWith(null, registry, null, null).registerRetryEventPublisher();

        verify(publisher).onEvent(any());
        verify(publisher).onRetry(any());
        verify(publisher).onError(any());
        verify(publisher).onSuccess(any());
    }

    @Test
    void registerBulkheadSubscribesAllFourEventTypes() {
        BulkheadRegistry registry = mock(BulkheadRegistry.class);
        Bulkhead.EventPublisher publisher = mock(Bulkhead.EventPublisher.class);
        Bulkhead bulkhead = mock(Bulkhead.class);
        when(bulkhead.getEventPublisher()).thenReturn(publisher);
        when(registry.getAllBulkheads()).thenReturn(Set.of(bulkhead));

        aspectWith(null, null, registry, null).registerBulkheadEventPublisher();

        verify(publisher).onEvent(any());
        verify(publisher).onCallPermitted(any());
        verify(publisher).onCallRejected(any());
        verify(publisher).onCallFinished(any());
    }

    @Test
    void registerTimeLimiterSubscribesAllFourEventTypes() {
        TimeLimiterRegistry registry = mock(TimeLimiterRegistry.class);
        TimeLimiter.EventPublisher publisher = mock(TimeLimiter.EventPublisher.class);
        TimeLimiter timeLimiter = mock(TimeLimiter.class);
        when(timeLimiter.getEventPublisher()).thenReturn(publisher);
        when(registry.getAllTimeLimiters()).thenReturn(Set.of(timeLimiter));

        aspectWith(null, null, null, registry).registerTimeLimiterEventPublisher();

        verify(publisher).onEvent(any());
        verify(publisher).onTimeout(any());
        verify(publisher).onError(any());
        verify(publisher).onSuccess(any());
    }

    @Test
    void initWithEmptyRegistriesRegistersEntryAddedHandlerAndDoesNotThrow() {
        CircuitBreakerRegistry cbRegistry = mock(CircuitBreakerRegistry.class);
        Registry.EventPublisher<CircuitBreaker> registryPublisher = mock(Registry.EventPublisher.class);
        when(cbRegistry.getAllCircuitBreakers()).thenReturn(Set.of());
        when(cbRegistry.getEventPublisher()).thenReturn(registryPublisher);
        RetryRegistry retryRegistry = mock(RetryRegistry.class);
        when(retryRegistry.getAllRetries()).thenReturn(Set.of());
        BulkheadRegistry bulkheadRegistry = mock(BulkheadRegistry.class);
        when(bulkheadRegistry.getAllBulkheads()).thenReturn(Set.of());
        TimeLimiterRegistry timeLimiterRegistry = mock(TimeLimiterRegistry.class);
        when(timeLimiterRegistry.getAllTimeLimiters()).thenReturn(Set.of());

        aspectWith(cbRegistry, retryRegistry, bulkheadRegistry, timeLimiterRegistry).init();

        verify(registryPublisher).onEntryAdded(any());
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void initEntryAddedConsumerSubscribesAddedBreaker() {
        CircuitBreakerRegistry cbRegistry = mock(CircuitBreakerRegistry.class);
        Registry.EventPublisher<CircuitBreaker> registryPublisher = mock(Registry.EventPublisher.class);
        when(cbRegistry.getAllCircuitBreakers()).thenReturn(Set.of());
        when(cbRegistry.getEventPublisher()).thenReturn(registryPublisher);
        RetryRegistry retryRegistry = mock(RetryRegistry.class);
        when(retryRegistry.getAllRetries()).thenReturn(Set.of());
        BulkheadRegistry bulkheadRegistry = mock(BulkheadRegistry.class);
        when(bulkheadRegistry.getAllBulkheads()).thenReturn(Set.of());
        TimeLimiterRegistry timeLimiterRegistry = mock(TimeLimiterRegistry.class);
        when(timeLimiterRegistry.getAllTimeLimiters()).thenReturn(Set.of());

        aspectWith(cbRegistry, retryRegistry, bulkheadRegistry, timeLimiterRegistry).init();

        ArgumentCaptor<EventConsumer> captor = ArgumentCaptor.forClass(EventConsumer.class);
        verify(registryPublisher).onEntryAdded(captor.capture());

        CircuitBreaker.EventPublisher addedPublisher = mock(CircuitBreaker.EventPublisher.class);
        CircuitBreaker addedBreaker = mock(CircuitBreaker.class);
        when(addedBreaker.getEventPublisher()).thenReturn(addedPublisher);
        EntryAddedEvent event = mock(EntryAddedEvent.class);
        when(event.getAddedEntry()).thenReturn(addedBreaker);


        captor.getValue().consumeEvent(event);

        verify(addedPublisher).onStateTransition(any());
        verify(addedPublisher).onError(any());
        verify(addedPublisher).onCallNotPermitted(any());
    }

    private ResilienceAspect aspectWith(
            CircuitBreakerRegistry cbRegistry,
            RetryRegistry retryRegistry,
            BulkheadRegistry bulkheadRegistry,
            TimeLimiterRegistry timeLimiterRegistry) {
        return new ResilienceAspect(
                cbRegistry != null ? cbRegistry : mock(CircuitBreakerRegistry.class),
                retryRegistry != null ? retryRegistry : mock(RetryRegistry.class),
                bulkheadRegistry != null ? bulkheadRegistry : mock(BulkheadRegistry.class),
                timeLimiterRegistry != null ? timeLimiterRegistry : mock(TimeLimiterRegistry.class));
    }
}
