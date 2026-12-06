package com.boot.agent.guardrail.internal;

import com.boot.agent.guardrail.api.GuardrailProperties;
import com.boot.agent.guardrail.api.GuardrailResult;
import com.boot.agent.guardrail.api.GuardrailViolation;
import com.boot.agent.guardrail.api.ValidationPhase;
import org.jspecify.annotations.NonNull;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Time-budgeted regex validator across {@code INPUT}, {@code TOOL_CALL}, {@code TOOL_RESULT},
 * and {@code OUTPUT}. Fails closed if a regex exceeds its time budget.
 */
@Component
class RegexPatternGuardrailValidator implements GuardrailValidator {

    private final GuardrailProperties properties;
    private final List<Pattern> inputPatterns;
    private final List<Pattern> toolArgPatterns;
    private final List<Pattern> toolResultPatterns;
    private final List<Pattern> outputPatterns;

    RegexPatternGuardrailValidator(GuardrailProperties properties) {
        this.properties = properties;
        this.inputPatterns = compileAll(properties.inputPatterns());
        this.toolArgPatterns = compileAll(properties.toolArgPatterns());
        this.toolResultPatterns = compileAll(properties.toolResultPatterns());
        this.outputPatterns = compileAll(properties.outputPatterns());
    }

    private static List<Pattern> compileAll(List<String> raw) {
        return raw == null ? List.of() : raw.stream()
                .filter(StringUtils::hasText)
                .map(p -> Pattern.compile(p, Pattern.CASE_INSENSITIVE | Pattern.DOTALL | Pattern.UNICODE_CASE))
                .toList();
    }

    @Override
    public boolean supports(ValidationPhase phase) {
        return !patternsFor(phase).isEmpty();
    }

    @Override
    public GuardrailResult validate(String text, ValidationPhase phase) {
        if (!StringUtils.hasText(text)) return GuardrailResult.success(text);
        List<Pattern> patterns = patternsFor(phase);
        if (patterns.isEmpty()) return GuardrailResult.success(text);

        List<GuardrailViolation> violations = new ArrayList<>();
        String fallback = this.properties.violationMessage(phase);
        long budgetNanos = TimeUnit.MILLISECONDS.toNanos(this.properties.regexTimeoutMillis());

        for (Pattern pattern : patterns) {
            boolean found;
            try {
                found = pattern.matcher(new DeadlineCharSequence(text, System.nanoTime() + budgetNanos)).find();
            } catch (RegexTimeoutException ex) {
                violations.add(new GuardrailViolation(phase, "REGEX_TIMEOUT", pattern.pattern(), fallback));
                return GuardrailResult.failure(violations, fallback);
            }
            if (found) {
                violations.add(new GuardrailViolation(phase, "REGEX_PATTERN_MATCH", pattern.pattern(), fallback));
                if (this.properties.strictMode()) {
                    return GuardrailResult.failure(violations, fallback);
                }
            }
        }
        return violations.isEmpty()
                ? GuardrailResult.success(text)
                : GuardrailResult.failure(violations, fallback);
    }

    private List<Pattern> patternsFor(ValidationPhase phase) {
        return switch (phase) {
            case INPUT -> this.inputPatterns;
            case TOOL_CALL -> this.toolArgPatterns;
            case TOOL_RESULT -> this.toolResultPatterns;
            case OUTPUT -> this.outputPatterns;
        };
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }

    private static final class RegexTimeoutException extends RuntimeException {
        RegexTimeoutException() {
            super("regex time budget exceeded", null, false, false);
        }
    }

    private static final class DeadlineCharSequence implements CharSequence {
        private final CharSequence delegate;
        private final long deadlineNanos;
        private int reads;

        DeadlineCharSequence(CharSequence delegate, long deadlineNanos) {
            this.delegate = delegate;
            this.deadlineNanos = deadlineNanos;
        }

        @Override
        public char charAt(int index) {
            if ((++reads & 0x3FF) == 0 && System.nanoTime() > deadlineNanos) {
                throw new RegexTimeoutException();
            }
            return delegate.charAt(index);
        }

        @Override
        public int length() {
            return delegate.length();
        }

        @Override
        public @NonNull CharSequence subSequence(int start, int end) {
            return new DeadlineCharSequence(delegate.subSequence(start, end), deadlineNanos);
        }

        @Override
        public @NonNull String toString() {
            return delegate.toString();
        }
    }
}
