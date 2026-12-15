package com.boot.agent.logging.api;

import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.core.Ordered;

/**
 * Spring AI advisor contract recording per-round-trip LLM calls, requested tools,
 * and token usage into the active {@code ThreadLocal} conversation trace.
 */
public interface TraceAdvisor extends CallAdvisor, StreamAdvisor, Ordered {
}
