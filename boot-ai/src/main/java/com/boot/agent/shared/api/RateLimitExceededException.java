package com.boot.agent.shared.api;

/**
 * Exception thrown when a public API caller exceeds the configured request rate limit.
 */
public class RateLimitExceededException extends RuntimeException {

    public RateLimitExceededException(String message) {
        super(message);
    }
}
