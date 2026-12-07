package com.boot.agent.guardrail.api;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.util.List;

/**
 * Strongly-typed, validated configuration for 4-phase AI guardrails ({@code INPUT}, {@code TOOL_CALL},
 * {@code TOOL_RESULT}, {@code OUTPUT}). Secure by default.
 */
@Validated
@ConfigurationProperties(prefix = "boot.agent.guardrail")
public record GuardrailProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("true") boolean strictMode,
        @Min(1) @DefaultValue("2000") int maxInputLength,
        @Min(1) @DefaultValue("4000") int maxToolArgLength,
        @Min(1) @DefaultValue("250") long regexTimeoutMillis,
        List<String> blockedWords,
        List<String> inputPatterns,
        List<String> toolArgPatterns,
        List<String> toolResultPatterns,
        List<String> outputPatterns,
        String inputViolationMessage,
        String toolViolationMessage,
        String outputViolationMessage,
        Scope scope
) {
    public GuardrailProperties {
        if (maxInputLength <= 0) maxInputLength = 2000;
        if (maxToolArgLength <= 0) maxToolArgLength = 4000;
        if (regexTimeoutMillis <= 0) regexTimeoutMillis = 250;
        blockedWords = blockedWords != null ? List.copyOf(blockedWords) : List.of();
        inputPatterns = inputPatterns != null ? List.copyOf(inputPatterns) : List.of();
        toolArgPatterns = toolArgPatterns != null ? List.copyOf(toolArgPatterns) : List.of();
        toolResultPatterns = toolResultPatterns != null ? List.copyOf(toolResultPatterns) : List.of();
        outputPatterns = outputPatterns != null ? List.copyOf(outputPatterns) : List.of();
        if (inputViolationMessage == null || inputViolationMessage.isBlank()) {
            inputViolationMessage = "Input security validation failed: Request violates safety policies.";
        }
        if (toolViolationMessage == null || toolViolationMessage.isBlank()) {
            toolViolationMessage = "Tool security validation failed: Tool arguments or payload violated safety policies.";
        }
        if (outputViolationMessage == null || outputViolationMessage.isBlank()) {
            outputViolationMessage = "Output security validation failed: Response withheld due to safety policies.";
        }
        if (scope == null) scope = Scope.disabled();
    }

    public String violationMessage(ValidationPhase phase) {
        return switch (phase) {
            case INPUT -> this.inputViolationMessage;
            case TOOL_CALL, TOOL_RESULT -> this.toolViolationMessage;
            case OUTPUT -> this.outputViolationMessage;
        };
    }

    public record Scope(
            boolean enabled,
            boolean requireTopicKeyword,
            int followUpMaxWords,
            List<String> allowedTopics,
            List<String> smalltalkPatterns,
            List<String> offTopicPatterns,
            String message
    ) {
        public Scope {
            if (followUpMaxWords <= 0) followUpMaxWords = 6;
            allowedTopics = allowedTopics != null ? List.copyOf(allowedTopics) : List.of();
            smalltalkPatterns = smalltalkPatterns != null ? List.copyOf(smalltalkPatterns) : List.of();
            offTopicPatterns = offTopicPatterns != null ? List.copyOf(offTopicPatterns) : List.of();
            if (message == null || message.isBlank()) {
                message = "Request is outside the configured agent scope.";
            }
        }

        public static Scope disabled() {
            return new Scope(false, false, 6, List.of(), List.of(), List.of(), null);
        }
    }
}
