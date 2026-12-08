package com.boot.agent.chat.internal;

import com.boot.agent.chat.api.ChatProperties;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Manages opaque, server-issued chat session identifiers in an {@link AtomicReference}
 * so public API callers cannot hijack predictable IDs like {@code "default"} or enumerate sessions.
 */
@Component
class ChatSessionManager {

    private final ChatProperties properties;
    private final AtomicReference<Map<String, Instant>> issuedSessions = new AtomicReference<>(Map.of());

    ChatSessionManager(ChatProperties properties) {
        this.properties = properties;
    }

    void revoke(String conversationId) {
        String canonical = resolveOrIssue(conversationId);
        this.issuedSessions.updateAndGet(current -> {
            if (!current.containsKey(canonical)) return current;
            LinkedHashMap<String, Instant> next = new LinkedHashMap<>(current);
            next.remove(canonical);
            return Collections.unmodifiableMap(next);
        });
    }

    String resolveOrIssue(String requestedId) {
        if (requestedId == null || requestedId.isBlank()) return issueNew();
        String candidate = requestedId.trim();
        UUID parsed;
        try {
            parsed = UUID.fromString(candidate);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid conversationId format.");
        }
        String canonical = parsed.toString();
        Instant expiresAt = this.issuedSessions.get().get(canonical);
        Instant now = Instant.now();
        if (expiresAt == null || now.isAfter(expiresAt)) {
            throw new IllegalArgumentException("Conversation session is unknown or expired.");
        }
        touchSession(canonical, now.plus(this.properties.sessionTtl()));
        return canonical;
    }

    String issueNew() {
        String id = UUID.randomUUID().toString();
        touchSession(id, Instant.now().plus(this.properties.sessionTtl()));
        return id;
    }

    private void touchSession(String id, Instant expiresAt) {
        Instant now = Instant.now();
        int max = this.properties.maxSessions();
        this.issuedSessions.updateAndGet(current -> {
            LinkedHashMap<String, Instant> next = new LinkedHashMap<>(current.size() + 1, 0.75f, true);
            for (Map.Entry<String, Instant> entry : current.entrySet()) {
                if (!now.isAfter(entry.getValue())) next.put(entry.getKey(), entry.getValue());
            }
            next.put(id, expiresAt);
            while (next.size() > max) {
                var it = next.entrySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                } else {
                    break;
                }
            }
            return Collections.unmodifiableMap(next);
        });
    }
}
