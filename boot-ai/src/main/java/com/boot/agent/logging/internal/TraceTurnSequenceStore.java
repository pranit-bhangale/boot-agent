package com.boot.agent.logging.internal;

import com.boot.agent.logging.api.LoggingProperties;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Maintains per-conversation monotonic turn sequence numbers in PostgreSQL ({@code agent_turn_sequences})
 * so horizontal replicas produce collision-free turn numbering.
 */
@Component
class TraceTurnSequenceStore {

    private static final String INCREMENT_SQL = """
            UPDATE agent_turn_sequences
            SET last_sequence = last_sequence + 1, updated_at = CURRENT_TIMESTAMP
            WHERE conversation_id = ?
            """;

    private static final String INSERT_SQL = """
            INSERT INTO agent_turn_sequences (conversation_id, last_sequence, updated_at)
            VALUES (?, ?, CURRENT_TIMESTAMP)
            """;

    private static final String SELECT_SQL = """
            SELECT last_sequence FROM agent_turn_sequences WHERE conversation_id = ?
            """;

    private final LoggingProperties properties;
    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;

    TraceTurnSequenceStore(
            LoggingProperties properties,
            JdbcTemplate jdbcTemplate,
            TransactionTemplate transactionTemplate
    ) {
        this.properties = properties;
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
    }

    int nextTurnSequence(String conversationId) {
        String key = (conversationId == null || conversationId.isBlank()) ? "unknown" : conversationId.trim();
        Integer next = this.transactionTemplate.execute(status -> {
            int updated = this.jdbcTemplate.update(INCREMENT_SQL, key);
            if (updated == 0) {
                int seed = countExistingTurnsOnDisk(key) + 1;
                try {
                    this.jdbcTemplate.update(INSERT_SQL, key, seed);
                    return seed;
                } catch (DuplicateKeyException ignored) {
                    this.jdbcTemplate.update(INCREMENT_SQL, key);
                }
            }
            return this.jdbcTemplate.queryForObject(SELECT_SQL, Integer.class, key);
        });
        return Objects.requireNonNullElse(next, 1);
    }

    private int countExistingTurnsOnDisk(String conversationId) {
        Path convDir = Path.of(this.properties.storageDir(), sanitizeSegment(conversationId));
        if (!Files.isDirectory(convDir)) return 0;
        try (Stream<Path> files = Files.list(convDir)) {
            return (int) files
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().startsWith("turn-") && p.getFileName().toString().endsWith(".json"))
                    .count();
        } catch (IOException ex) {
            return 0;
        }
    }

    static String sanitizeSegment(String value) {
        if (value == null || value.isBlank()) return "unknown";
        return value.trim().replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
