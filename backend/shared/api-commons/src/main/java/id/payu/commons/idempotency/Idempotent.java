package id.payu.commons.idempotency;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a controller method as idempotent, enabling automatic idempotency handling.
 * <p>
 * When this annotation is applied to a method, the {@link IdempotencyInterceptor}
 * will automatically:
 * <ul>
 *   <li>Extract the Idempotency-Key header from the request</li>
 *   <li>Check for existing cached responses</li>
 *   <li>Return cached response for duplicate requests</li>
 *   <li>Store the response for future duplicate detection</li>
 * </ul>
 * <p>
 * Usage example:
 * <pre>
 * &#64;RestController
 * &#64;RequestMapping("/api/v1/transfers")
 * public class TransferController {
 *
 *     &#64;PostMapping
 *     &#64;Idempotent(required = true)  // X-Idempotency-Key header is mandatory
 *     public ResponseEntity&lt;TransferResponse&gt; createTransfer(
 *             &#64;RequestBody TransferRequest request) {
 *         // Method implementation
 *         // X-Idempotency-Key header is handled automatically
 *     }
 * }
 * </pre>
 * <p>
 * The annotation can be applied at both class and method level. Method-level
 * annotations override class-level settings.
 *
 * @see IdempotencyInterceptor
 * @see IdempotencyService
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Idempotent {

    /**
     * Specifies whether the Idempotency-Key header is required.
     * <p>
     * Default is true (ARCH-IDM-001): every money mutation endpoint must
     * carry the X-Idempotency-Key header.
     */
    boolean required() default true;

    /**
     * Specifies the TTL (time-to-live) for the idempotency entry in hours.
     * <p>
     * After this period, the entry will be automatically cleaned up.
     *
     * @return TTL in hours (default: 24)
     */
    int ttlHours() default 24;

    /**
     * Specifies the header name for the idempotency key.
     * Platform standard (ARCH-IDM-001): "X-Idempotency-Key".
     */
    String headerName() default "X-Idempotency-Key";

    /**
     * Specifies which HTTP methods should be considered for idempotency.
     * <p>
     * By default, only POST, PUT, and PATCH methods are idempotent-enabled
     * as GET and DELETE should inherently be idempotent.
     */
    String[] methods() default {"POST", "PUT", "PATCH"};

    /**
     * Specifies whether non-2xx <em>responses</em> are stored for idempotency
     * replay (loop 175).
     * <p>
     * Default {@code false}: any failure outcome evicts the in-progress
     * marker so the same key+payload may retry immediately — a cached
     * state-dependent 4xx (insufficient balance, 429, expired token) would
     * otherwise replay for the full TTL. Only 2xx responses are cached.
     * <p>
     * If {@code true}: non-2xx responses are stored as completed entries
     * with their real status/body and replayed for duplicates. This
     * includes exceptions rendered by a {@code @ControllerAdvice} (they
     * reach {@code afterCompletion} as non-2xx responses with no exception).
     * Only an escaping (unresolved) exception always evicts the marker so
     * the client can retry; storing it would replay a fabricated 500.
     */
    boolean cacheErrors() default false;
}
