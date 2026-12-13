package com.boot.agent.logging.internal;

import com.boot.agent.logging.api.LoggingProperties;
import com.boot.agent.logging.api.Trace;
import com.boot.agent.logging.api.TraceSink;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Persists each completed {@link Trace} as a dedicated JSON file under
 * {@code <storage-dir>/<conversationId>/turn-<seq>-<traceId>.json} using atomic write-and-move.
 */
@Slf4j
@Order(0)
@Component
class JsonFileTraceSink implements TraceSink {

    private static final JsonMapper MAPPER = JsonMapper.shared();

    private final LoggingProperties properties;

    JsonFileTraceSink(LoggingProperties properties) {
        this.properties = properties;
    }

    @Override
    public void write(Trace trace) {
        if (!this.properties.enabled() || trace == null) return;
        String convSegment = TraceTurnSequenceStore.sanitizeSegment(trace.conversationId());
        String traceSegment = TraceTurnSequenceStore.sanitizeSegment(trace.traceId());
        String filename = String.format("turn-%04d-%s.json", trace.turnSequence(), traceSegment);
        Path baseDir = Path.of(this.properties.storageDir()).toAbsolutePath().normalize();
        Path convDir = baseDir.resolve(convSegment).normalize();
        if (!convDir.startsWith(baseDir)) throw new IllegalArgumentException("Invalid conversation directory path.");
        Path target = convDir.resolve(filename).normalize();
        Path temp = convDir.resolve("%s.tmp".formatted(filename)).normalize();
        try {
            Files.createDirectories(convDir);
            String json = this.properties.prettyPrint()
                    ? MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(trace) : MAPPER.writeValueAsString(trace);
            Files.writeString(temp, "%s%s".formatted(json, System.lineSeparator()), StandardCharsets.UTF_8);
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            log.debug("[TRACE-LOG] [FILE-WRITTEN] conv={}, traceId={}, file={}", trace.conversationId(), trace.traceId(), target.getFileName());
        } catch (IOException ex) {
            log.error("[TRACE-LOG] [FILE-WRITE-ERROR] conv={}, traceId={}, error={}", trace.conversationId(), trace.traceId(), ex.getMessage());
            try {
                Files.deleteIfExists(temp);
            } catch (IOException ignored) {
            }
        }
    }
}
