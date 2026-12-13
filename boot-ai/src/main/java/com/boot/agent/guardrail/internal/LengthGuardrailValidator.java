package com.boot.agent.guardrail.internal;

import com.boot.agent.guardrail.api.GuardrailProperties;
import com.boot.agent.guardrail.api.GuardrailResult;
import com.boot.agent.guardrail.api.GuardrailViolation;
import com.boot.agent.guardrail.api.ValidationPhase;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Rejects oversized user prompts and tool argument payloads before regex evaluation.
 */
@Component
class LengthGuardrailValidator implements GuardrailValidator {

    private final GuardrailProperties properties;

    LengthGuardrailValidator(GuardrailProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean supports(ValidationPhase phase) {
        return phase == ValidationPhase.INPUT
                || phase == ValidationPhase.TOOL_CALL
                || phase == ValidationPhase.TOOL_RESULT;
    }

    @Override
    public GuardrailResult validate(String text, ValidationPhase phase) {
        int limit = switch (phase) {
            case INPUT -> this.properties.maxInputLength();
            case TOOL_CALL -> this.properties.maxToolArgLength();
            case TOOL_RESULT -> this.properties.maxToolResultLength();
            case OUTPUT -> Integer.MAX_VALUE;
        };
        if (text == null || text.length() <= limit) return GuardrailResult.success(text);
        String msg = this.properties.violationMessage(phase);
        return GuardrailResult.failure(
                List.of(new GuardrailViolation(phase, "PAYLOAD_TOO_LONG", "max=%d".formatted(limit), msg)),
                msg
        );
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
