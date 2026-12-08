package com.boot.agent.chat.internal;

import org.jspecify.annotations.NonNull;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.Session;
import org.springframework.ai.session.SessionEvent;
import org.springframework.ai.session.SessionRepository;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Bounded, TTL-enforcing Decorator around {@link InMemorySessionRepository}.
 * Tracks active session keys in an {@link AtomicReference}-backed immutable LRU index
 * to prevent unbounded memory growth on public chat endpoints.
 */
class InMemorySessionRepository implements SessionRepository {

    private final SessionRepository delegate;
    private final int maxSessions;
    private final Duration sessionTtl;
    private final AtomicReference<Map<String, Instant>> activeIndex = new AtomicReference<>(Map.of());
    private final AtomicReference<Instant> lastSweep = new AtomicReference<>(Instant.EPOCH);

    InMemorySessionRepository(int maxSessions, Duration sessionTtl) {
        this(org.springframework.ai.session.InMemorySessionRepository.builder().build(), maxSessions, sessionTtl);
    }

    InMemorySessionRepository(SessionRepository delegate, int maxSessions, Duration sessionTtl) {
        this.delegate = delegate;
        this.maxSessions = Math.max(1, maxSessions);
        this.sessionTtl = sessionTtl;
    }

    @Override
    public @NonNull Session save(@NonNull Session session) {
        sweepIfDue();
        Session saved = this.delegate.save(session);
        trackSession(saved.id());
        return saved;
    }

    @Override
    public boolean saveIfAbsent(@NonNull Session session) {
        sweepIfDue();
        boolean created = this.delegate.saveIfAbsent(session);
        if (created) trackSession(session.id());
        return created;
    }

    @Override
    public Session findById(@NonNull String id) {
        sweepIfDue();
        Session found = this.delegate.findById(id);
        if (found != null) trackSession(found.id());
        return found;
    }

    @Override
    public @NonNull List<Session> findByMetadata(@NonNull String key, @NonNull String value) {
        return this.delegate.findByMetadata(key, value);
    }

    @Override
    public void delete(@NonNull String id) {
        this.delegate.delete(id);
        this.activeIndex.updateAndGet(current -> {
            if (!current.containsKey(id)) return current;
            LinkedHashMap<String, Instant> next = new LinkedHashMap<>(current);
            next.remove(id);
            return Collections.unmodifiableMap(next);
        });
    }

    @Override
    public int deleteExpiredSessions(@NonNull Instant cutoff) {
        int removed = this.delegate.deleteExpiredSessions(cutoff);
        this.activeIndex.updateAndGet(current -> {
            LinkedHashMap<String, Instant> next = new LinkedHashMap<>(current.size());
            for (Map.Entry<String, Instant> entry : current.entrySet()) {
                if (!entry.getValue().isBefore(cutoff)) next.put(entry.getKey(), entry.getValue());
            }
            return Collections.unmodifiableMap(next);
        });
        return removed;
    }

    @Override
    public void appendEvent(@NonNull SessionEvent event) {
        this.delegate.appendEvent(event);
        trackSession(event.getSessionId());
    }

    @Override
    public boolean appendEvents(@NonNull String sessionId, @NonNull List<SessionEvent> events, long expectedVersion) {
        boolean appended = this.delegate.appendEvents(sessionId, events, expectedVersion);
        if (appended) trackSession(sessionId);
        return appended;
    }

    @Override
    public long getEventVersion(@NonNull String sessionId) {
        return this.delegate.getEventVersion(sessionId);
    }

    @Override
    public @NonNull List<SessionEvent> findEvents(@NonNull String sessionId, @NonNull EventFilter filter) {
        return this.delegate.findEvents(sessionId, filter);
    }

    private void sweepIfDue() {
        Instant now = Instant.now();
        Instant prev = this.lastSweep.get();
        if (Duration.between(prev, now).compareTo(Duration.ofMinutes(1)) < 0) return;
        if (this.lastSweep.compareAndSet(prev, now)) deleteExpiredSessions(now);
    }

    private void trackSession(String sessionId) {
        Instant expiresAt = Instant.now().plus(this.sessionTtl);
        List<String> evictedIds = new java.util.ArrayList<>();
        this.activeIndex.updateAndGet(current -> {
            LinkedHashMap<String, Instant> next = new LinkedHashMap<>(current.size() + 1, 0.75f, true);
            Instant now = Instant.now();
            for (Map.Entry<String, Instant> entry : current.entrySet()) {
                if (now.isAfter(entry.getValue())) evictedIds.add(entry.getKey());
                else next.put(entry.getKey(), entry.getValue());
            }
            next.put(sessionId, expiresAt);
            while (next.size() > this.maxSessions) {
                var it = next.entrySet().iterator();
                if (!it.hasNext()) break;
                Map.Entry<String, Instant> oldest = it.next();
                if (!oldest.getKey().equals(sessionId)) {
                    evictedIds.add(oldest.getKey());
                    it.remove();
                } else {
                    break;
                }
            }
            return Collections.unmodifiableMap(next);
        });
        for (String evictedId : evictedIds) {
            this.delegate.delete(evictedId);
        }
    }
}
