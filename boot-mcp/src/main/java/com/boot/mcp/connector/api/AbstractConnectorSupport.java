package com.boot.mcp.connector.api;

import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.security.api.CallerContextResolver;
import com.boot.mcp.shared.api.ConnectorException;
import com.boot.mcp.shared.api.ConnectorException.ErrorCode;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * Shared base abstraction providing caller resolution and Bean Validation across tool, resource, and prompt connectors.
 */
public abstract class AbstractConnectorSupport {

    private final CallerContextResolver callerResolver;
    private final Validator validator;

    protected AbstractConnectorSupport(CallerContextResolver callerResolver, Validator validator) {
        this.callerResolver = callerResolver;
        this.validator = validator;
    }

    protected final CallerContext resolveCaller() {
        return this.callerResolver.resolveCurrent();
    }

    protected final <T> void validateInput(String connectorId, T input) {
        if (input == null || this.validator == null) {
            return;
        }
        Set<ConstraintViolation<T>> violations = this.validator.validate(input);
        if (!violations.isEmpty()) {
            String details = violations.stream()
                    .map(v -> "%s: %s".formatted(v.getPropertyPath(), v.getMessage()))
                    .collect(Collectors.joining("; "));
            throw new ConnectorException(ErrorCode.VALIDATION_FAILED, connectorId, details);
        }
    }
}
