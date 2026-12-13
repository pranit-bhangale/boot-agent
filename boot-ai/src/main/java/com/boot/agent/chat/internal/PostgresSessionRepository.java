package com.boot.agent.chat.internal;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.EventType;
import org.springframework.ai.session.Session;
import org.springframework.ai.session.SessionEvent;
import org.springframework.ai.session.SessionRepository;
import org.springframework.ai.session.support.SessionEventCodec;
import org.springframework.ai.session.support.SessionEventCodec.EncodedEvent;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.Assert;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * PostgreSQL-backed {@link SessionRepository} storing conversation sessions and append-only
 * {@link SessionEvent} logs across application replicas using {@link SessionEventCodec}.
 */
class PostgresSessionRepository implements SessionRepository {

    private static final String SELECT_SESSION_SQL = """
            SELECT session_id, created_at, expires_at, metadata_json
            FROM agent_sessions
            WHERE session_id = ?
            """;

    private static final String SELECT_ALL_SESSIONS_SQL = """
            SELECT session_id, created_at, expires_at, metadata_json
            FROM agent_sessions
            ORDER BY created_at ASC, session_id ASC
            """;

    private static final String INSERT_SESSION_SQL = """
            INSERT INTO agent_sessions (session_id, created_at, expires_at, metadata_json, event_version)
            VALUES (?, ?, ?, ?, 0)
            """;

    private static final String UPDATE_SESSION_SQL = """
            UPDATE agent_sessions
            SET expires_at = ?, metadata_json = ?
            WHERE session_id = ?
            """;

    private static final String DELETE_SESSION_SQL = """
            DELETE FROM agent_sessions WHERE session_id = ?
            """;

    private static final String DELETE_EXPIRED_SQL = """
            DELETE FROM agent_sessions WHERE expires_at IS NOT NULL AND expires_at < ?
            """;

    private static final String SELECT_EVENT_SESSION_SQL = """
            SELECT session_id FROM agent_session_events WHERE event_id = ?
            """;

    private static final String SELECT_SESSION_VERSION_SQL = """
            SELECT event_version FROM agent_sessions WHERE session_id = ?
            """;

    private static final String SELECT_NEXT_SEQ_SQL = """
            SELECT COALESCE(MAX(seq), 0) FROM agent_session_events WHERE session_id = ?
            """;

    private static final String INSERT_EVENT_SQL = """
            INSERT INTO agent_session_events (
                event_id, session_id, seq, event_timestamp, event_type,
                message_type, message_text, payload_json, metadata_json
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private static final String INCREMENT_VERSION_SQL = """
            UPDATE agent_sessions SET event_version = event_version + 1 WHERE session_id = ?
            """;

    private static final String CAS_VERSION_SQL = """
            UPDATE agent_sessions
            SET event_version = event_version + 1
            WHERE session_id = ? AND event_version = ?
            """;

    private static final String SELECT_EVENTS_SQL = """
            SELECT event_id, session_id, event_timestamp, event_type,
                   message_type, message_text, payload_json, metadata_json
            FROM agent_session_events
            WHERE session_id = ?
            ORDER BY seq ASC
            """;

    private static final String EVICT_EXCESS_SESSIONS_SQL = """
            DELETE FROM agent_sessions
            WHERE session_id IN (
                SELECT session_id FROM agent_sessions
                ORDER BY COALESCE(expires_at, created_at) ASC, created_at ASC
                LIMIT ?
            )
            """;

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final SessionEventCodec codec = new SessionEventCodec();
    private final int maxSessions;
    private final AtomicReference<Instant> lastSweep = new AtomicReference<>(Instant.EPOCH);

    PostgresSessionRepository(
            JdbcTemplate jdbcTemplate,
            TransactionTemplate transactionTemplate,
            int maxSessions
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
        this.maxSessions = Math.max(1, maxSessions);
    }

    @Override
    public @NonNull Session save(@NonNull Session session) {
        Assert.notNull(session, "session must not be null");
        sweepIfDue();
        Session saved = this.transactionTemplate.execute(status -> {
            Session existing = findById(session.id());
            Timestamp expiresAt = toTimestamp(session.expiresAt());
            String metadataJson = this.codec.toJson(session.metadata());
            if (existing == null) {
                this.jdbcTemplate.update(
                        INSERT_SESSION_SQL,
                        session.id(),
                        Timestamp.from(session.createdAt()),
                        expiresAt,
                        metadataJson
                );
                enforceMaxSessions();
                return session;
            }
            this.jdbcTemplate.update(UPDATE_SESSION_SQL, expiresAt, metadataJson, session.id());
            return Session.builder()
                    .id(session.id())
                    .createdAt(existing.createdAt())
                    .expiresAt(session.expiresAt())
                    .metadata(session.metadata())
                    .build();
        });
        return Objects.requireNonNull(saved);
    }

    @Override
    public boolean saveIfAbsent(@NonNull Session session) {
        Assert.notNull(session, "session must not be null");
        sweepIfDue();
        try {
            this.jdbcTemplate.update(
                    INSERT_SESSION_SQL,
                    session.id(),
                    Timestamp.from(session.createdAt()),
                    toTimestamp(session.expiresAt()),
                    this.codec.toJson(session.metadata())
            );
            enforceMaxSessions();
            return true;
        } catch (DuplicateKeyException ex) {
            return false;
        }
    }

    @Override
    public @Nullable Session findById(@NonNull String sessionId) {
        Assert.hasText(sessionId, "sessionId must not be null or empty");
        List<Session> rows = this.jdbcTemplate.query(SELECT_SESSION_SQL, this::mapSession, sessionId);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    @Override
    public @NonNull List<Session> findByMetadata(@NonNull String name, @NonNull String value) {
        Assert.hasText(name, "name must not be null or empty");
        Assert.notNull(value, "value must not be null");
        return this.jdbcTemplate.query(SELECT_ALL_SESSIONS_SQL, this::mapSession)
                .stream()
                .filter(s -> s.metadata().containsKey(name) && value.equals(String.valueOf(s.metadata().get(name))))
                .toList();
    }

    @Override
    public void delete(@NonNull String sessionId) {
        Assert.hasText(sessionId, "sessionId must not be null or empty");
        this.jdbcTemplate.update(DELETE_SESSION_SQL, sessionId);
    }

    @Override
    public int deleteExpiredSessions(@NonNull Instant before) {
        Assert.notNull(before, "before must not be null");
        return this.jdbcTemplate.update(DELETE_EXPIRED_SQL, Timestamp.from(before));
    }

    @Override
    public void appendEvent(@NonNull SessionEvent event) {
        Assert.notNull(event, "event must not be null");
        this.transactionTemplate.executeWithoutResult(status -> {
            List<String> existingOwners = this.jdbcTemplate.queryForList(
                    SELECT_EVENT_SESSION_SQL, String.class, event.getId());
            if (!existingOwners.isEmpty()) {
                String owner = existingOwners.getFirst();
                if (!owner.equals(event.getSessionId())) {
                    throw new IllegalStateException("""
                            Event '%s' already belongs to session '%s'\
                            """.formatted(event.getId(), owner));
                }
                return;
            }
            if (findById(event.getSessionId()) == null) {
                throw new IllegalArgumentException("""
                        Session not found: %s\
                        """.formatted(event.getSessionId()));
            }
            Long currentSeq = this.jdbcTemplate.queryForObject(SELECT_NEXT_SEQ_SQL, Long.class, event.getSessionId());
            long nextSeq = (currentSeq != null ? currentSeq : 0L) + 1L;
            EncodedEvent encoded = this.codec.encode(event);
            this.jdbcTemplate.update(
                    INSERT_EVENT_SQL,
                    event.getId(),
                    event.getSessionId(),
                    nextSeq,
                    Timestamp.from(event.getTimestamp()),
                    encoded.type().name(),
                    encoded.messageType() != null ? encoded.messageType().name() : null,
                    encoded.text(),
                    encoded.payload(),
                    this.codec.toJson(event.getMetadata())
            );
            this.jdbcTemplate.update(INCREMENT_VERSION_SQL, event.getSessionId());
        });
    }

    @Override
    public boolean appendEvents(
            @NonNull String sessionId,
            @NonNull List<SessionEvent> events,
            long expectedVersion
    ) {
        Assert.hasText(sessionId, "sessionId must not be null or empty");
        Assert.notEmpty(events, "events must not be empty");
        Boolean appended = this.transactionTemplate.execute(status -> {
            if (findById(sessionId) == null) {
                throw new IllegalArgumentException("""
                        Session not found: %s\
                        """.formatted(sessionId));
            }
            Set<String> seenIds = new HashSet<>();
            for (SessionEvent event : events) {
                Assert.isTrue(sessionId.equals(event.getSessionId()),
                        () -> "Event '%s' belongs to session '%s'".formatted(event.getId(), event.getSessionId()));
                Assert.isTrue(seenIds.add(event.getId()),
                        () -> "Duplicate event id '%s' in batch".formatted(event.getId()));
            }
            int updated = this.jdbcTemplate.update(CAS_VERSION_SQL, sessionId, expectedVersion);
            if (updated == 0) {
                return false;
            }
            Long currentSeq = this.jdbcTemplate.queryForObject(SELECT_NEXT_SEQ_SQL, Long.class, sessionId);
            long baseSeq = (currentSeq != null ? currentSeq : 0L) + 1L;
            this.jdbcTemplate.batchUpdate(INSERT_EVENT_SQL, new BatchPreparedStatementSetter() {
                @Override
                public void setValues(@NonNull PreparedStatement ps, int i) throws SQLException {
                    SessionEvent event = events.get(i);
                    EncodedEvent encoded = PostgresSessionRepository.this.codec.encode(event);
                    ps.setString(1, event.getId());
                    ps.setString(2, event.getSessionId());
                    ps.setLong(3, baseSeq + i);
                    ps.setTimestamp(4, Timestamp.from(event.getTimestamp()));
                    ps.setString(5, encoded.type().name());
                    ps.setString(6, encoded.messageType() != null ? encoded.messageType().name() : null);
                    ps.setString(7, encoded.text());
                    ps.setString(8, encoded.payload());
                    ps.setString(9, PostgresSessionRepository.this.codec.toJson(event.getMetadata()));
                }

                @Override
                public int getBatchSize() {
                    return events.size();
                }
            });
            return true;
        });
        return Boolean.TRUE.equals(appended);
    }

    @Override
    public long getEventVersion(@NonNull String sessionId) {
        Assert.hasText(sessionId, "sessionId must not be null or empty");
        List<Long> versions = this.jdbcTemplate.queryForList(SELECT_SESSION_VERSION_SQL, Long.class, sessionId);
        return versions.isEmpty() || versions.getFirst() == null ? 0L : versions.getFirst();
    }

    @Override
    public @NonNull List<SessionEvent> findEvents(@NonNull String sessionId, @NonNull EventFilter filter) {
        Assert.hasText(sessionId, "sessionId must not be null or empty");
        Assert.notNull(filter, "filter must not be null");
        List<SessionEvent> events = this.jdbcTemplate.query(SELECT_EVENTS_SQL, this::mapEvent, sessionId);
        return filter.apply(events);
    }

    private Session mapSession(ResultSet rs, int rowNum) throws SQLException {
        Timestamp createdTs = rs.getTimestamp("created_at");
        Timestamp expiresTs = rs.getTimestamp("expires_at");
        String metadataJson = rs.getString("metadata_json");
        Session.Builder builder = Session.builder()
                .id(rs.getString("session_id"))
                .createdAt(createdTs != null ? createdTs.toInstant() : Instant.now())
                .expiresAt(expiresTs != null ? expiresTs.toInstant() : null);
        if (metadataJson != null && !metadataJson.isBlank()) {
            builder.metadata(this.codec.fromJsonMap(metadataJson));
        }
        return builder.build();
    }

    private SessionEvent mapEvent(ResultSet rs, int rowNum) throws SQLException {
        EventType eventType = EventType.of(rs.getString("event_type"));
        String messageTypeRaw = rs.getString("message_type");
        MessageType messageType = (messageTypeRaw != null && !messageTypeRaw.isBlank())
                ? MessageType.valueOf(messageTypeRaw)
                : null;
        EncodedEvent encoded = new EncodedEvent(
                eventType,
                messageType,
                rs.getString("message_text"),
                rs.getString("payload_json")
        );
        Timestamp ts = rs.getTimestamp("event_timestamp");
        String metadataJson = rs.getString("metadata_json");
        return this.codec.decode(encoded)
                .id(rs.getString("event_id"))
                .sessionId(rs.getString("session_id"))
                .timestamp(ts != null ? ts.toInstant() : Instant.now())
                .metadata(metadataJson != null ? this.codec.fromJsonMap(metadataJson) : java.util.Map.of())
                .build();
    }

    private void sweepIfDue() {
        Instant now = Instant.now();
        Instant prev = this.lastSweep.get();
        if (Duration.between(prev, now).compareTo(Duration.ofMinutes(1)) < 0) return;
        if (this.lastSweep.compareAndSet(prev, now)) deleteExpiredSessions(now);
    }

    private void enforceMaxSessions() {
        Integer total = this.jdbcTemplate.queryForObject("SELECT COUNT(*) FROM agent_sessions", Integer.class);
        if (total != null && total > this.maxSessions) {
            this.jdbcTemplate.update(EVICT_EXCESS_SESSIONS_SQL, total - this.maxSessions);
        }
    }

    private static @Nullable Timestamp toTimestamp(@Nullable Instant instant) {
        return instant != null ? Timestamp.from(instant) : null;
    }
}
