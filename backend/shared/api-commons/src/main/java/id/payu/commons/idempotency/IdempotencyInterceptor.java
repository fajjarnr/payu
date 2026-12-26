package id.payu.commons.idempotency;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Spring HandlerInterceptor for automatic idempotency handling.
 * <p>
 * This interceptor automatically processes requests marked with {@link Idempotent}
 * annotation, handling idempotency key extraction, validation, and response caching.
 * <p>
 * Features:
 * <ul>
 *   <li>Automatic Idempotency-Key header extraction</li>
 *   <li>Request fingerprinting for integrity validation</li>
 *   <li>Cached response return for duplicate requests</li>
 *   <li>Response storage for future duplicate detection</li>
 *   <li>In-progress request detection and handling</li>
 *   <li>Thread-safe operations</li>
 * </ul>
 * <p>
 * Configuration:
 * <pre>
 * &#64;Configuration
 * public class WebConfig implements WebMvcConfigurer {
 *     private final IdempotencyInterceptor idempotencyInterceptor;
 *
 *     &#64;Override
 *     public void addInterceptors(InterceptorRegistry registry) {
 *         registry.addInterceptor(idempotencyInterceptor)
 *             .addPathPatterns("/api/**");
 *     }
 * }
 * </pre>
 *
 * @see Idempotent
 * @see IdempotencyService
 */
@Slf4j
@RequiredArgsConstructor
public class IdempotencyInterceptor implements HandlerInterceptor {

    private static final int MAX_REQUEST_BODY_SIZE = 1024 * 1024;
    private static final String IDEMPOTENCY_KEY_ATTR = "idempotency.key";
    private static final String IDEMPOTENCY_REQUEST_BODY_ATTR = "idempotency.requestBody";
    private static final String IDEMPOTENCY_HANDLED_ATTR = "idempotency.handled";
    private static final String IDEMPOTENCY_ANNOTATION_ATTR = "idempotency.annotation";

    private final IdempotencyService idempotencyService;
    private final ObjectMapper objectMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                             Object handler) throws Exception {

        if (request.getDispatcherType() != DispatcherType.REQUEST) {
            // Spring re-dispatches async results (CompletableFuture /
            // DeferredResult) through preHandle/afterCompletion. The initial
            // REQUEST already claimed the key and the handler ran; claiming
            // again on ASYNC turns a successful operation into 409.
            return true;
        }

        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }

        // Check if method or class has @Idempotent annotation
        Idempotent annotation = getIdempotentAnnotation(handlerMethod);
        if (annotation == null) {
            return true;
        }

        // Check if HTTP method should be handled
        if (!shouldHandleMethod(request, annotation)) {
            return true;
        }

        // Store annotation for postHandle
        request.setAttribute(IDEMPOTENCY_ANNOTATION_ATTR, annotation);

        // Extract idempotency key
        String idempotencyKey = request.getHeader(annotation.headerName());

        // Check if required
        if (annotation.required() && (idempotencyKey == null || idempotencyKey.trim().isEmpty())) {
            log.warn("Missing required Idempotency-Key header for {}", request.getRequestURI());
            sendErrorResponse(response, HttpStatus.BAD_REQUEST,
                    "Missing required header: " + annotation.headerName());
            return false;
        }

        // If not required and no key provided, skip idempotency
        if (idempotencyKey == null || idempotencyKey.trim().isEmpty()) {
            return true;
        }

        // Validate key format
        try {
            IdempotencyKey.of(idempotencyKey);
        } catch (IllegalArgumentException e) {
            log.warn("Invalid Idempotency-Key format: {}", e.getMessage());
            sendErrorResponse(response, HttpStatus.BAD_REQUEST,
                    "Invalid Idempotency-Key format: " + e.getMessage());
            return false;
        }

        // Extract request body for fingerprinting
        Object requestBody = extractRequestBody(request);
        request.setAttribute(IDEMPOTENCY_REQUEST_BODY_ATTR, requestBody);
        request.setAttribute(IDEMPOTENCY_KEY_ATTR, idempotencyKey);

        // Check for existing entry
        Optional<IdempotencyEntry> existingEntry;
        try {
            existingEntry = idempotencyService.get(idempotencyKey, requestBody);
        } catch (id.payu.api.common.exception.ConflictException e) {
            // Concurrent duplicate already in progress — clean 409, never 500
            log.warn("Idempotency conflict for key '{}': {}", idempotencyKey, e.getMessage());
            sendErrorResponse(response, HttpStatus.CONFLICT, e.getMessage());
            return false;
        }

        if (existingEntry.isPresent()) {
            IdempotencyEntry entry = existingEntry.get();

            // Return cached response
            log.debug("Returning cached idempotency response for key '{}', status: {}",
                    idempotencyKey, entry.getHttpStatus());

            response.setStatus(entry.getHttpStatus());
            response.setContentType(entry.getContentType());
            // Loop 164: replay captured headers verbatim (Location/ETag).
            entry.getResponseHeaders().forEach(response::setHeader);

            if (entry.getResponseBody() != null) {
                response.getWriter().write(entry.getResponseBody());
            }

            request.setAttribute(IDEMPOTENCY_HANDLED_ATTR, true);
            return false; // Stop further processing
        }

        // Try to mark as in-progress
        boolean started = idempotencyService.startRequest(idempotencyKey, requestBody);
        if (!started) {
            // Another request is in progress
            log.warn("Concurrent idempotency request detected for key '{}'", idempotencyKey);
            sendErrorResponse(response, HttpStatus.CONFLICT,
                    "A request with this Idempotency-Key is currently being processed");
            return false;
        }

        return true;
    }

    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response,
                           Object handler, ModelAndView modelAndView) throws Exception {
        // Nothing to do here - we handle response caching after completion
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) throws Exception {

        // Check if request was already handled (cached response returned)
        if (Boolean.TRUE.equals(request.getAttribute(IDEMPOTENCY_HANDLED_ATTR))) {
            return;
        }

        // Check if we have idempotency context
        String idempotencyKey = (String) request.getAttribute(IDEMPOTENCY_KEY_ATTR);
        Idempotent annotation = (Idempotent) request.getAttribute(IDEMPOTENCY_ANNOTATION_ATTR);

        if (idempotencyKey == null || annotation == null) {
            return;
        }

        Object requestBody = request.getAttribute(IDEMPOTENCY_REQUEST_BODY_ATTR);

        // Loop 175 failure semantics: a failed outcome must never poison the
        // key until TTL. Exceptions ALWAYS evict (a stored status would be
        // fabricated and the body synthetic; an escaping exception means
        // execution did not complete deterministically). Non-2xx responses
        // evict by default (state-dependent 4xx must stay retryable) and are
        // stored as COMPLETED only when cacheErrors is opted in.
        try {
            if (ex != null) {
                idempotencyService.delete(idempotencyKey);
            } else if ((response.getStatus() >= 200 && response.getStatus() < 300)
                    || annotation.cacheErrors()) {
                captureResponse(request, response, idempotencyKey, requestBody);
            } else {
                idempotencyService.delete(idempotencyKey);
            }
        } catch (Exception e) {
            // Don't fail the request because of idempotency storage issues
            log.error("Failed to store idempotency response for key '{}': {}",
                    idempotencyKey, e.getMessage());
        }
    }

    /**
     * Gets the @Idempotent annotation from method or class.
     */
    private Idempotent getIdempotentAnnotation(HandlerMethod handlerMethod) {
        Method method = handlerMethod.getMethod();

        // Check method first
        Idempotent annotation = method.getAnnotation(Idempotent.class);
        if (annotation != null) {
            return annotation;
        }

        // Check class
        return handlerMethod.getBeanType().getAnnotation(Idempotent.class);
    }

    /**
     * Checks if the HTTP method should be handled for idempotency.
     */
    private boolean shouldHandleMethod(HttpServletRequest request, Idempotent annotation) {
        String httpMethod = request.getMethod();
        return Arrays.asList(annotation.methods()).contains(httpMethod);
    }

    /**
     * Extracts the request body from the handler method parameters.
     */
    private Object extractRequestBody(HttpServletRequest request) {
        try {
            byte[] body = request.getInputStream().readAllBytes();
            return createRequestFingerprint(request, canonicalizeBody(body));

        } catch (Exception e) {
            log.warn("Failed to extract request body for idempotency: {}", e.getMessage());
            return createRequestFingerprint(request, "body-read-failed");
        }
    }

    private String canonicalizeBody(byte[] body) throws IOException {
        if (body.length == 0) {
            return "";
        }
        if (body.length > MAX_REQUEST_BODY_SIZE) {
            try {
                return "sha256:" + java.util.Base64.getEncoder().encodeToString(
                        MessageDigest.getInstance("SHA-256").digest(body));
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException("SHA-256 algorithm not available", e);
            }
        }
        try {
            JsonNode json = objectMapper.readTree(body);
            return json == null ? "" : canonicalize(json).toString();
        } catch (IOException invalidJson) {
            return new String(body, StandardCharsets.UTF_8).trim();
        }
    }

    private JsonNode canonicalize(JsonNode node) {
        if (node.isObject()) {
            ObjectNode sorted = objectMapper.createObjectNode();
            Iterator<String> names = node.fieldNames();
            TreeMap<String, JsonNode> fields = new TreeMap<>();
            while (names.hasNext()) {
                String name = names.next();
                fields.put(name, node.get(name));
            }
            fields.forEach((name, value) -> sorted.set(name, canonicalize(value)));
            return sorted;
        }
        if (node.isArray()) {
            ArrayNode sorted = objectMapper.createArrayNode();
            node.forEach(value -> sorted.add(canonicalize(value)));
            return sorted;
        }
        return node;
    }

    /** Creates a fingerprint from request metadata, identity, and canonical body. */
    private Map<String, Object> createRequestFingerprint(HttpServletRequest request, String body) {
        Map<String, Object> fingerprint = new LinkedHashMap<>();
        fingerprint.put("uri", request.getRequestURI());
        fingerprint.put("method", request.getMethod());
        fingerprint.put("queryString", request.getQueryString());
        fingerprint.put("body", body);

        Map<String, String> identity = new LinkedHashMap<>();
        identity.put("principal", request.getUserPrincipal() == null
                ? "anonymous" : request.getUserPrincipal().getName());
        identity.put("tenant", request.getHeader("X-Tenant-Id"));
        identity.put("account", request.getHeader("X-Account-Id"));
        fingerprint.put("identity", identity);

        // Add relevant headers (excluding sensitive ones)
        Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Enumeration<String> headerNames = request.getHeaderNames();
        if (headerNames != null) {
            while (headerNames.hasMoreElements()) {
                String name = headerNames.nextElement();
                // Skip sensitive and non-relevant headers
                if (!isSensitiveHeader(name)) {
                    headers.put(name, request.getHeader(name));
                }
            }
        }
        fingerprint.put("headers", headers);

        return fingerprint;
    }

    /**
     * Checks if a header is sensitive and should not be included in fingerprint.
     */
    private boolean isSensitiveHeader(String name) {
        String lower = name.toLowerCase();
        return lower.contains("authorization") ||
               lower.contains("cookie") ||
               lower.contains("token") ||
               lower.contains("password") ||
               lower.contains("secret") ||
               lower.contains("idempotency-key"); // Already part of the key
    }

    /**
     * Stores the completed response for idempotency replay. The body is
     * captured from Spring's {@link org.springframework.web.util.ContentCachingResponseWrapper}
     * installed by {@code IdempotencyResponseBodyFilter} (loop 158); without
     * a wrapper the body stores empty but the status still replays. Caller
     * gates by status/cacheErrors (loop 175) — this captures any status.
     */
    private void captureResponse(HttpServletRequest request, HttpServletResponse response,
                                        String idempotencyKey, Object requestBody) {
        try {
            int status = response.getStatus();
            String encoding = response.getCharacterEncoding();
            if (encoding == null) encoding = StandardCharsets.UTF_8.name();
            String responseBody = "";
            org.springframework.web.util.ContentCachingResponseWrapper springWrapper = null;
            if (response instanceof org.springframework.web.util.ContentCachingResponseWrapper direct) {
                springWrapper = direct;
            } else if (request.getAttribute(IdempotencyResponseBodyFilter.RESPONSE_WRAPPER_ATTR)
                    instanceof org.springframework.web.util.ContentCachingResponseWrapper stored) {
                springWrapper = stored;
            }
            if (springWrapper != null) {
                byte[] content = springWrapper.getContentAsByteArray();
                if (content.length > 0) responseBody = new String(content, encoding);
            }
            // Loop 164: capture allowlisted success headers only (Location,
            // ETag) — never volatile/sensitive headers (Content-Length would
            // go stale, Set-Cookie must not persist). Read on the plain
            // response (delegates to the real response under the wrapper).
            java.util.Map<String, String> responseHeaders = new java.util.LinkedHashMap<>();
            for (String name : java.util.List.of(HttpHeaders.LOCATION, HttpHeaders.ETAG)) {
                String value = response.getHeader(name);
                if (value != null) {
                    responseHeaders.put(name, value);
                }
            }
            String contentType = response.getContentType();
            if (contentType == null) {
                contentType = response.getHeader(HttpHeaders.CONTENT_TYPE);
            }
            HttpStatus httpStatus = HttpStatus.valueOf(status);
            idempotencyService.storeResponse(
                    idempotencyKey, requestBody, httpStatus, responseBody, responseHeaders, contentType);
        } catch (Exception e) {
            // Loop 175 audit: a capture failure (e.g. status with no
            // HttpStatus enum, repository throw) must not strand the
            // in-progress marker until TTL — evict so the key can retry.
            log.warn("Failed to store idempotency response: {}", e.getMessage());
            try {
                idempotencyService.delete(idempotencyKey);
            } catch (Exception deleteFailure) {
                log.warn("Failed to evict idempotency marker for key '{}': {}",
                        idempotencyKey, deleteFailure.getMessage());
            }
        }
    }

    /**
     * Sends an error response to the client.
     */
    private void sendErrorResponse(HttpServletResponse response, HttpStatus status,
                                   String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);

        Map<String, Object> error = new LinkedHashMap<>();
        error.put("error", status.getReasonPhrase());
        error.put("message", message);
        error.put("status", status.value());

        objectMapper.writeValue(response.getWriter(), error);
    }

}
