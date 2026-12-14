package com.boot.agent.hitl.api;

/**
 * Conversation identifier context isolating HITL session allowlists and approval requests
 * per public chat session across both ThreadLocal and Spring AI ToolContext propagation.
 */
public final class HitlConversationContext {

    public static final String TOOL_CONTEXT_KEY = "hitlConversationId";
    private static final String DEFAULT_SCOPE = "__default__";
    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private HitlConversationContext() {
    }

    public static void set(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) CURRENT.remove();
        else CURRENT.set(conversationId.trim());
    }

    public static String current() {
        String id = CURRENT.get();
        return (id != null && !id.isBlank()) ? id : DEFAULT_SCOPE;
    }

    public static void clear() {
        CURRENT.remove();
    }
}
