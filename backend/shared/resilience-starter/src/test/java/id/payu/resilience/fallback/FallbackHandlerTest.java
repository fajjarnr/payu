package id.payu.resilience.fallback;

import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.ratelimiter.RequestNotPermitted;
import io.github.resilience4j.retry.MaxRetriesExceededException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Characterization of {@link FallbackHandler} (loop 62). Scope honesty:
 * the handler is a {@code @RestControllerAdvice} with no bean registration
 * in the starter — it is live only in backoffice (broad
 * {@code basePackages="id.payu"} scan) and dormant in the other services.
 * Direct method calls pin the response-map + annotation HTTP contract
 * regardless of activation. Resilience4j 2.4.0 exception types expose only
 * static factories (no public ctors), so they are mocked.
 */
class FallbackHandlerTest {

    private final FallbackHandler handler = new FallbackHandler();

    @Test
    void circuitBreakerOpenMapsToRes001WithBreakerName() {
        CallNotPermittedException ex = mock(CallNotPermittedException.class);
        when(ex.getMessage()).thenReturn("breaker open");
        when(ex.getCausingCircuitBreakerName()).thenReturn("payments");

        Map<String, Object> response = handler.handleCircuitBreakerOpen(ex);

        assertThat(response)
                .containsEntry("error", "SERVICE_UNAVAILABLE")
                .containsEntry("errorCode", "RES_001")
                .containsEntry("retryAfter", "30s")
                .containsEntry("circuitBreakerName", "payments");
    }

    @Test
    void rateLimitMapsToRes002() {
        RequestNotPermitted ex = mock(RequestNotPermitted.class);
        when(ex.getMessage()).thenReturn("slow down");
        Map<String, Object> response = handler.handleRateLimitExceeded(ex);
        assertThat(response)
                .containsEntry("error", "TOO_MANY_REQUESTS")
                .containsEntry("errorCode", "RES_002")
                .doesNotContainKey("retryAfter");
    }

    @Test
    void bulkheadFullMapsToRes003() {
        BulkheadFullException ex = mock(BulkheadFullException.class);
        when(ex.getMessage()).thenReturn("full");
        Map<String, Object> response = handler.handleBulkheadFull(ex);
        assertThat(response)
                .containsEntry("error", "SERVICE_BUSY")
                .containsEntry("errorCode", "RES_003");
    }

    @Test
    void timeoutMapsToRes004() {
        Map<String, Object> response = handler.handleTimeout(new TimeoutException("slow"));
        assertThat(response)
                .containsEntry("error", "REQUEST_TIMEOUT")
                .containsEntry("errorCode", "RES_004");
    }

    @Test
    void retryExhaustedMapsToRes005WithRetryAfter() {
        MaxRetriesExceededException ex = mock(MaxRetriesExceededException.class);
        when(ex.getMessage()).thenReturn("exhausted");
        Map<String, Object> response = handler.handleResilienceException(ex);
        assertThat(response)
                .containsEntry("error", "RETRY_EXHAUSTED")
                .containsEntry("errorCode", "RES_005")
                .containsEntry("retryAfter", "60s");
    }

    @Test
    void staticCircuitBreakerResponseCarriesParseableTimestamp() {
        Map<String, Object> response = FallbackHandler.getCircuitBreakerOpenResponse("payments");
        assertThat(response)
                .containsEntry("error", "SERVICE_UNAVAILABLE")
                .containsEntry("errorCode", "RES_001")
                .containsEntry("retryAfter", "30s");
        assertThatCode(() -> Instant.parse((String) response.get("timestamp")))
                .doesNotThrowAnyException();
    }

    @Test
    void staticBulkheadResponseCarriesParseableTimestamp() {
        Map<String, Object> response = FallbackHandler.getBulkheadFullResponse("payments");
        assertThat(response)
                .containsEntry("error", "SERVICE_BUSY")
                .containsEntry("errorCode", "RES_003")
                .containsEntry("retryAfter", "5s");
        assertThatCode(() -> Instant.parse((String) response.get("timestamp")))
                .doesNotThrowAnyException();
    }

    @Test
    void responseStatusAndExceptionHandlerAnnotationsPinHttpContract() throws Exception {
        assertStatus("handleCircuitBreakerOpen", CallNotPermittedException.class,
                HttpStatus.SERVICE_UNAVAILABLE, CallNotPermittedException.class);
        assertStatus("handleRateLimitExceeded", RequestNotPermitted.class,
                HttpStatus.TOO_MANY_REQUESTS, RequestNotPermitted.class);
        assertStatus("handleBulkheadFull", BulkheadFullException.class,
                HttpStatus.SERVICE_UNAVAILABLE, BulkheadFullException.class);
        assertStatus("handleTimeout", Exception.class,
                HttpStatus.REQUEST_TIMEOUT, TimeoutException.class);
        assertStatus("handleResilienceException", Exception.class,
                HttpStatus.SERVICE_UNAVAILABLE, MaxRetriesExceededException.class);
    }

    private void assertStatus(String methodName, Class<?> paramType,
                              HttpStatus expectedStatus, Class<? extends Throwable> expectedHandled) throws Exception {
        Method method = FallbackHandler.class.getMethod(methodName, paramType);
        assertThat(method.getAnnotation(ResponseStatus.class).value())
                .as(methodName).isEqualTo(expectedStatus);
        assertThat(java.util.Arrays.asList(method.getAnnotation(ExceptionHandler.class).value()))
                .as(methodName).contains(expectedHandled);
    }
}
