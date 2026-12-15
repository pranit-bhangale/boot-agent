package com.boot.agent.guardrail.api;

/**
 * Lifecycle phase being validated by the guardrail pipeline.
 */
public enum ValidationPhase {
    INPUT,
    TOOL_CALL,
    TOOL_RESULT,
    OUTPUT
}
