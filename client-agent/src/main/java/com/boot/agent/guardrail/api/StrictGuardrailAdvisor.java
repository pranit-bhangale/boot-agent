package com.boot.agent.guardrail.api;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.core.Ordered;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Spring AI advisor enforcing input and output guardrails.
 * <ul>
 *     <li>{@link Stage#INPUT}: outermost advisor blocking unsafe prompts before memory, tool search, or model calls.</li>
 *     <li>{@link Stage#OUTPUT}: innermost advisor validating model output before memory persistence or delivery,
 *     including buffered validation on streaming responses so partial leaks cannot escape.</li>
 * </ul>
 */
@Slf4j
@RequiredArgsConstructor
public class StrictGuardrailAdvisor implements CallAdvisor, StreamAdvisor, Ordered {

    private final GuardrailService guardrailService;
    private final GuardrailProperties properties;
    private final Stage stage;
    private final int order;

    @Override
    public @NonNull ChatClientResponse adviseCall(@NonNull ChatClientRequest request, @NonNull CallAdvisorChain chain) {
        if (!this.properties.enabled()) {
            return chain.nextCall(request);
        }
        if (this.stage == Stage.INPUT) {
            GuardrailResult input = this.guardrailService.evaluate(extractUserText(request), ValidationPhase.INPUT);
            if (!input.valid()) {
                return block(request, input, ValidationPhase.INPUT);
            }
            return chain.nextCall(request);
        }
        ChatClientResponse response = chain.nextCall(request);
        String responseText = extractResponseText(response);
        if (responseText.isEmpty()) {
            return response;
        }
        GuardrailResult output = this.guardrailService.evaluate(responseText, ValidationPhase.OUTPUT);
        return output.valid() ? response : block(request, output, ValidationPhase.OUTPUT);
    }

    @Override
    public @NonNull Flux<ChatClientResponse> adviseStream(@NonNull ChatClientRequest request, @NonNull StreamAdvisorChain chain) {
        if (!this.properties.enabled()) {
            return chain.nextStream(request);
        }
        if (this.stage == Stage.INPUT) {
            GuardrailResult input = this.guardrailService.evaluate(extractUserText(request), ValidationPhase.INPUT);
            if (!input.valid()) {
                return Flux.just(block(request, input, ValidationPhase.INPUT));
            }
            return chain.nextStream(request);
        }
        return chain.nextStream(request)
                .collectList()
                .flatMapMany(chunks -> {
                    StringBuilder textBuffer = new StringBuilder();
                    List<ChatClientResponse> nonEmpty = new ArrayList<>();
                    for (ChatClientResponse chunk : chunks) {
                        nonEmpty.add(chunk);
                        textBuffer.append(extractResponseText(chunk));
                    }
                    String fullText = textBuffer.toString();
                    if (!fullText.isEmpty()) {
                        GuardrailResult output = this.guardrailService.evaluate(fullText, ValidationPhase.OUTPUT);
                        if (!output.valid()) {
                            return Flux.just(block(request, output, ValidationPhase.OUTPUT));
                        }
                    }
                    return Flux.fromIterable(nonEmpty);
                });
    }

    private ChatClientResponse block(ChatClientRequest request, GuardrailResult result, ValidationPhase phase) {
        String rule = result.violations().isEmpty() ? "UNKNOWN" : result.violations().getFirst().ruleName();
        log.warn("[GUARDRAIL] [{}-BLOCKED] rule={}", phase, rule);
        return ChatClientResponse.builder()
                .chatResponse(ChatResponse.builder()
                        .generations(List.of(new Generation(new AssistantMessage(result.firstViolationMessage()))))
                        .build())
                .context(Map.copyOf(request.context()))
                .build();
    }

    private static String extractUserText(ChatClientRequest request) {
        UserMessage userMessage = request.prompt().getUserMessage();
        return userMessage != null && userMessage.getText() != null ? userMessage.getText() : "";
    }

    private static String extractResponseText(ChatClientResponse response) {
        if (response == null || response.chatResponse() == null) return "";
        StringBuilder sb = new StringBuilder();
        for (Generation generation : response.chatResponse().getResults()) {
            String text = generation.getOutput().getText();
            if (text != null) sb.append(text);
        }
        return sb.toString();
    }

    @Override
    public int getOrder() {
        return this.order;
    }

    @Override
    public @NonNull String getName() {
        return getClass().getSimpleName() + "-" + this.stage;
    }

    public enum Stage {
        INPUT,
        OUTPUT
    }
}
