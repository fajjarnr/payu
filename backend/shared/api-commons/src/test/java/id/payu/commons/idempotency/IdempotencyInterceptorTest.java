package id.payu.commons.idempotency;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerMethod;

import java.lang.reflect.Method;
import java.security.Principal;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class IdempotencyInterceptorTest {

    private static final String KEY = "550e8400-e29b-41d4-a716-446655440000";

    @Test
    void shouldBindFingerprintToBodyAndPrincipal() throws Exception {
        IdempotencyService service = mock(IdempotencyService.class);
        IdempotencyInterceptor interceptor = new IdempotencyInterceptor(service, new ObjectMapper());
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/transfers");
        request.addHeader("X-Idempotency-Key", KEY);
        request.setContent("{ \"amount\": 100, \"account\": \"ACC-1\" }".getBytes());
        request.setUserPrincipal((Principal) () -> "user-1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        Method method = TestController.class.getMethod("create", Map.class);
        HandlerMethod handler = new HandlerMethod(new TestController(), method);
        AtomicBoolean handled = new AtomicBoolean();

        when(service.get(eq(KEY), any())).thenAnswer(invocation -> {
            Object requestFingerprint = invocation.getArgument(1);
            assertThat(requestFingerprint).isInstanceOf(Map.class);
            Map<?, ?> fingerprint = (Map<?, ?>) requestFingerprint;
            assertThat(fingerprint.get("body")).isEqualTo("{\"account\":\"ACC-1\",\"amount\":100}");
            assertThat(((Map<?, ?>) fingerprint.get("identity")).get("principal")).isEqualTo("user-1");
            return Optional.of(IdempotencyEntry.completed(KEY, "unused", 200, "{}",
                    java.util.Map.of("Location", "/api/v1/transfers/9"), "application/json"));
        });

        new IdempotencyRequestBodyFilter().doFilter(request, response,
                (wrapped, ignored) -> {
                    try {
                        handled.set(!interceptor.preHandle((HttpServletRequest) wrapped, response, handler));
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
        assertThat(handled).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
        // Loop 164 replay pin: stored headers are written back verbatim.
        assertThat(response.getHeader("Location")).isEqualTo("/api/v1/transfers/9");
    }

    @Test
    void inProgressDuplicateShouldReturnConflictNotThrow() throws Exception {
        IdempotencyService service = mock(IdempotencyService.class);
        IdempotencyInterceptor interceptor = new IdempotencyInterceptor(service, new ObjectMapper());
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/transfers");
        request.addHeader("X-Idempotency-Key", KEY);
        request.setContent("{ \"amount\": 100 }".getBytes());
        MockHttpServletResponse response = new MockHttpServletResponse();
        Method method = TestController.class.getMethod("create", Map.class);
        HandlerMethod handler = new HandlerMethod(new TestController(), method);

        // Concurrent duplicate: another request is in progress → get() throws
        when(service.get(eq(KEY), any())).thenThrow(
                new id.payu.api.common.exception.ConflictException(
                        "IDEMPOTENCY_IN_PROGRESS",
                        "A request with this Idempotency-Key is currently being processed"));

        new IdempotencyRequestBodyFilter().doFilter(request, response,
                (wrapped, ignored) -> {
                    try {
                        boolean proceed = interceptor.preHandle((HttpServletRequest) wrapped, response, handler);
                        assertThat(proceed).as("in-progress duplicate must not proceed to the controller").isFalse();
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });

        assertThat(response.getStatus())
                .as("in-progress duplicate must map to a clean 409, never a 500")
                .isEqualTo(409);
    }

    @Test
    void afterCompletionCapturesRawBodyFromSpringWrapper() throws Exception {
        // Loop 158 capture pin: with the response-caching filter's wrapper in
        // place, afterCompletion must store the RAW body string (unquoted) —
        // the service-side String passthrough prevents double-encoding.
        IdempotencyService service = mock(IdempotencyService.class);
        IdempotencyInterceptor interceptor = new IdempotencyInterceptor(service, new ObjectMapper());
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/transfers");
        request.addHeader("X-Idempotency-Key", KEY);
        request.setContent("{ \"amount\": 100 }".getBytes());
        Method method = TestController.class.getMethod("create", Map.class);
        HandlerMethod handler = new HandlerMethod(new TestController(), method);
        when(service.get(eq(KEY), any())).thenReturn(Optional.empty());
        when(service.startRequest(eq(KEY), any())).thenReturn(true);

        var springWrapper = new org.springframework.web.util.ContentCachingResponseWrapper(
                new MockHttpServletResponse());
        HttpServletRequest[] wrappedRef = new HttpServletRequest[1];
        new IdempotencyRequestBodyFilter().doFilter(request, springWrapper,
                (wrapped, ignored) -> {
                    try {
                        wrappedRef[0] = (HttpServletRequest) wrapped;
                        assertThat(interceptor.preHandle((HttpServletRequest) wrapped, springWrapper, handler))
                                .isTrue();
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });

        springWrapper.setStatus(201);
        springWrapper.setHeader("Location", "/api/v1/transfers/1");
        springWrapper.setHeader("ETag", "\"v1\"");
        springWrapper.setHeader("X-Not-Captured", "nope");
        springWrapper.setContentType("application/json");
        springWrapper.getWriter().write("{\"id\":1}");
        interceptor.afterCompletion(wrappedRef[0], springWrapper, handler, null);

        // Loop 164: allowlisted headers (Location/ETag only) + contentType
        // threaded through; X-Not-Captured must NOT be persisted.
        verify(service).storeResponse(eq(KEY), any(),
                eq(org.springframework.http.HttpStatus.CREATED), eq("{\"id\":1}"),
                eq(java.util.Map.of("Location", "/api/v1/transfers/1", "ETag", "\"v1\"")),
                eq("application/json"));
    }

    @RestController
    static class TestController {
        @PostMapping
        @Idempotent
        public void create(@RequestBody Map<String, Object> request) {
        }
    }
}
