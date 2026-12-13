package id.payu.api.common.exception;

import id.payu.api.common.response.ApiResponse;
import id.payu.api.common.response.FieldError;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Characterization of the legacy {@link GlobalExceptionHandler} (loop 75) —
 * direct invocation with real exception fixtures (dummy MethodParameter +
 * BeanPropertyBindingResult; mocks only for ConstraintViolation/Path/
 * HttpInputMessage interfaces and the null-supported-methods case of
 * HttpRequestMethodNotSupportedException). determineHttpStatus precedence is pinned
 * exactly: instanceof chain beats code patterns, first pattern wins.
 * Scope honesty: this advice is picked up only via broad component scans
 * (e.g. backoffice); the Rfc9457 twin is the fleet-wide path.
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/test");

    @SuppressWarnings("unused")
    private void dummy(@org.springframework.web.bind.annotation.RequestBody Object payload) {
    }

    private MethodParameter dummyParameter() throws Exception {
        return new MethodParameter(getClass().getDeclaredMethod("dummy", Object.class), 0);
    }

    private void assertBusinessStatus(BusinessException ex, HttpStatus expected) {
        ResponseEntity<ApiResponse<Void>> response = handler.handleBusinessException(ex, request);
        assertThat(response.getStatusCode()).isEqualTo(expected);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getError().getCode()).isEqualTo(ex.getCode());
        assertThat(response.getBody().getError().getMessage()).isEqualTo(ex.getMessage());
    }

    @Test
    void instanceofChainBeatsCodePatterns() {
        assertBusinessStatus(ResourceNotFoundException.withCode("TXN_VAL_001", "gone"), HttpStatus.NOT_FOUND);
        assertBusinessStatus(new ConflictException("TXN_VAL_001", "dup"), HttpStatus.CONFLICT);
        assertBusinessStatus(ConflictException.duplicate("Account", "123"), HttpStatus.CONFLICT);
        assertBusinessStatus(new RateLimitExceededException(60), HttpStatus.TOO_MANY_REQUESTS);
        assertBusinessStatus(new ExternalServiceException("BIFAST", "timeout"), HttpStatus.BAD_GATEWAY);
        assertBusinessStatus(new ValidationException("NOT_FOUND", List.of()), HttpStatus.BAD_REQUEST);
        assertBusinessStatus(new InsufficientFundsException("WALLET_001", "low"), HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @Test
    void serviceUnavailableMapsTo503InLegacyHandler() {
        // API-LEGACY-SU-500-001 fixed: legacy twin now aligns with Rfc9457 (503).
        assertBusinessStatus(new ServiceUnavailableException("SERVICE_UNAVAILABLE", "down"),
                HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void codePatternPrecedenceAndFallthrough() {
        assertBusinessStatus(new BusinessException("TXN_VAL_001", "m"), HttpStatus.BAD_REQUEST);
        assertBusinessStatus(new BusinessException("VALIDATION_FAILED", "m"), HttpStatus.BAD_REQUEST);
        assertBusinessStatus(new BusinessException("TXN_VAL_NOT_FOUND", "m"), HttpStatus.BAD_REQUEST);
        assertBusinessStatus(new BusinessException("TXN_VAL_BUS_001", "m"), HttpStatus.BAD_REQUEST);
        assertBusinessStatus(new BusinessException("TXN_BUS_EXT_001", "m"), HttpStatus.UNPROCESSABLE_ENTITY);
        assertBusinessStatus(new BusinessException("TXN_BUS_NOT_FOUND_001", "m"), HttpStatus.UNPROCESSABLE_ENTITY);
        assertBusinessStatus(new BusinessException("TXN_EXT_NOT_FOUND_001", "m"), HttpStatus.BAD_GATEWAY);
        assertBusinessStatus(new BusinessException("ACCOUNT_NOT_FOUND", "m"), HttpStatus.NOT_FOUND);
        assertBusinessStatus(new BusinessException("ACCOUNT_NOT_FOUND_FORBIDDEN", "m"), HttpStatus.NOT_FOUND);
        assertBusinessStatus(new BusinessException("ACCESS_FORBIDDEN", "m"), HttpStatus.FORBIDDEN);
        assertBusinessStatus(new BusinessException("FORBIDDEN_UNAUTHORIZED", "m"), HttpStatus.FORBIDDEN);
        assertBusinessStatus(new BusinessException("UNAUTHORIZED_USER", "m"), HttpStatus.UNAUTHORIZED);
        assertBusinessStatus(new BusinessException("MISC_001", "m"), HttpStatus.INTERNAL_SERVER_ERROR);
        assertBusinessStatus(new BusinessException("VAL001", "m"), HttpStatus.INTERNAL_SERVER_ERROR);
        assertBusinessStatus(new BusinessException("txn_val_001", "m"), HttpStatus.INTERNAL_SERVER_ERROR);
        assertBusinessStatus(new BusinessException("not_found", "m"), HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @Test
    void nullCodeBusinessExceptionFallsThroughTo500() {
        // API-LEGACY-NULLCODE-001 (loop 188): plain BusinessException permits a
        // null code; the legacy handler must not NPE on the contains chain
        // (mirrors the Rfc9457 twin's null guard).
        assertBusinessStatus(new BusinessException(null, "m"), HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @Test
    void illegalArgumentAndStateMapToFixedCodes() {
        ResponseEntity<ApiResponse<Void>> arg = handler.handleIllegalArgumentException(
                new IllegalArgumentException("bad input"), request);
        assertThat(arg.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(arg.getBody().getError().getCode()).isEqualTo("INVALID_ARGUMENT");
        assertThat(arg.getBody().getError().getMessage()).isEqualTo("bad input");

        ResponseEntity<ApiResponse<Void>> state = handler.handleIllegalStateException(
                new IllegalStateException("wrong state"), request);
        assertThat(state.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(state.getBody().getError().getCode()).isEqualTo("INVALID_STATE");
        assertThat(state.getBody().getError().getMessage()).isEqualTo("wrong state");
    }

    @Test
    void insufficientFundsHandlerUses422AndFormattedMessage() {
        InsufficientFundsException ex = new InsufficientFundsException(
                "ACC-1", new BigDecimal("100.00"), new BigDecimal("50.00"));

        ResponseEntity<ApiResponse<Void>> response = handler.handleInsufficientFunds(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(response.getBody().getError().getCode()).isEqualTo("INSUFFICIENT_FUNDS");
        assertThat(response.getBody().getError().getMessage())
                .isEqualTo("Insufficient funds for account ACC-1. Required: 100.00, Available: 50.00");
    }

    @Test
    void validationHandlerPassesFieldErrorsThrough() {
        FieldError fieldError = FieldError.builder().field("amount").message("must be positive").build();
        ValidationException ex = new ValidationException(List.of(fieldError));

        ResponseEntity<ApiResponse<Void>> response = handler.handleValidationException(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getError().getCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(response.getBody().getError().getDetails()).containsExactly(fieldError);
    }

    @Test
    void methodArgumentNotValidMapsBindingResultFieldErrors() throws Exception {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "payload");
        bindingResult.addError(new org.springframework.validation.FieldError(
                "payload", "amount", -100, false, null, null, "must be positive"));
        MethodArgumentNotValidException ex = new MethodArgumentNotValidException(dummyParameter(), bindingResult);

        ResponseEntity<ApiResponse<Void>> response = handler.handleMethodArgumentNotValid(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getError().getCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(response.getBody().getError().getMessage()).isEqualTo("Request validation failed");
        assertThat(response.getBody().getError().getDetails()).hasSize(1);
        FieldError detail = response.getBody().getError().getDetails().get(0);
        assertThat(detail.getField()).isEqualTo("amount");
        assertThat(detail.getMessage()).isEqualTo("must be positive");
        assertThat(detail.getRejectedValue()).isEqualTo(-100);
    }

    @Test
    void constraintViolationStripsClassPrefixAndHandlesNullPath() {
        ConstraintViolation<?> dotted = mock(ConstraintViolation.class);
        Path dottedPath = mock(Path.class);
        when(dottedPath.toString()).thenReturn("com.example.Foo.amount");
        when(dotted.getPropertyPath()).thenReturn(dottedPath);
        when(dotted.getMessage()).thenReturn("must be positive");
        when(dotted.getInvalidValue()).thenReturn(-100);

        ConstraintViolation<?> noPath = mock(ConstraintViolation.class);
        when(noPath.getPropertyPath()).thenReturn(null);
        when(noPath.getMessage()).thenReturn("blank");
        when(noPath.getInvalidValue()).thenReturn("");

        ResponseEntity<ApiResponse<Void>> response = handler.handleConstraintViolation(
                new ConstraintViolationException(Set.of(dotted, noPath)), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getError().getDetails())
                .extracting(FieldError::getField)
                .containsExactlyInAnyOrder("amount", "unknown");
    }

    @Test
    void missingParameterFormatsMessage() {
        ResponseEntity<ApiResponse<Void>> response = handler.handleMissingParameter(
                new MissingServletRequestParameterException("tenantId", "String"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getError().getCode()).isEqualTo("MISSING_PARAMETER");
        assertThat(response.getBody().getError().getMessage())
                .isEqualTo("Required parameter 'tenantId' is missing");
    }

    @Test
    void typeMismatchFormatsMessage() throws Exception {
        MethodArgumentTypeMismatchException ex = new MethodArgumentTypeMismatchException(
                "abc", Integer.class, "amount", dummyParameter(), null);

        ResponseEntity<ApiResponse<Void>> response = handler.handleTypeMismatch(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getError().getCode()).isEqualTo("INVALID_PARAMETER");
        assertThat(response.getBody().getError().getMessage())
                .isEqualTo("Parameter 'amount' has invalid value 'abc'");
    }

    @Test
    void messageNotReadableReturnsFixedMessage() {
        HttpMessageNotReadableException ex = new HttpMessageNotReadableException(
                "bad json secret payload", mock(org.springframework.http.HttpInputMessage.class));

        ResponseEntity<ApiResponse<Void>> response = handler.handleMessageNotReadable(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getError().getCode()).isEqualTo("INVALID_JSON");
        assertThat(response.getBody().getError().getMessage())
                .isEqualTo("Request body is malformed or unreadable");
    }

    @Test
    void noHandlerFoundReturns404FixedMessage() {
        ResponseEntity<ApiResponse<Void>> response = handler.handleNotFound(
                new NoHandlerFoundException("GET", "/nope", new HttpHeaders()), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody().getError().getCode()).isEqualTo("NOT_FOUND");
        assertThat(response.getBody().getError().getMessage())
                .isEqualTo("The requested resource was not found");
    }

    @Test
    void methodNotSupportedSetsAllowHeaderFromSupportedMethods() {
        HttpRequestMethodNotSupportedException ex =
                new HttpRequestMethodNotSupportedException("POST", List.of("GET"));

        ResponseEntity<ApiResponse<Void>> response = handler.handleMethodNotSupported(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(response.getHeaders().getFirst("Allow")).isEqualTo("GET");
        assertThat(response.getBody().getError().getMessage())
                .isEqualTo("Method POST not allowed. Supported: GET");
    }

    @Test
    void methodNotSupportedWithNullSupportedUsesUnknown() {
        HttpRequestMethodNotSupportedException ex = mock(HttpRequestMethodNotSupportedException.class);
        when(ex.getMethod()).thenReturn("POST");
        when(ex.getSupportedHttpMethods()).thenReturn(null);

        ResponseEntity<ApiResponse<Void>> response = handler.handleMethodNotSupported(ex, request);

        assertThat(response.getHeaders().getFirst("Allow")).isEqualTo("unknown");
        assertThat(response.getBody().getError().getMessage())
                .isEqualTo("Method POST not allowed. Supported: unknown");
    }

    @Test
    void genericExceptionNeverLeaksMessageIntoBody() {
        ResponseEntity<ApiResponse<Void>> response = handler.handleGenericException(
                new RuntimeException("secret password=hunter2 at /internal/path"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody().getError().getCode()).isEqualTo("INTERNAL_ERROR");
        assertThat(response.getBody().getError().getMessage())
                .isEqualTo("An unexpected error occurred. Please try again later.")
                .doesNotContain("hunter2");
    }
}
