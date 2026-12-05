package com.tally.web;

import com.tally.domain.LedgerException;
import com.tally.infrastructure.observability.RequestIdFilter;
import jakarta.validation.ConstraintViolationException;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Translates every failure into an RFC 9457 {@code application/problem+json} body with a stable
 * {@code type} URI, so clients branch on {@code type} rather than parsing messages.
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);
    private static final String TYPE_BASE = "https://tally.dev/problems/";

    @ExceptionHandler(LedgerException.class)
    ProblemDetail ledger(LedgerException ex) {
        // Exhaustive over the sealed hierarchy: a new LedgerException subtype will not compile until mapped.
        return switch (ex) {
            case LedgerException.AccountNotFound e -> problem(HttpStatus.NOT_FOUND, "account-not-found", e);
            case LedgerException.TransferNotFound e -> problem(HttpStatus.NOT_FOUND, "transfer-not-found", e);
            case LedgerException.InsufficientFunds e -> problem(HttpStatus.UNPROCESSABLE_ENTITY, "insufficient-funds", e);
            case LedgerException.CurrencyMismatch e -> problem(HttpStatus.UNPROCESSABLE_ENTITY, "currency-mismatch", e);
            case LedgerException.UnsupportedCurrency e -> problem(HttpStatus.UNPROCESSABLE_ENTITY, "unsupported-currency", e);
            case LedgerException.AccountNotActive e -> problem(HttpStatus.CONFLICT, "account-not-active", e);
            case LedgerException.SameAccountTransfer e -> problem(HttpStatus.UNPROCESSABLE_ENTITY, "same-account", e);
            case LedgerException.IdempotencyKeyReused e -> problem(HttpStatus.UNPROCESSABLE_ENTITY, "idempotency-key-reused", e);
            case LedgerException.InvalidStateTransition e -> problem(HttpStatus.CONFLICT, "invalid-state-transition", e);
        };
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail badArgument(IllegalArgumentException ex) {
        return problem(HttpStatus.BAD_REQUEST, "invalid-request", ex);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ProblemDetail constraintViolation(ConstraintViolationException ex) {
        ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "invalid-request", ex);
        pd.setProperty("errors", ex.getConstraintViolations().stream()
                .map(v -> Map.of("field", v.getPropertyPath().toString(), "message", v.getMessage()))
                .toList());
        return pd;
    }

    @ExceptionHandler({OptimisticLockingFailureException.class, PessimisticLockingFailureException.class})
    ProblemDetail concurrentModification(RuntimeException ex) {
        log.warn("Concurrent modification", ex);
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "concurrent update, retry the request");
        return decorate(pd, "concurrent-modification");
    }

    /** Raised by {@code @PreAuthorize} inside the MVC layer (the filter chain handles unauthenticated calls). */
    @ExceptionHandler(AccessDeniedException.class)
    ProblemDetail forbidden(AccessDeniedException ex) {
        return decorate(ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "access denied"), "forbidden");
    }

    /** Raised by the token endpoint for bad credentials. The detail is deliberately generic. */
    @ExceptionHandler(AuthenticationException.class)
    ProblemDetail unauthorized(AuthenticationException ex) {
        return decorate(ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "invalid credentials"), "unauthorized");
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(Exception ex) {
        log.error("Unhandled exception", ex);
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "unexpected error");
        return decorate(pd, "internal-error");
    }

    /** Framework-raised errors (validation, malformed JSON, missing headers, ...). */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, @Nullable Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, status, request);
        if (response != null && response.getBody() instanceof ProblemDetail pd) {
            decorate(pd, status.is4xxClientError() ? "invalid-request" : "internal-error");
            if (ex instanceof MethodArgumentNotValidException invalid) {
                List<Map<String, String>> errors = invalid.getBindingResult().getFieldErrors().stream()
                        .map(f -> Map.of("field", f.getField(), "message", String.valueOf(f.getDefaultMessage())))
                        .toList();
                pd.setProperty("errors", errors);
            }
        }
        return response;
    }

    private static ProblemDetail problem(HttpStatus status, String slug, Exception ex) {
        return decorate(ProblemDetail.forStatusAndDetail(status, ex.getMessage()), slug);
    }

    private static ProblemDetail decorate(ProblemDetail pd, String slug) {
        pd.setType(URI.create(TYPE_BASE + slug));
        String requestId = MDC.get(RequestIdFilter.MDC_KEY);
        if (requestId != null) {
            pd.setProperty("requestId", requestId);
        }
        return pd;
    }
}
