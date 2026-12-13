package com.boot.analytics.shared.api;

import java.time.Instant;

/**
 * Shared contract for paginated, time-bounded analytics query requests.
 */
public interface PageableQuery {

    int DEFAULT_LIMIT = 50;
    int MAX_LIMIT = 200;

    Integer limit();

    Integer offset();

    String sortDirection();

    Instant from();

    Instant to();

    default int resolvedLimit() {
        Integer raw = limit();
        return raw != null ? Math.clamp(raw, 1, MAX_LIMIT) : DEFAULT_LIMIT;
    }

    default int resolvedOffset() {
        Integer raw = offset();
        return raw != null ? Math.max(0, raw) : 0;
    }

    default boolean ascending() {
        return "ASC".equalsIgnoreCase(sortDirection());
    }
}
