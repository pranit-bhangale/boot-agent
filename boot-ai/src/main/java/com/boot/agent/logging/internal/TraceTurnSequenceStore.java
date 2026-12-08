package com.boot.agent.logging.internal;

import com.boot.agent.logging.api.LoggingProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

/**
 * Maintains per-conversation monotonic turn sequence numbers in a bounded {@link AtomicReference} map.
 */
@Component
class TraceTurnSequenceStore {

    private static final int MAX_TRACKED_CONVERSATIONS = 2000;

    private final LoggingProperties properties;
    private final AtomicReference<Map<String, AtomicInteger>> counters = new AtomicReference<>(Map.of());

    TraceTurnSequenceStore(LoggingProperties properties) {
        this.properties = properties;
    }

    int nextTurnSequence(String conversationId) {
        String key = (conversationId == null || conversationId.isBlank()) ? "unknown" : conversationId.trim();
        AtomicInteger counter = this.counters.get().get(key);
        if (counter == null) {
            int seed = countExistingTurnsOnDisk(key);
            Map<String, AtomicInteger> updated = this.counters.updateAndGet(current -> {
                if (current.containsKey(key)) return current;
                LinkedHashMap<String, AtomicInteger> next = new LinkedHashMap<>(current.size() + 1, 0.75f, true);
                next.putAll(current);
                while (next.size() >= MAX_TRACKED_CONVERSATIONS) {
                    var it = next.entrySet().iterator();
                    if (it.hasNext()) {
                        it.next();
                        it.remove();
                    } else {
                        break;
                    }
                }
                next.put(key, new AtomicInteger(seed));
                return Collections.unmodifiableMap(next);
            });
            counter = updated.get(key);
        }
        return counter.incrementAndGet();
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
