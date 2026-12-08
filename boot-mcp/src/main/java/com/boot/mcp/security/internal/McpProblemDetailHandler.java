package com.boot.mcp.security.internal;

import com.boot.mcp.shared.api.ConnectorException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Global RFC-7807 {@link ProblemDetail} exception translator ensuring internal stack traces
 * and implementation details never leak to HTTP callers.
 */
@Slf4j
@RestControllerAdvice
class McpProblemDetailHandler {

    @ExceptionHandler(AccessDeniedException.class)
    ProblemDetail handleAccessDenied(AccessDeniedException ex) {
        log.warn("[SECURITY] [ACCESS-DENIED] {}", ex.getMessage());
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "Insufficient OAuth2 scope or permissions.");
        pd.setTitle("Forbidden");
        return pd;
    }

    @ExceptionHandler(ConnectorException.class)
    ProblemDetail handleConnectorException(ConnectorException ex) {
        HttpStatus status = switch (ex.getErrorCode()) {
            case VALIDATION_FAILED -> HttpStatus.BAD_REQUEST;
            case UNAUTHORIZED -> HttpStatus.FORBIDDEN;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case RATE_LIMITED -> HttpStatus.TOO_MANY_REQUESTS;
            case TIMEOUT -> HttpStatus.GATEWAY_TIMEOUT;
            case UPSTREAM_ERROR -> HttpStatus.BAD_GATEWAY;
        };
        log.warn("[SECURITY] [CONNECTOR-ERROR] code={}, connector={}, reason={}",
                ex.getErrorCode(), ex.getConnectorId(), ex.getMessage());
        String safeDetail = ex.getErrorCode() == ConnectorException.ErrorCode.VALIDATION_FAILED
                ? "Connector request validation failed."
                : "Connector request could not be completed.";
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, safeDetail);
        pd.setTitle(ex.getErrorCode().name());
        return pd;
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail handleBadRequest(IllegalArgumentException ex) {
        log.warn("[SECURITY] [BAD-REQUEST] {}", ex.getMessage());
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid request parameters.");
        pd.setTitle("Invalid Request");
        return pd;
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception ex) {
        log.error("[SECURITY] [UNEXPECTED-ERROR] type={}", ex.getClass().getSimpleName(), ex);
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error.");
        pd.setTitle("Internal Error");
        return pd;
    }
}
