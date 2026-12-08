package com.boot.agent.guardrail.api;

/**
 * Public 4-phase guardrail evaluation service.
 */
public interface GuardrailService {

    GuardrailResult evaluate(String text, ValidationPhase phase);

    void validateInput(String prompt);

    void validateToolCall(String toolName, String argumentsJson);

    void validateToolResult(String toolName, String resultPayload);

    void validateOutput(String response);
}
