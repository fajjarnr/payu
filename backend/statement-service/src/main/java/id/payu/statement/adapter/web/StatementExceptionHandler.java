package id.payu.statement.adapter.web;

import id.payu.api.common.exception.problem.ProblemDetail;
import id.payu.api.common.exception.problem.Rfc9457GlobalExceptionHandler;
import id.payu.statement.domain.model.ReceiptException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Loop 30: moved from config package (ArchUnit: Config layer may not access
 * Domain) and gained the ReceiptException mapping the parent lacks
 * (ReceiptException is not a BusinessException, so every receipt error was 500).
 */
@RestControllerAdvice
@org.springframework.core.annotation.Order(0)
public class StatementExceptionHandler extends Rfc9457GlobalExceptionHandler {

    // Map receipt codes deliberately: 001/002 not-found, 003 expired,
    // 005 ownership forbidden.
    @ExceptionHandler(ReceiptException.class)
    public ResponseEntity<ProblemDetail> handleReceiptException(
            ReceiptException ex, HttpServletRequest request) {
        HttpStatus status = switch (ex.getErrorCode()) {
            case "RECEIPT_001", "RECEIPT_002" -> HttpStatus.NOT_FOUND;
            case "RECEIPT_003" -> HttpStatus.GONE;
            case "RECEIPT_005" -> HttpStatus.FORBIDDEN;
            default -> HttpStatus.BAD_REQUEST;
        };
        return respondWith(status, status.getReasonPhrase(), ex.getMessage(), ex.getErrorCode(), request);
    }
}
