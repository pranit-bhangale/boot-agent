package com.boot.agent.hitl.api;

/**
 * Thread-scoped conversation identifier context isolating HITL session allowlists per public chat session.
 */
public final class HitlConversationContext {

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
