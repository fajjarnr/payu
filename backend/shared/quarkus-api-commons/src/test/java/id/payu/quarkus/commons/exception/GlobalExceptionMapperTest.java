package id.payu.quarkus.commons.exception;

import id.payu.quarkus.commons.response.ApiResponse;
import id.payu.quarkus.commons.response.FieldError;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link GlobalExceptionMapper} (loop 78) — plain JUnit,
 * no Quarkus augmentation, no Mockito: the module's test classpath gets
 * its JAX-RS RuntimeDelegate from test-scoped resteasy-core. Constraint
 * violations are java.lang.reflect.Proxy fakes (only the three methods
 * the mapper reads are implemented).
 *
 * <p>Null-code and both 422 paths were excluded probes at loop 78
 * (unguarded contains chain; fromStatusCode(422) returns null); both are
 * pinned as contract since API-LEGACY-NULLCODE-001 (loop 188).
 */
class GlobalExceptionMapperTest {

    private final GlobalExceptionMapper mapper = new GlobalExceptionMapper();

    @SuppressWarnings("unchecked")
    private ApiResponse<?> entity(Response response) {
        return (ApiResponse<?>) response.getEntity();
    }

    private void assertBusiness(BusinessException ex, int expectedStatus) {
        Response response = mapper.toResponse(ex);
        assertThat(response.getStatus()).isEqualTo(expectedStatus);
        assertThat(entity(response).isSuccess()).isFalse();
        assertThat(entity(response).getError().getCode()).isEqualTo(ex.getCode());
        assertThat(entity(response).getError().getMessage()).isEqualTo(ex.getMessage());
    }

    @Test
    void instanceofChainBeatsCodePatterns() {
        assertBusiness(ResourceNotFoundException.withCode("TXN_VAL_001", "gone"), 404);
        assertBusiness(new ConflictException("TXN_VAL_001", "dup"), 409);
        assertBusiness(new ExternalServiceException("BIFAST", "timeout"), 502);
        assertBusiness(new ValidationException("NOT_FOUND", List.of()), 400);
    }

    @Test
    void rateLimitIncludesRetryAfterHeader() {
        Response response = mapper.toResponse(new RateLimitExceededException(60));

        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeaders().getFirst("Retry-After").toString()).isEqualTo("60");
        assertThat(entity(response).getError().getCode()).isEqualTo("RATE_LIMIT_EXCEEDED");
    }

    @Test
    void codePatternPrecedenceAndFallthrough() {
        assertBusiness(new BusinessException("TXN_VAL_001", "m"), 400);
        assertBusiness(new BusinessException("X_VAL_NOT_FOUND", "m"), 400);
        assertBusiness(new BusinessException("ACME_EXT_NOT_FOUND", "m"), 502);
        assertBusiness(new BusinessException("ACCOUNT_NOT_FOUND", "m"), 404);
        assertBusiness(new BusinessException("ACCESS_FORBIDDEN", "m"), 403);
        assertBusiness(new BusinessException("UNAUTHORIZED_USER", "m"), 401);
        assertBusiness(new BusinessException("MISC_001", "m"), 500);
        assertBusiness(new BusinessException("not_found", "m"), 500);
    }

    @Test
    void nullCodeAnd422PathsArePinned() {
        // API-LEGACY-NULLCODE-001 (loop 188): null code falls through to 500
        // (no NPE); both 422 paths return a real 422 status.
        assertBusiness(new BusinessException(null, "m"), 500);
        assertBusiness(new InsufficientFundsException("WALLET_001", "low"), 422);
        assertBusiness(new BusinessException("TXN_BUS_001", "m"), 422);
    }

    @Test
    void validationExceptionPassesFieldErrorsThrough() {
        FieldError fieldError = FieldError.builder().field("amount").message("must be positive").build();

        Response response = mapper.toResponse(new ValidationException(List.of(fieldError)));

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(entity(response).getError().getDetails()).containsExactly(fieldError);
    }

    @Test
    void constraintViolationMapsFieldAndMessage() {
        ConstraintViolationException ex = new ConstraintViolationException(Set.of(
                violation("com.example.Foo.amount", "must be positive", -100),
                violation(null, "blank", "")));

        Response response = mapper.toResponse(ex);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(entity(response).getError().getCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(entity(response).getError().getDetails())
                .extracting(FieldError::getField)
                .containsExactlyInAnyOrder("amount", "unknown");
        assertThat(entity(response).getError().getDetails())
                .extracting(FieldError::getMessage)
                .containsExactlyInAnyOrder("must be positive", "blank");
        assertThat(entity(response).getError().getDetails())
                .extracting(FieldError::getRejectedValue)
                .containsExactlyInAnyOrder(-100, "");
    }

    private ConstraintViolation<?> violation(String pathString, String message, Object invalidValue) {
        Path path = pathString == null ? null : (Path) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {Path.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "toString" -> pathString;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        Map<String, Object> values = new java.util.HashMap<>();
        values.put("getPropertyPath", path);
        values.put("getMessage", message);
        values.put("getInvalidValue", invalidValue);
        return (ConstraintViolation<?>) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {ConstraintViolation.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("equals".equals(name)) {
                        return proxy == args[0];
                    }
                    if ("hashCode".equals(name)) {
                        return System.identityHashCode(proxy);
                    }
                    if ("toString".equals(name)) {
                        return "violationProxy";
                    }
                    if (values.containsKey(name)) {
                        return values.get(name);
                    }
                    throw new UnsupportedOperationException(name);
                });
    }

    @Test
    void badRequestAndNotFoundUseFixedBodies() {
        Response badRequest = mapper.toResponse(new BadRequestException("bad secret input"));
        assertThat(badRequest.getStatus()).isEqualTo(400);
        assertThat(entity(badRequest).getError().getCode()).isEqualTo("INVALID_REQUEST");
        assertThat(entity(badRequest).getError().getMessage()).isEqualTo("Bad request");

        Response notFound = mapper.toResponse(new NotFoundException("gone secret"));
        assertThat(notFound.getStatus()).isEqualTo(404);
        assertThat(entity(notFound).getError().getCode()).isEqualTo("NOT_FOUND");
        assertThat(entity(notFound).getError().getMessage())
                .isEqualTo("The requested resource was not found");
    }

    @Test
    void webApplicationExceptionKeepsOwnStatusWithFixedBody() {
        Response response = mapper.toResponse(new WebApplicationException("teapot secret", 418));

        assertThat(response.getStatus()).isEqualTo(418);
        assertThat(entity(response).getError().getCode()).isEqualTo("WEB_ERROR");
        assertThat(entity(response).getError().getMessage()).isEqualTo("Request processing error");
    }

    @Test
    void genericExceptionReturnsSafe500WithoutLeakingMessage() {
        Response response = mapper.toResponse(new RuntimeException("secret token=hunter2"));

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(entity(response).getError().getCode()).isEqualTo("INTERNAL_ERROR");
        assertThat(entity(response).getError().getMessage())
                .isEqualTo("An unexpected error occurred. Please try again later.");
    }
}
