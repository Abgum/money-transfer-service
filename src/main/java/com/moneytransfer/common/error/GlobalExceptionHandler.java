package com.moneytransfer.common.error;

import java.util.List;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ProblemDetail> handleBusiness(BusinessException ex) {
        log.info("Request rejected: {} - {}", ex.code(), ex.getMessage());
        return ResponseEntity.status(ex.code().status()).body(Problems.of(ex.code(), ex.getMessage()));
    }

    /**
     * The lock wait timed out, or the database cancelled this transaction to resolve a deadlock.
     * The transaction was rolled back, so the client can safely retry with the same Idempotency-Key.
     */
    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<ProblemDetail> handleLockTimeout(PessimisticLockingFailureException ex) {
        log.warn("Could not lock the account: {}", ex.getMessage());
        return ResponseEntity.status(ErrorCode.RESOURCE_BUSY.status())
                .header(HttpHeaders.RETRY_AFTER, "1")
                .body(Problems.of(ErrorCode.RESOURCE_BUSY,
                        "The account is busy right now. Retry with the same Idempotency-Key."));
    }

    /** Internal details are not sent to the client; the log entry can be found by correlationId. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex) {
        log.error("Unexpected error", ex);
        return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.status())
                .body(Problems.of(ErrorCode.INTERNAL_ERROR, "An unexpected error occurred."));
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<Violation> violations = ex.getBindingResult().getAllErrors().stream()
                .map(error -> new Violation(
                        error instanceof FieldError field ? field.getField() : error.getObjectName(),
                        error.getDefaultMessage()))
                .toList();
        return validationFailed(violations);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<Violation> violations = ex.getParameterValidationResults().stream()
                .flatMap(result -> toViolations(
                        result.getMethodParameter().getParameterName(), result.getResolvableErrors()))
                .toList();
        return validationFailed(violations);
    }

    /** Everything else Spring MVC catches: malformed JSON, a missing header, a parameter of the wrong type. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, status, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem) {
            Problems.decorate(problem,
                    status.is4xxClientError() ? ErrorCode.VALIDATION_FAILED : ErrorCode.INTERNAL_ERROR);
        }
        return response;
    }

    private static Stream<Violation> toViolations(String field, List<? extends MessageSourceResolvable> errors) {
        return errors.stream().map(error -> new Violation(field, error.getDefaultMessage()));
    }

    private static ResponseEntity<Object> validationFailed(List<Violation> violations) {
        ProblemDetail problem = Problems.of(ErrorCode.VALIDATION_FAILED, "The request is not valid.");
        problem.setProperty("violations", violations);
        return ResponseEntity.badRequest().body(problem);
    }

    record Violation(String field, String message) {
    }
}
