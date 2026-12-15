package com.boot.agent.logging.api;

/**
 * Canonical span categories inside a conversation turn trace tree.
 */
public enum SpanType {
    CHAT_TURN,
    GUARDRAIL_CHECK,
    LLM_CALL,
    HITL_DECISION,
    TOOL_EXECUTION
}
