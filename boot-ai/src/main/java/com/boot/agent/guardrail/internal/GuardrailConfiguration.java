package com.boot.agent.guardrail.internal;

import com.boot.agent.guardrail.api.GuardrailProperties;
import com.boot.agent.guardrail.api.GuardrailService;
import com.boot.agent.guardrail.api.StrictGuardrailAdvisor;
import com.boot.agent.guardrail.api.StrictGuardrailAdvisor.Stage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * Registers input and output {@link StrictGuardrailAdvisor} beans and logs startup verification.
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(GuardrailProperties.class)
class GuardrailConfiguration {

    @Bean("inputGuardrailAdvisor")
    StrictGuardrailAdvisor inputGuardrailAdvisor(GuardrailService service, GuardrailProperties properties) {
        return new StrictGuardrailAdvisor(service, properties, Stage.INPUT, Ordered.HIGHEST_PRECEDENCE);
    }

    @Bean("outputGuardrailAdvisor")
    StrictGuardrailAdvisor outputGuardrailAdvisor(GuardrailService service, GuardrailProperties properties) {
        return new StrictGuardrailAdvisor(service, properties, Stage.OUTPUT, Ordered.LOWEST_PRECEDENCE - 100);
    }

    @Bean
    InitializingBean guardrailSelfCheck(GuardrailProperties p) {
        return () -> {
            if (!p.enabled()) {
                log.warn("[GUARDRAIL] [DISABLED] Guardrails are OFF (boot.agent.guardrail.enabled=false).");
                return;
            }
            log.info("[GUARDRAIL] [READY] strict={}, maxInput={}, maxToolArg={}, keywords={}, inputRules={}, toolArgRules={}, toolResultRules={}, outputRules={}",
                    p.strictMode(), p.maxInputLength(), p.maxToolArgLength(),
                    p.blockedWords().size(), p.inputPatterns().size(),
                    p.toolArgPatterns().size(), p.toolResultPatterns().size(), p.outputPatterns().size());
        };
    }
}
