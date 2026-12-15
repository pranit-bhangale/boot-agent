package com.boot.agent.guardrail.api;

import jakarta.validation.constraints.Min;
import lombok.Builder;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.util.List;

/**
 * Strongly-typed, validated configuration for 4-phase AI guardrails ({@code INPUT}, {@code TOOL_CALL},
 * {@code TOOL_RESULT}, {@code OUTPUT}). Secure by default.
 */
@Builder
@Validated
@ConfigurationProperties(prefix = "boot.agent.guardrail")
public record GuardrailProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("true") boolean strictMode,
        @Min(1) @DefaultValue("2000") int maxInputLength,
        @Min(1) @DefaultValue("4000") int maxToolArgLength,
        @Min(1) @DefaultValue("32000") int maxToolResultLength,
        @Min(1) @DefaultValue("250") long regexTimeoutMillis,
        List<String> blockedWords,
        List<String> allowedTools,
        List<String> inputPatterns,
        List<String> toolArgPatterns,
        List<String> toolResultPatterns,
        List<String> outputPatterns,
        @DefaultValue("Input security validation failed: Request violates safety policies.") String inputViolationMessage,
        @DefaultValue("Tool security validation failed: Tool arguments or payload violated safety policies.") String toolViolationMessage,
        @DefaultValue("Output security validation failed: Response withheld due to safety policies.") String outputViolationMessage,
        Scope scope
) {
    public GuardrailProperties {
        blockedWords = blockedWords != null ? List.copyOf(blockedWords) : List.of();
        allowedTools = allowedTools != null ? List.copyOf(allowedTools) : List.of();
        inputPatterns = inputPatterns != null ? List.copyOf(inputPatterns) : List.of();
        toolArgPatterns = toolArgPatterns != null ? List.copyOf(toolArgPatterns) : List.of();
        toolResultPatterns = toolResultPatterns != null ? List.copyOf(toolResultPatterns) : List.of();
        outputPatterns = outputPatterns != null ? List.copyOf(outputPatterns) : List.of();
        if (scope == null) scope = Scope.disabled();
    }

    public String violationMessage(ValidationPhase phase) {
        return switch (phase) {
            case INPUT -> this.inputViolationMessage;
            case TOOL_CALL, TOOL_RESULT -> this.toolViolationMessage;
            case OUTPUT -> this.outputViolationMessage;
        };
    }

    @Builder
    public record Scope(
            @DefaultValue("false") boolean enabled,
            @DefaultValue("false") boolean requireTopicKeyword,
            @Min(1) @DefaultValue("6") int followUpMaxWords,
            List<String> allowedTopics,
            List<String> smalltalkPatterns,
            List<String> offTopicPatterns,
            @DefaultValue("Request is outside the configured agent scope.") String message
    ) {
        public Scope {
            allowedTopics = allowedTopics != null ? List.copyOf(allowedTopics) : List.of();
            smalltalkPatterns = smalltalkPatterns != null ? List.copyOf(smalltalkPatterns) : List.of();
            offTopicPatterns = offTopicPatterns != null ? List.copyOf(offTopicPatterns) : List.of();
        }

        public static Scope disabled() {
            return Scope.builder()
                    .enabled(false)
                    .requireTopicKeyword(false)
                    .followUpMaxWords(6)
                    .message("Request is outside the configured agent scope.")
                    .build();
        }
    }
}
