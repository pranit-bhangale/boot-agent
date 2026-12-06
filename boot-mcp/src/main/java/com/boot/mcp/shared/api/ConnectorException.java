package com.boot.mcp.shared.api;

import lombok.Getter;

/**
 * Safe domain exception thrown by connectors and MCP handlers without exposing internal stack traces.
 */
@Getter
public class ConnectorException extends RuntimeException {

    private final ErrorCode errorCode;
    private final String connectorId;

    public ConnectorException(ErrorCode errorCode, String connectorId, String message) {
        super(message);
        this.errorCode = errorCode;
        this.connectorId = connectorId;
    }

    public ConnectorException(ErrorCode errorCode, String connectorId, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
        this.connectorId = connectorId;
    }

    public enum ErrorCode {
        VALIDATION_FAILED,
        UNAUTHORIZED,
        NOT_FOUND,
        RATE_LIMITED,
        TIMEOUT,
        UPSTREAM_ERROR
    }
}
