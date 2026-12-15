package com.boot.agent.guardrail.internal;

import com.boot.agent.guardrail.api.GuardrailBlockedEvent;
import com.boot.agent.guardrail.api.GuardrailProperties;
import com.boot.agent.guardrail.api.GuardrailResult;
import com.boot.agent.guardrail.api.GuardrailService;
import com.boot.agent.guardrail.api.GuardrailViolation;
import com.boot.agent.guardrail.api.GuardrailViolationException;
import com.boot.agent.guardrail.api.ToolAllowlistProvider;
import com.boot.agent.guardrail.api.ValidationPhase;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Fail-closed composite {@link GuardrailService} executing ordered {@link GuardrailValidator}s.
 * In non-strict diagnostic mode, eligible validators run concurrently on Java 25 virtual threads.
 */
@Slf4j
@Service
class GuardrailServiceImpl implements GuardrailService {

    private final GuardrailProperties properties;
    private final List<GuardrailValidator> validators;
    private final ObjectProvider<List<ToolAllowlistProvider>> allowlistProviders;
    private final ApplicationEventPublisher events;
    private final ExecutorService virtualExecutor = Executors.newVirtualThreadPerTaskExecutor();

    GuardrailServiceImpl(
            GuardrailProperties properties,
            List<GuardrailValidator> validators,
            ObjectProvider<List<ToolAllowlistProvider>> allowlistProviders,
            ApplicationEventPublisher events
    ) {
        this.properties = properties;
        this.validators = new ArrayList<>(validators);
        AnnotationAwareOrderComparator.sort(this.validators);
        this.allowlistProviders = allowlistProviders;
        this.events = events;
    }

    @Override
    public GuardrailResult evaluate(String text, ValidationPhase phase) {
        if (!this.properties.enabled()) return GuardrailResult.success(text);
        String normalized = (phase == ValidationPhase.TOOL_CALL || phase == ValidationPhase.TOOL_RESULT)
                ? ToolArgumentNormalizer.normalize(text) : TextNormalizer.normalize(text);
        List<GuardrailValidator> applicable = this.validators.stream()
                .filter(v -> v.supports(phase))
                .toList();
        if (applicable.isEmpty()) return GuardrailResult.success(text);
        if (this.properties.strictMode()) return evaluateSequential(applicable, normalized, text, phase);
        return evaluateParallel(applicable, normalized, text, phase);
    }

    private GuardrailResult evaluateSequential(List<GuardrailValidator> applicable, String normalized, String original, ValidationPhase phase) {
        for (GuardrailValidator validator : applicable) {
            GuardrailResult result = runValidator(validator, normalized, phase);
            if (!result.valid()) {
                publishViolation(phase, result.violations().getFirst());
                return result;
            }
        }
        return GuardrailResult.success(original);
    }

    private GuardrailResult evaluateParallel(List<GuardrailValidator> applicable, String normalized, String original, ValidationPhase phase) {
        List<CompletableFuture<GuardrailResult>> futures = applicable.stream()
                .map(v -> CompletableFuture.supplyAsync(() -> runValidator(v, normalized, phase), this.virtualExecutor))
                .toList();
        List<GuardrailViolation> aggregated = new ArrayList<>();
        for (CompletableFuture<GuardrailResult> future : futures) {
            GuardrailResult result = future.join();
            if (!result.valid()) aggregated.addAll(result.violations());
        }
        if (!aggregated.isEmpty()) {
            publishViolation(phase, aggregated.getFirst());
            return GuardrailResult.failure(aggregated, this.properties.violationMessage(phase));
        }
        return GuardrailResult.success(original);
    }

    private GuardrailResult runValidator(GuardrailValidator validator, String text, ValidationPhase phase) {
        try {
            return validator.validate(text, phase);
        } catch (RuntimeException | StackOverflowError ex) {
            log.error("[GUARDRAIL] [VALIDATOR-ERROR] phase={}, validator={}, error={}",
                    phase, validator.getClass().getSimpleName(), ex.getClass().getSimpleName());
            String msg = this.properties.violationMessage(phase);
            return GuardrailResult.failure(
                    List.of(new GuardrailViolation(phase, "VALIDATOR_ERROR", validator.getClass().getSimpleName(), msg)),
                    msg
            );
        }
    }

    private void publishViolation(ValidationPhase phase, GuardrailViolation first) {
        log.warn("[GUARDRAIL] [BLOCKED] phase={}, rule={}", phase, first.ruleName());
        this.events.publishEvent(GuardrailBlockedEvent.of(phase, first.ruleName(), first.matchedTarget()));
    }

    @Override
    public void validateInput(String prompt) {
        enforce(prompt, ValidationPhase.INPUT);
    }

    @PreDestroy
    void shutdown() {
        this.virtualExecutor.close();
    }

    @Override
    public void validateToolCall(String toolName, String argumentsJson) {
        if (this.properties.enabled() && !this.properties.allowedTools().isEmpty()) {
            String normalizedName = toolName != null ? toolName.trim() : "";
            boolean staticallyAllowed = this.properties.allowedTools().contains(normalizedName);
            boolean dynamicallyAllowed = !staticallyAllowed && this.allowlistProviders
                    .getIfAvailable(List::of)
                    .stream()
                    .anyMatch(provider -> provider.isToolAllowed(normalizedName));
            if (!staticallyAllowed && !dynamicallyAllowed) {
                String msg = this.properties.violationMessage(ValidationPhase.TOOL_CALL);
                GuardrailViolation violation = new GuardrailViolation(
                        ValidationPhase.TOOL_CALL, "TOOL_NOT_ALLOWLISTED", normalizedName, msg);
                publishViolation(ValidationPhase.TOOL_CALL, violation);
                throw new GuardrailViolationException(ValidationPhase.TOOL_CALL, List.of(violation), msg);
            }
        }
        enforce("%s %s".formatted(toolName, argumentsJson != null ? argumentsJson : ""), ValidationPhase.TOOL_CALL);
    }

    private void enforce(String text, ValidationPhase phase) {
        GuardrailResult result = evaluate(text, phase);
        if (!result.valid()) {
            throw new GuardrailViolationException(phase, result.violations(), result.firstViolationMessage());
        }
    }
}
