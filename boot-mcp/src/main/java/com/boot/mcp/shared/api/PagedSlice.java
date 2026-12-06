package com.boot.mcp.shared.api;

import lombok.Builder;

import java.util.List;

/**
 * Generic paginated slice for connector and resource responses.
 */
@Builder(toBuilder = true)
public record PagedSlice<T>(
        List<T> items,
        int page,
        int size,
        long totalElements,
        boolean hasNext
) {
    public PagedSlice {
        items = items != null ? List.copyOf(items) : List.of();
        page = Math.max(0, page);
        size = Math.max(1, size);
        totalElements = Math.max(0L, totalElements);
    }

    public static <T> PagedSlice<T> of(List<T> items, int page, int size, long totalElements) {
        boolean next = ((long) (page + 1) * size) < totalElements;
        return PagedSlice.<T>builder()
                .items(items)
                .page(page)
                .size(size)
                .totalElements(totalElements)
                .hasNext(next)
                .build();
    }
}
