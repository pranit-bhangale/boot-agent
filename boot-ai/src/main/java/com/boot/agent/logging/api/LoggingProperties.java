package com.boot.agent.logging.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Builder;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Validated configuration properties for per-conversation trace logging and analytics publishing.
 */
@Builder
@Validated
@ConfigurationProperties(prefix = "boot.agent.logging")
public record LoggingProperties(
        @DefaultValue("true") boolean enabled,
        @NotBlank @DefaultValue("logs/conversations") String storageDir,
        @DefaultValue("true") boolean includePrompts,
        @DefaultValue("true") boolean includeToolArgs,
        @DefaultValue("true") boolean includeLlmOutput,
        @Min(128) @DefaultValue("16000") int maxPayloadChars,
        @DefaultValue("true") boolean prettyPrint,
        @DefaultValue("true") boolean kafkaEnabled,
        @NotBlank @DefaultValue("boot.agent.conversation.traces") String kafkaTopic
) {
}
