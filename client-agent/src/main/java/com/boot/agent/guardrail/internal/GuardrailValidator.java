package com.boot.agent.guardrail.internal;

import com.boot.agent.guardrail.api.GuardrailResult;
import com.boot.agent.guardrail.api.ValidationPhase;
import org.springframework.core.Ordered;

/**
 * Internal strategy interface for guardrail validators.
 */
interface GuardrailValidator extends Ordered {

    boolean supports(ValidationPhase phase);

    GuardrailResult validate(String text, ValidationPhase phase);

    @Override
    default int getOrder() {
        return 0;
    }
}
