package id.payu.commons.idempotency;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerMethod;

import java.lang.reflect.Method;
import java.security.Principal;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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


    // Loop 175: failure semantics — a failed outcome must never poison the
    // key for 24h. Default (cacheErrors=false): evict the in-progress marker
    // so the same key may retry. Opt-in cacheErrors=true: non-2xx RESPONSES
    // store as COMPLETED with the real body; exceptions still always evict.

    private HttpServletRequest wrappedRequest(IdempotencyService service, Method method) throws Exception {
        // afterCompletion reads request attributes set by preHandle; the
        // wrapper harness above loses the request reference, so stash it via
        // a fresh preHandle pass is avoided — attributes are set directly
        // through a real preHandle on a capturing filter chain instead.
        org.springframework.web.util.ContentCachingResponseWrapper[] holder = new org.springframework.web.util.ContentCachingResponseWrapper[1];
        HttpServletRequest[] reqHolder = new HttpServletRequest[1];
        IdempotencyInterceptor interceptor = new IdempotencyInterceptor(service, new ObjectMapper());
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/transfers");
        request.addHeader("X-Idempotency-Key", KEY);
        request.setContent("{ \"amount\": 100 }".getBytes());
        HandlerMethod handler = new HandlerMethod(new TestController(), method);
        when(service.get(eq(KEY), any())).thenReturn(Optional.empty());
        when(service.startRequest(eq(KEY), any())).thenReturn(true);
        holder[0] = new org.springframework.web.util.ContentCachingResponseWrapper(new MockHttpServletResponse());
        new IdempotencyRequestBodyFilter().doFilter(request, holder[0],
                (wrapped, ignored) -> {
                    try {
                        reqHolder[0] = (HttpServletRequest) wrapped;
                        assertThat(interceptor.preHandle((HttpServletRequest) wrapped, holder[0], handler)).isTrue();
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
        return reqHolder[0];
    }

    @Test
    void afterCompletionNon2xxDefaultAnnotationEvictsInProgress() throws Exception {
        IdempotencyService service = mock(IdempotencyService.class);
        IdempotencyInterceptor interceptor = new IdempotencyInterceptor(service, new ObjectMapper());
        Method method = TestController.class.getMethod("create", Map.class);
        HttpServletRequest wrapped = wrappedRequest(service, method);
        var springWrapper = new org.springframework.web.util.ContentCachingResponseWrapper(new MockHttpServletResponse());
        springWrapper.setStatus(422);
        springWrapper.setContentType("application/json");
        springWrapper.getWriter().write("{\"error\":\"insufficient\"}");

        interceptor.afterCompletion(wrapped, springWrapper, null, null);

        verify(service).delete(KEY);
        verify(service, never()).storeResponse(anyString(), any(), any(), any(), any(), anyString());
    }

    @Test
    void asyncHandlerIsNotRejectedOnAsyncRedispatch() throws Exception {
        // INVESTMENT-BUY-CONFLICT-001 root cause: Spring re-invokes preHandle
        // with DispatcherType.ASYNC after a CompletableFuture handler
        // completes. The second pass saw the claim from the first pass and
        // rejected the already-successful operation with 409 in-progress.
        IdempotencyStressTest.InMemoryRepository repo = new IdempotencyStressTest.InMemoryRepository();
        ObjectMapper mapper = new ObjectMapper();
        IdempotencyService service = new IdempotencyService(repo, mapper);
        IdempotencyInterceptor interceptor = new IdempotencyInterceptor(service, mapper);
        AsyncTestController controller = new AsyncTestController();
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
                .addInterceptors(interceptor)
                .addFilters(new IdempotencyRequestBodyFilter(), new IdempotencyResponseBodyFilter())
                .build();

        MvcResult started = mvc.perform(post("/api/v1/async-ops")
                        .header("X-Idempotency-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        MvcResult asyncResult = mvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(asyncResult.getResponse().getContentAsString()).contains("\"ok\":true");

        assertThat(controller.invocations).as("controller invocations").hasValue(1);
        assertThat(repo.saveIfAbsentCount).as("saveIfAbsent calls").hasValue(1);
        IdempotencyEntry entry = repo.findByKey(IdempotencyKey.of(KEY)).orElseThrow();
        assertThat(entry.getStatus()).isEqualTo(EntryStatus.COMPLETED);
        assertThat(entry.getResponseBody()).isEqualTo("{\"ok\":true}");

        // A retry with the same key replays the stored body without re-running
        // the controller.
        MvcResult retry = mvc.perform(post("/api/v1/async-ops")
                        .header("X-Idempotency-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true))
                .andReturn();
        assertThat(retry.getResponse().getContentAsString()).contains("\"ok\":true");
        assertThat(controller.invocations).hasValue(1);
    }

    @Test
    void afterCompletionExceptionEvictsEvenWhenCacheErrorsOptedIn() throws Exception {
        IdempotencyService service = mock(IdempotencyService.class);
        IdempotencyInterceptor interceptor = new IdempotencyInterceptor(service, new ObjectMapper());
        Method method = TestController.class.getMethod("createCacheErrors", Map.class);
        HttpServletRequest wrapped = wrappedRequest(service, method);
        var springWrapper = new org.springframework.web.util.ContentCachingResponseWrapper(new MockHttpServletResponse());
        springWrapper.setStatus(500);

        interceptor.afterCompletion(wrapped, springWrapper, null, new RuntimeException("boom"));

        verify(service).delete(KEY);
        verify(service, never()).storeResponse(anyString(), any(), any(), any(), any(), anyString());
    }

    @Test
    void afterCompletionNon2xxWithCacheErrorsTrueStoresCompletedResponse() throws Exception {
        IdempotencyService service = mock(IdempotencyService.class);
        IdempotencyInterceptor interceptor = new IdempotencyInterceptor(service, new ObjectMapper());
        Method method = TestController.class.getMethod("createCacheErrors", Map.class);
        HttpServletRequest wrapped = wrappedRequest(service, method);
        var springWrapper = new org.springframework.web.util.ContentCachingResponseWrapper(new MockHttpServletResponse());
        springWrapper.setStatus(422);
        springWrapper.setContentType("application/json");
        springWrapper.getWriter().write("{\"error\":\"insufficient\"}");

        interceptor.afterCompletion(wrapped, springWrapper, null, null);

        verify(service).storeResponse(eq(KEY), any(),
                eq(org.springframework.http.HttpStatus.valueOf(422)),
                eq("{\"error\":\"insufficient\"}"),
                eq(java.util.Map.of()), eq("application/json"));
        verify(service, never()).delete(anyString());
    }

    @Test
    void captureFailureEvictsMarkerInsteadOfStrandingInProgress() throws Exception {
        // Loop 175 audit pin: status 299 has no HttpStatus enum constant —
        // capture throws, and the marker must be evicted (not stranded to TTL).
        IdempotencyService service = mock(IdempotencyService.class);
        IdempotencyInterceptor interceptor = new IdempotencyInterceptor(service, new ObjectMapper());
        Method method = TestController.class.getMethod("create", Map.class);
        HttpServletRequest wrapped = wrappedRequest(service, method);
        var springWrapper = new org.springframework.web.util.ContentCachingResponseWrapper(new MockHttpServletResponse());
        springWrapper.setStatus(299);

        interceptor.afterCompletion(wrapped, springWrapper, null, null);

        verify(service).delete(KEY);
    }

    @RestController
    static class AsyncTestController {
        final AtomicInteger invocations = new AtomicInteger();

        @PostMapping("/api/v1/async-ops")
        @Idempotent
        public CompletableFuture<Map<String, Object>> create(@RequestBody Map<String, Object> request) {
            invocations.incrementAndGet();
            return CompletableFuture.completedFuture(Map.of("ok", true));
        }
    }

    @RestController
    static class TestController {
        @PostMapping
        @Idempotent
        public void create(@RequestBody Map<String, Object> request) {
        }

        @PostMapping
        @Idempotent(cacheErrors = true)
        public void createCacheErrors(@RequestBody Map<String, Object> request) {
        }
    }
}
