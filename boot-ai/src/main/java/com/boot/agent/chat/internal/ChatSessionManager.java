package com.boot.agent.chat.internal;

import com.boot.agent.chat.api.ChatProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * PostgreSQL-backed opaque session registry in {@code agent_chat_sessions} so public chat sessions
 * survive pod restarts, remain valid across horizontal replicas, and prevent predictable ID spoofing.
 */
@Component
class ChatSessionManager {

    private static final String SELECT_EXPIRY_SQL = """
            SELECT expires_at FROM agent_chat_sessions WHERE conversation_id = ?
            """;

    private static final String INSERT_SESSION_SQL = """
            INSERT INTO agent_chat_sessions (conversation_id, expires_at, last_accessed_at)
            VALUES (?, ?, ?)
            """;

    private static final String TOUCH_SESSION_SQL = """
            UPDATE agent_chat_sessions
            SET expires_at = ?, last_accessed_at = ?
            WHERE conversation_id = ?
            """;

    private static final String DELETE_SESSION_SQL = """
            DELETE FROM agent_chat_sessions WHERE conversation_id = ?
            """;

    private static final String DELETE_EXPIRED_SQL = """
            DELETE FROM agent_chat_sessions WHERE expires_at < ?
            """;

    private static final String EVICT_EXCESS_SQL = """
            DELETE FROM agent_chat_sessions
            WHERE conversation_id IN (
                SELECT conversation_id FROM agent_chat_sessions
                ORDER BY last_accessed_at ASC, conversation_id ASC
                LIMIT ?
            )
            """;

    private final ChatProperties properties;
    private final JdbcTemplate jdbcTemplate;

    ChatSessionManager(ChatProperties properties, JdbcTemplate jdbcTemplate) {
        this.properties = properties;
        this.jdbcTemplate = jdbcTemplate;
    }

    void revoke(String conversationId) {
        String canonical = resolveOrIssue(conversationId);
        this.jdbcTemplate.update(DELETE_SESSION_SQL, canonical);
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
        Instant now = Instant.now();
        List<Timestamp> rows = this.jdbcTemplate.queryForList(SELECT_EXPIRY_SQL, Timestamp.class, canonical);
        if (rows.isEmpty() || rows.getFirst() == null || now.isAfter(rows.getFirst().toInstant())) {
            throw new IllegalArgumentException("Conversation session is unknown or expired.");
        }
        Instant nextExpiry = now.plus(this.properties.sessionTtl());
        this.jdbcTemplate.update(TOUCH_SESSION_SQL, Timestamp.from(nextExpiry), Timestamp.from(now), canonical);
        return canonical;
    }

    String issueNew() {
        Instant now = Instant.now();
        this.jdbcTemplate.update(DELETE_EXPIRED_SQL, Timestamp.from(now));
        String id = UUID.randomUUID().toString();
        Instant expiresAt = now.plus(this.properties.sessionTtl());
        this.jdbcTemplate.update(INSERT_SESSION_SQL, id, Timestamp.from(expiresAt), Timestamp.from(now));
        Integer total = this.jdbcTemplate.queryForObject("SELECT COUNT(*) FROM agent_chat_sessions", Integer.class);
        int max = this.properties.maxSessions();
        if (total != null && total > max) {
            this.jdbcTemplate.update(EVICT_EXCESS_SQL, total - max);
        }
        return id;
    }
}
