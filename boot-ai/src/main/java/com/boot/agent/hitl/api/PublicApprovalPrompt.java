package com.boot.agent.hitl.api;

import lombok.Builder;

import java.time.Instant;

/**
 * UI-safe approval prompt view omitting internal risk tiers, sources, scopes, and raw tool arguments.
 */
@Builder
public record PublicApprovalPrompt(
        String toolCallId,
        String conversationId,
        String toolName,
        String promptMessage,
        Instant createdAt,
        Instant expiresAt
) {
    public static PublicApprovalPrompt from(ToolCallApprovalRequest request) {
        return PublicApprovalPrompt.builder()
                .toolCallId(request.toolCallId())
                .conversationId(request.conversationId())
                .toolName(request.toolName())
                .promptMessage(request.promptMessage())
                .createdAt(request.createdAt())
                .expiresAt(request.expiresAt())
                .build();
    }
}
