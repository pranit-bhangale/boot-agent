package com.boot.mcp.prompt.api;

import lombok.Builder;

import java.time.Instant;

/**
 * Modulith domain event published whenever an MCP prompt template is rendered.
 */
@Builder
public record PromptRenderEvent(
        String promptName,
        String callerSubject,
        Instant timestamp
) {
    public PromptRenderEvent {
        if (timestamp == null) {
            timestamp = Instant.now();
        }
    }

    public static PromptRenderEvent of(String promptName, String callerSubject) {
        return PromptRenderEvent.builder()
                .promptName(promptName)
                .callerSubject(callerSubject)
                .timestamp(Instant.now())
                .build();
    }
}
