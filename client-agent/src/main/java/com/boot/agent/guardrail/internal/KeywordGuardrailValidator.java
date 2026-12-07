package com.boot.agent.guardrail.internal;

import com.boot.agent.guardrail.api.GuardrailProperties;
import com.boot.agent.guardrail.api.GuardrailResult;
import com.boot.agent.guardrail.api.GuardrailViolation;
import com.boot.agent.guardrail.api.ValidationPhase;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Whole-word, case-insensitive blocked keyword detector for {@code INPUT} and {@code TOOL_CALL}.
 */
@Component
class KeywordGuardrailValidator implements GuardrailValidator {

    private final GuardrailProperties properties;
    private final List<Pattern> blockedPatterns;

    KeywordGuardrailValidator(GuardrailProperties properties) {
        this.properties = properties;
        this.blockedPatterns = properties.blockedWords().stream()
                .filter(StringUtils::hasText)
                .map(KeywordGuardrailValidator::compilePattern)
                .filter(Objects::nonNull)
                .toList();
    }

    private static Pattern compilePattern(String rawWord) {
        String trimmed = rawWord.trim();
        if (trimmed.isEmpty()) return null;

        String[] tokens = trimmed.split("\\s+");
        StringBuilder sb = new StringBuilder();
        char first = tokens[0].charAt(0);
        if (Character.isLetterOrDigit(first) || first == '_') {
            sb.append("(?<![\\p{L}\\p{N}_])");
        }
        for (int i = 0; i < tokens.length; i++) {
            if (i > 0) sb.append("\\s+");
            sb.append(Pattern.quote(tokens[i]));
        }
        char last = trimmed.charAt(trimmed.length() - 1);
        if (Character.isLetterOrDigit(last) || last == '_') {
            sb.append("(?![\\p{L}\\p{N}_])");
        }
        return Pattern.compile(sb.toString(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    @Override
    public boolean supports(ValidationPhase phase) {
        return (phase == ValidationPhase.INPUT || phase == ValidationPhase.TOOL_CALL)
                && !this.blockedPatterns.isEmpty();
    }

    @Override
    public GuardrailResult validate(String text, ValidationPhase phase) {
        if (!StringUtils.hasText(text) || this.blockedPatterns.isEmpty()) {
            return GuardrailResult.success(text);
        }
        List<GuardrailViolation> violations = new ArrayList<>();
        String fallback = this.properties.violationMessage(phase);
        for (Pattern pattern : this.blockedPatterns) {
            if (pattern.matcher(text).find()) {
                violations.add(new GuardrailViolation(phase, "KEYWORD_BLOCKED", pattern.pattern(), fallback));
                if (this.properties.strictMode()) {
                    return GuardrailResult.failure(violations, fallback);
                }
            }
        }
        return violations.isEmpty()
                ? GuardrailResult.success(text)
                : GuardrailResult.failure(violations, fallback);
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 5;
    }
}
