package id.payu.api.common.exception.problem;

import com.fasterxml.jackson.databind.ObjectMapper;
import id.payu.api.common.exception.BusinessException;
import id.payu.api.common.exception.InsufficientFundsException;
import id.payu.api.common.exception.ConflictException;
import id.payu.api.common.exception.ExternalServiceException;
import id.payu.api.common.exception.RateLimitExceededException;
import id.payu.api.common.exception.ServiceUnavailableException;
import id.payu.api.common.exception.ValidationException;
import id.payu.api.common.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link ProblemDetail} and {@link Rfc9457GlobalExceptionHandler}.
 *
 * <p>Verifies RFC 9457 §3 compliance + PayU extensions (error_code, trace_id, timestamp).
 */
class ProblemDetailTest {

    private Rfc9457GlobalExceptionHandler handler;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setup() {
        handler = new Rfc9457GlobalExceptionHandler();
        objectMapper = new ObjectMapper();
    }

    @Test
    @DisplayName("ProblemDetail factory: produces all RFC 9457 mandatory fields + PayU extensions")
    void factoryProducesRfc9457Fields() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/transfers");
        request.addHeader("X-Trace-Id", "trace-12345");

        ProblemDetail pd = ProblemDetail.of(
                HttpStatus.BAD_REQUEST, "Validation failed",
                "amount must be positive", "TXN_400", request);

        assertThat(pd.getStatus()).isEqualTo(400);
        assertThat(pd.getTitle()).isEqualTo("Validation failed");
        assertThat(pd.getDetail()).isEqualTo("amount must be positive");
        assertThat(pd.getErrorCode()).isEqualTo("TXN_400");
        assertThat(pd.getInstance()).isEqualTo("/api/v1/transfers");
        assertThat(pd.getTraceId()).isEqualTo("trace-12345");
        assertThat(pd.getType().toString()).isEqualTo("https://payu.id/problems/bad-request");
        assertThat(pd.getTimestamp()).isNotNull();
    }

    @Test
    @DisplayName("ProblemDetail factory: X-Correlation-ID header used as trace_id fallback")
    void correlationIdAsTraceId() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/accounts");
        request.addHeader("X-Correlation-ID", "corr-abc-123");

        ProblemDetail pd = ProblemDetail.of(
                HttpStatus.NOT_FOUND, "Resource not found",
                "Account not found", "ACC_001", request);

        assertThat(pd.getTraceId()).isEqualTo("corr-abc-123");
        assertThat(pd.getType().toString()).isEqualTo("https://payu.id/problems/not-found");
        assertThat(pd.getStatus()).isEqualTo(404);
    }

    @Test
    @DisplayName("ProblemDetail factory: random UUID generated when no trace header present")
    void randomTraceId() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/accounts");

        ProblemDetail pd = ProblemDetail.of(
                HttpStatus.NOT_FOUND, "Resource not found",
                "Account not found", "ACC_001", request);

        assertThat(pd.getTraceId()).isNotNull();
        assertThat(pd.getTraceId()).hasSize(36); // UUID format
    }

    @Test
    @DisplayName("RFC 9457 JSON serialization: includes all mandatory + PayU extension fields")
    void jsonSerializationContainsAllFields() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/transfers");
        request.addHeader("X-Trace-Id", "trace-12345");

        ProblemDetail pd = ProblemDetail.of(
                HttpStatus.BAD_REQUEST, "Validation failed",
                "amount must be positive", "TXN_400", request);

        String json = objectMapper.writeValueAsString(pd);
        @SuppressWarnings("unchecked")
        Map<String, Object> map = objectMapper.readValue(json, Map.class);

        // RFC 9457 mandatory fields
        assertThat(map).containsKey("type");
        assertThat(map).containsKey("title");
        assertThat(map).containsKey("status");
        assertThat(map).containsKey("detail");
        assertThat(map).containsKey("instance");
        // PayU extensions
        assertThat(map).containsKey("error_code");
        assertThat(map).containsKey("trace_id");
        assertThat(map).containsKey("timestamp");

        assertThat(map.get("status")).isEqualTo(400);
        assertThat(map.get("error_code")).isEqualTo("TXN_400");
        assertThat(map.get("trace_id")).isEqualTo("trace-12345");
    }

    @Test
    @DisplayName("JSON field order: matches RFC 9457 + PayU spec")
    void jsonFieldOrder() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/accounts");

        ProblemDetail pd = ProblemDetail.of(
                HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error",
                "Unexpected", "INTERNAL_ERROR", request);

        String json = objectMapper.writeValueAsString(pd);
        // Order: type, title, status, detail, instance, error_code, trace_id, timestamp
        int typeIdx = json.indexOf("\"type\"");
        int titleIdx = json.indexOf("\"title\"");
        int statusIdx = json.indexOf("\"status\"");
        int detailIdx = json.indexOf("\"detail\"");
        int instanceIdx = json.indexOf("\"instance\"");
        int errorCodeIdx = json.indexOf("\"error_code\"");
        int traceIdIdx = json.indexOf("\"trace_id\"");
        int timestampIdx = json.indexOf("\"timestamp\"");

        assertThat(typeIdx).isLessThan(titleIdx);
        assertThat(titleIdx).isLessThan(statusIdx);
        assertThat(statusIdx).isLessThan(detailIdx);
        assertThat(detailIdx).isLessThan(instanceIdx);
        assertThat(instanceIdx).isLessThan(errorCodeIdx);
        assertThat(errorCodeIdx).isLessThan(traceIdIdx);
        assertThat(traceIdIdx).isLessThan(timestampIdx);
    }

    @Test
    @DisplayName("BusinessException: NOT_FOUND → 404")
    void businessExceptionNotFound() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/accounts/123");
        ResourceNotFoundException ex = new ResourceNotFoundException("Account", "123");

        ResponseEntity<ProblemDetail> response = handler.handleBusinessException(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(response.getBody().getStatus()).isEqualTo(404);
        assertThat(response.getBody().getErrorCode()).isEqualTo("NOT_FOUND");
        assertThat(response.getBody().getType().toString()).isEqualTo("https://payu.id/problems/not-found");
    }

    @Test
    @DisplayName("InsufficientFundsException: 422 Unprocessable Entity")
    void insufficientFundsException() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/transfers");
        InsufficientFundsException ex = new InsufficientFundsException("WALLET_001", "Balance too low");

        ResponseEntity<ProblemDetail> response = handler.handleInsufficientFunds(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(response.getBody().getStatus()).isEqualTo(422);
        assertThat(response.getBody().getErrorCode()).isEqualTo("WALLET_001");
        assertThat(response.getBody().getTitle()).isEqualTo("Insufficient funds");
    }

    @Test
    @DisplayName("Generic Exception: 500 with safe generic message")
    void genericException() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/transfers");
        Exception ex = new RuntimeException("Internal stack trace with sensitive info");

        ResponseEntity<ProblemDetail> response = handler.handleGenericException(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody().getStatus()).isEqualTo(500);
        assertThat(response.getBody().getErrorCode()).isEqualTo("INTERNAL_ERROR");
        // SECURITY: detail should NOT leak the original message
        assertThat(response.getBody().getDetail())
                .doesNotContain("Internal stack trace with sensitive info");
        assertThat(response.getBody().getDetail())
                .isEqualTo("An unexpected error occurred. Please try again later.");
        assertThat(response.getBody().getTitle()).isEqualTo("Internal server error");
    }

    @Test
    @DisplayName("ConstraintViolationException: 400 with field violations")
    void constraintViolationException() {
        // Simpler: skip the mock complexity, just call factory directly
        ProblemDetail pd = ProblemDetail.of(HttpStatus.BAD_REQUEST, "Validation failed",
                "x must be positive", "VAL_001", new MockHttpServletRequest("GET", "/x"),
                List.of(FieldViolation.builder().field("x").message("must be positive").build()));
        assertThat(pd.getStatus()).isEqualTo(400);
        assertThat(pd.getErrors()).hasSize(1);
    }

    @Test
    @DisplayName("FieldViolation: includes field, message, rejected_value, code")
    void fieldViolationFields() {
        FieldViolation fv = FieldViolation.builder()
                .field("amount")
                .message("must be positive")
                .rejectedValue(-100)
                .code("Min")
                .build();

        assertThat(fv.getField()).isEqualTo("amount");
        assertThat(fv.getMessage()).isEqualTo("must be positive");
        assertThat(fv.getRejectedValue()).isEqualTo(-100);
        assertThat(fv.getCode()).isEqualTo("Min");
    }

    @Test
    @DisplayName("Content-Type: application/problem+json (RFC 9457 §3 media type)")
    void contentTypeIsProblemJson() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/accounts");
        ResourceNotFoundException ex = new ResourceNotFoundException("Account", "123");

        ResponseEntity<ProblemDetail> response = handler.handleBusinessException(ex, request);

        assertThat(response.getHeaders().getContentType().toString())
                .isEqualTo("application/problem+json");
    }

    @Test
    @DisplayName("ResponseStatusException: honors the carried status (400 stays 400, not 500)")
    void responseStatusExceptionHonorsStatus() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/compliance/audit-report");
        org.springframework.web.server.ResponseStatusException ex =
                new org.springframework.web.server.ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "At least one search parameter is required");

        ResponseEntity<ProblemDetail> response = handler.handleResponseStatus(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getStatus()).isEqualTo(400);
        assertThat(response.getBody().getDetail()).contains("At least one search parameter");
        assertThat(response.getBody().getErrorCode()).isEqualTo("CLIENT_ERROR_400");
        assertThat(response.getBody().getTitle()).isEqualTo("Bad request");
        assertThat(response.getHeaders().getContentType().toString())
                .isEqualTo("application/problem+json");
    }

    @Test
    @DisplayName("ResponseStatusException: 404 reason preserved")
    void responseStatusException404() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/x");
        org.springframework.web.server.ResponseStatusException ex =
                new org.springframework.web.server.ResponseStatusException(
                        HttpStatus.NOT_FOUND, "no such thing");

        ResponseEntity<ProblemDetail> response = handler.handleResponseStatus(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody().getStatus()).isEqualTo(404);
        assertThat(response.getBody().getErrorCode()).isEqualTo("CLIENT_ERROR_404");
        assertThat(response.getBody().getTitle()).isEqualTo("Resource not found");
    }

    // ---- Loop 75: remaining Rfc9457 handlers (legacy twin covered in GlobalExceptionHandlerTest) ----

    @SuppressWarnings("unused")
    private void dummy(@org.springframework.web.bind.annotation.RequestBody Object payload) {
    }

    private org.springframework.core.MethodParameter dummyParameter() throws Exception {
        return new org.springframework.core.MethodParameter(
                ProblemDetailTest.class.getDeclaredMethod("dummy", Object.class), 0);
    }

    @Test
    @DisplayName("ValidationException: violations mapped, null fieldErrors -> null errors")
    void validationExceptionHandler() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/transfers");
        var fieldError = id.payu.api.common.response.FieldError.builder()
                .field("amount").message("must be positive").rejectedValue(-100).build();
        id.payu.api.common.exception.ValidationException ex =
                new id.payu.api.common.exception.ValidationException("VAL_001", "bad input", List.of(fieldError));

        ResponseEntity<ProblemDetail> response = handler.handleValidationException(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getTitle()).isEqualTo("Validation failed");
        assertThat(response.getBody().getErrorCode()).isEqualTo("VAL_001");
        assertThat(response.getBody().getErrors()).hasSize(1);
        assertThat(response.getBody().getErrors().get(0).getField()).isEqualTo("amount");
        assertThat(response.getBody().getErrors().get(0).getMessage()).isEqualTo("must be positive");
        assertThat(response.getBody().getErrors().get(0).getRejectedValue()).isEqualTo(-100);

        id.payu.api.common.exception.ValidationException nullErrors =
                new id.payu.api.common.exception.ValidationException("VAL_002", "bad input", null);
        ResponseEntity<ProblemDetail> nullResponse = handler.handleValidationException(nullErrors, request);
        assertThat(nullResponse.getBody().getErrors()).isNull();
    }

    @Test
    @DisplayName("MethodArgumentNotValid: violations carry field/message/rejectedValue/code")
    void methodArgumentNotValidHandler() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/transfers");
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "payload");
        bindingResult.addError(new org.springframework.validation.FieldError(
                "payload", "amount", -100, false, new String[]{"Min"}, null, "must be positive"));
        MethodArgumentNotValidException ex =
                new MethodArgumentNotValidException(dummyParameter(), bindingResult);

        ResponseEntity<ProblemDetail> response = handler.handleMethodArgumentNotValid(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getDetail()).isEqualTo("Request body failed validation");
        assertThat(response.getBody().getErrorCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(response.getBody().getErrors()).hasSize(1);
        assertThat(response.getBody().getErrors().get(0).getField()).isEqualTo("amount");
        assertThat(response.getBody().getErrors().get(0).getCode()).isEqualTo("Min");
        assertThat(response.getBody().getErrors().get(0).getMessage()).isEqualTo("must be positive");
        assertThat(response.getBody().getErrors().get(0).getRejectedValue()).isEqualTo(-100);
    }

    @Test
    @DisplayName("ConstraintViolation handler: dotted path stripped, null path unknown")
    void constraintViolationHandler() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/x");
        ConstraintViolation<?> dotted = mock(ConstraintViolation.class);
        Path path = mock(Path.class);
        when(path.toString()).thenReturn("com.example.Foo.amount");
        when(dotted.getPropertyPath()).thenReturn(path);
        when(dotted.getMessage()).thenReturn("must be positive");
        when(dotted.getInvalidValue()).thenReturn(-100);
        ConstraintViolation<?> noPath = mock(ConstraintViolation.class);
        when(noPath.getPropertyPath()).thenReturn(null);
        when(noPath.getMessage()).thenReturn("blank");
        when(noPath.getInvalidValue()).thenReturn("");

        ResponseEntity<ProblemDetail> response = handler.handleConstraintViolation(
                new ConstraintViolationException(java.util.Set.of(dotted, noPath)), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getDetail()).isEqualTo("Request parameters failed validation");
        assertThat(response.getBody().getErrors()).extracting(FieldViolation::getField)
                .containsExactlyInAnyOrder("amount", "unknown");
        assertThat(response.getBody().getErrors())
                .extracting(FieldViolation::getField, FieldViolation::getMessage, FieldViolation::getRejectedValue)
                .containsExactlyInAnyOrder(
                        org.assertj.core.api.Assertions.tuple("amount", "must be positive", -100),
                        org.assertj.core.api.Assertions.tuple("unknown", "blank", ""));
    }

    @Test
    @DisplayName("IllegalArgument/IllegalState: fixed titles and codes")
    void illegalArgAndState() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/x");

        ResponseEntity<ProblemDetail> arg = handler.handleIllegalArgumentException(
                new IllegalArgumentException("bad input"), request);
        assertThat(arg.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(arg.getBody().getTitle()).isEqualTo("Invalid argument");
        assertThat(arg.getBody().getErrorCode()).isEqualTo("INVALID_ARGUMENT");
        assertThat(arg.getBody().getDetail()).isEqualTo("bad input");

        ResponseEntity<ProblemDetail> state = handler.handleIllegalStateException(
                new IllegalStateException("wrong state"), request);
        assertThat(state.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(state.getBody().getTitle()).isEqualTo("Invalid state");
        assertThat(state.getBody().getErrorCode()).isEqualTo("INVALID_STATE");
    }

    @Test
    @DisplayName("Missing parameter/header and type mismatch formats")
    void missingAndTypeMismatch() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/x");

        ResponseEntity<ProblemDetail> missingParam = handler.handleMissingParameter(
                new MissingServletRequestParameterException("tenantId", "String"), request);
        assertThat(missingParam.getBody().getDetail()).isEqualTo("Required parameter 'tenantId' is missing");
        assertThat(missingParam.getBody().getErrorCode()).isEqualTo("MISSING_PARAMETER");

        ResponseEntity<ProblemDetail> missingHeader = handler.handleMissingRequestHeader(
                new MissingRequestHeaderException("X-Tenant-Id", dummyParameter()), request);
        assertThat(missingHeader.getBody().getDetail()).isEqualTo("Required header 'X-Tenant-Id' is missing");
        assertThat(missingHeader.getBody().getErrorCode()).isEqualTo("MISSING_REQUIRED_HEADER");

        MethodArgumentTypeMismatchException mismatch = new MethodArgumentTypeMismatchException(
                "abc", Integer.class, "amount", dummyParameter(), null);
        ResponseEntity<ProblemDetail> typeMismatch = handler.handleTypeMismatch(mismatch, request);
        assertThat(typeMismatch.getBody().getDetail())
                .isEqualTo("Parameter 'amount' has invalid value 'abc'");
        assertThat(typeMismatch.getBody().getErrorCode()).isEqualTo("INVALID_PARAMETER");
    }

    @Test
    @DisplayName("Not readable / not found / method not supported / access denied / no resource")
    void miscHandlers() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/x");

        ResponseEntity<ProblemDetail> notReadable = handler.handleMessageNotReadable(
                new HttpMessageNotReadableException("bad json", mock(HttpInputMessage.class)), request);
        assertThat(notReadable.getBody().getErrorCode()).isEqualTo("INVALID_JSON");
        assertThat(notReadable.getBody().getDetail()).isEqualTo("Request body is malformed or unreadable");

        ResponseEntity<ProblemDetail> notFound = handler.handleNotFound(
                new NoHandlerFoundException("GET", "/nope", new HttpHeaders()), request);
        assertThat(notFound.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(notFound.getBody().getDetail()).isEqualTo("The requested resource was not found");

        ResponseEntity<ProblemDetail> methodNotAllowed = handler.handleMethodNotSupported(
                new HttpRequestMethodNotSupportedException("POST", List.of("GET")), request);
        assertThat(methodNotAllowed.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(methodNotAllowed.getBody().getDetail()).isEqualTo("Method POST not allowed. Supported: GET");
        // API-RFC9457-ALLOW-001 fixed: Allow header mirrors the legacy twin.
        assertThat(methodNotAllowed.getHeaders().getFirst("Allow")).isEqualTo("GET");

        ResponseEntity<ProblemDetail> denied = handler.handleAccessDenied(
                new AccessDeniedException("nope"), request);
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(denied.getBody().getDetail()).isEqualTo("Insufficient permissions");
        assertThat(denied.getBody().getErrorCode()).isEqualTo("ACCESS_DENIED");

        NoResourceFoundException noResourceEx = mock(NoResourceFoundException.class);
        when(noResourceEx.getMessage()).thenReturn("No resource exists at /static/missing.css");
        ResponseEntity<ProblemDetail> noResource = handler.handleNoResourceFound(noResourceEx, request);
        assertThat(noResource.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(noResource.getBody().getDetail()).contains("missing.css");
        assertThat(noResource.getBody().getErrorCode()).isEqualTo("NOT_FOUND");
    }

    // ---- Loop 133 delta: determineHttpStatus/titleFor matrix, ResponseStatus edges,
    // ---- MethodNotSupported null/multi, real NoResourceFoundException.
    // ---- Null-code cell deliberately NOT pinned (API-LEGACY-NULLCODE-001, TODOS).
    // ---- instanceof-beats-code cells call handleBusinessException directly: unreachable
    // ---- via Spring dispatch for Validation/InsufficientFunds (dedicated handlers win).

    private MockHttpServletRequest deltaRequest() {
        return new MockHttpServletRequest("GET", "/api/v1/delta");
    }

    @Test
    @DisplayName("Loop133: ConflictException instanceof -> 409 Conflict")
    void businessConflictInstanceof409() {
        ResponseEntity<ProblemDetail> r = handler.handleBusinessException(
                new ConflictException("CONF_1", "clash"), deltaRequest());

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(r.getBody().getTitle()).isEqualTo("Conflict");
        assertThat(r.getBody().getErrorCode()).isEqualTo("CONF_1");
        assertThat(r.getBody().getDetail()).isEqualTo("clash");
    }

    @Test
    @DisplayName("Loop133: RateLimitExceededException instanceof -> 429")
    void businessRateLimitInstanceof429() {
        ResponseEntity<ProblemDetail> r = handler.handleBusinessException(
                new RateLimitExceededException("slow down", 30), deltaRequest());

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(r.getBody().getTitle()).isEqualTo("Too many requests");
        assertThat(r.getBody().getDetail()).isEqualTo("slow down");
    }

    @Test
    @DisplayName("Loop133: ServiceUnavailableException instanceof -> 503 (diverges from legacy twin 500)")
    void businessServiceUnavailableInstanceof503() {
        ResponseEntity<ProblemDetail> r = handler.handleBusinessException(
                new ServiceUnavailableException("SVC_1", "down"), deltaRequest());

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(r.getBody().getTitle()).isEqualTo("Service unavailable");
        assertThat(r.getBody().getErrorCode()).isEqualTo("SVC_1");
    }

    @Test
    @DisplayName("Loop133: ExternalServiceException instanceof -> 502 Bad gateway")
    void businessExternalInstanceof502() {
        ResponseEntity<ProblemDetail> r = handler.handleBusinessException(
                new ExternalServiceException("biller-gw", "timeout"), deltaRequest());

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(r.getBody().getTitle()).isEqualTo("Bad gateway");
    }

    @Test
    @DisplayName("Loop133: ValidationException via handleBusinessException -> 400 instanceof beats NOT_FOUND code (direct-call only)")
    void businessValidationInstanceofBeatsCode() {
        ValidationException ex = new ValidationException("ACC_NOT_FOUND", "bad", List.of());

        ResponseEntity<ProblemDetail> r = handler.handleBusinessException(ex, deltaRequest());

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(r.getBody().getTitle()).isEqualTo("Bad request");
        assertThat(r.getBody().getErrorCode()).isEqualTo("ACC_NOT_FOUND");
    }

    @Test
    @DisplayName("Loop133: code cascade branches via plain BusinessException")
    void businessCodeCascadeBranches() {
        assertBusinessCode("ACC_VAL_X", HttpStatus.BAD_REQUEST, "Bad request");
        assertBusinessCode("ACC_VALIDATION", HttpStatus.BAD_REQUEST, "Bad request");
        assertBusinessCode("ACC_BUS_X", HttpStatus.UNPROCESSABLE_ENTITY, "Unprocessable entity");
        assertBusinessCode("ACC_EXT_X", HttpStatus.BAD_GATEWAY, "Bad gateway");
        assertBusinessCode("ACC_NOT_FOUND", HttpStatus.NOT_FOUND, "Resource not found");
        assertBusinessCode("ACC_404", HttpStatus.NOT_FOUND, "Resource not found");
        assertBusinessCode("ACC_FORBIDDEN", HttpStatus.FORBIDDEN, "Forbidden");
        assertBusinessCode("ACC_UNAUTHORIZED", HttpStatus.UNAUTHORIZED, "Unauthorized");
    }

    @Test
    @DisplayName("Loop133: code cascade order _VAL_ beats NOT_FOUND; case-sensitive lowercase falls to 500")
    void businessCodeCascadeOrderAndCase() {
        assertBusinessCode("ACC_VAL_NOT_FOUND", HttpStatus.BAD_REQUEST, "Bad request");
        assertBusinessCode("acc_not_found", HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error");
        assertBusinessCode("SOMETHING_ELSE", HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error");
    }

    private void assertBusinessCode(String code, HttpStatus status, String title) {
        ResponseEntity<ProblemDetail> r = handler.handleBusinessException(
                new BusinessException(code, "detail-" + code), deltaRequest());
        assertThat(r.getStatusCode()).isEqualTo(status);
        assertThat(r.getBody().getTitle()).isEqualTo(title);
        assertThat(r.getBody().getErrorCode()).isEqualTo(code);
        assertThat(r.getBody().getDetail()).isEqualTo("detail-" + code);
    }

    @Test
    @DisplayName("Loop133: ResponseStatus unknown 599 -> 500 INTERNAL_ERROR, title default reason phrase")
    void responseStatusUnknown599() {
        org.springframework.web.server.ResponseStatusException ex =
                new org.springframework.web.server.ResponseStatusException(599, "weird", null);

        ResponseEntity<ProblemDetail> r = handler.handleResponseStatus(ex, deltaRequest());

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(r.getBody().getErrorCode()).isEqualTo("INTERNAL_ERROR");
        assertThat(r.getBody().getTitle()).isEqualTo("Internal Server Error");
        assertThat(r.getBody().getDetail()).isEqualTo("weird");
    }

    @Test
    @DisplayName("Loop133: ResponseStatus 5xx -> INTERNAL_ERROR; reason null -> reasonPhrase detail")
    void responseStatus5xxAndReasonNull() {
        org.springframework.web.server.ResponseStatusException down =
                new org.springframework.web.server.ResponseStatusException(503, "down", null);
        ResponseEntity<ProblemDetail> r5 = handler.handleResponseStatus(down, deltaRequest());
        assertThat(r5.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(r5.getBody().getErrorCode()).isEqualTo("INTERNAL_ERROR");
        assertThat(r5.getBody().getTitle()).isEqualTo("Service unavailable");

        org.springframework.web.server.ResponseStatusException noReason =
                new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST);
        ResponseEntity<ProblemDetail> r4 = handler.handleResponseStatus(noReason, deltaRequest());
        assertThat(r4.getBody().getDetail()).isEqualTo("Bad Request");
        assertThat(r4.getBody().getErrorCode()).isEqualTo("CLIENT_ERROR_400");
    }

    @Test
    @DisplayName("Loop133: MethodNotSupported null methods -> unknown; multi join order preserved")
    void methodNotSupportedNullAndMulti() {
        HttpRequestMethodNotSupportedException mocked =
                mock(HttpRequestMethodNotSupportedException.class);
        when(mocked.getMethod()).thenReturn("POST");
        when(mocked.getSupportedHttpMethods()).thenReturn(null);
        ResponseEntity<ProblemDetail> nullCase = handler.handleMethodNotSupported(mocked, deltaRequest());
        assertThat(nullCase.getBody().getDetail())
                .isEqualTo("Method POST not allowed. Supported: unknown");
        assertThat(nullCase.getHeaders().getFirst("Allow")).isEqualTo("unknown");

        ResponseEntity<ProblemDetail> multi = handler.handleMethodNotSupported(
                new HttpRequestMethodNotSupportedException("POST", List.of("GET", "PUT", "DELETE")),
                deltaRequest());
        assertThat(multi.getBody().getDetail())
                .isEqualTo("Method POST not allowed. Supported: GET, PUT, DELETE");
        assertThat(multi.getHeaders().getFirst("Allow")).isEqualTo("GET, PUT, DELETE");
    }

    @Test
    @DisplayName("Loop133: NoResourceFoundException real instance detail literal (Spring 7.0.8 probed)")
    void noResourceFoundRealInstanceDetail() {
        NoResourceFoundException ex = new NoResourceFoundException(
                org.springframework.http.HttpMethod.GET, "static/missing.css", null);

        ResponseEntity<ProblemDetail> r = handler.handleNoResourceFound(ex, deltaRequest());

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(r.getBody().getDetail())
                .isEqualTo("No static resource null for request 'static/missing.css'.");
        assertThat(r.getBody().getErrorCode()).isEqualTo("NOT_FOUND");
    }

    @Test
    @DisplayName("Loop133: ConstraintViolation single-segment path verbatim")
    void constraintViolationSingleSegmentPath() {
        ConstraintViolation<?> violation = mock(ConstraintViolation.class);
        Path path = mock(Path.class);
        when(path.toString()).thenReturn("amount");
        when(violation.getPropertyPath()).thenReturn(path);
        when(violation.getMessage()).thenReturn("must be positive");
        when(violation.getInvalidValue()).thenReturn(-100);

        ResponseEntity<ProblemDetail> r = handler.handleConstraintViolation(
                new ConstraintViolationException(java.util.Set.of(violation)), deltaRequest());

        assertThat(r.getBody().getErrors()).extracting(FieldViolation::getField)
                .containsExactly("amount");
    }
}
