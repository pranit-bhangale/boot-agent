package com.boot.agent.hitl.internal;

import com.boot.agent.hitl.api.ApprovalDecision;
import com.boot.agent.hitl.api.ApprovalPrompter;
import com.boot.agent.hitl.api.ToolCallApprovalRequest;
import com.boot.agent.hitl.api.WebApprovalService;
import lombok.Builder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Pure-web HITL {@link ApprovalPrompter} backed by an {@link AtomicReference} pending-approval queue.
 * Enabled only when {@code boot.agent.hitl.web-approval-enabled=true}; otherwise non-allowlisted tools
 * fail closed immediately without blocking public requests.
 */
@Component
@ConditionalOnProperty(prefix = "boot.agent.hitl", name = "web-approval-enabled", havingValue = "true")
class WebApprovalPrompter implements ApprovalPrompter, WebApprovalService {

    private static final int MAX_PENDING = 200;

    private final AtomicReference<Map<String, PendingEntry>> pending = new AtomicReference<>(Map.of());

    @Override
    public CompletableFuture<ApprovalDecision> promptAsync(ToolCallApprovalRequest request) {
        CompletableFuture<ApprovalDecision> future = new CompletableFuture<>();
        PendingEntry entry = PendingEntry.builder()
                .request(request)
                .future(future)
                .build();
        this.pending.updateAndGet(current -> {
            LinkedHashMap<String, PendingEntry> next = new LinkedHashMap<>(current.size() + 1);
            next.putAll(current);
            while (next.size() >= MAX_PENDING) {
                var it = next.entrySet().iterator();
                if (it.hasNext()) {
                    PendingEntry evicted = it.next().getValue();
                    evicted.future().complete(ApprovalDecision.deny("Approval queue capacity exceeded (fail-closed)."));
                    it.remove();
                } else {
                    break;
                }
            }
            next.put(request.toolCallId(), entry);
            return Collections.unmodifiableMap(next);
        });
        future.whenComplete((ignoredDecision, ignoredError) -> removePending(request.toolCallId()));
        return future;
    }

    private PendingEntry removePending(String toolCallId) {
        final PendingEntry[] removed = new PendingEntry[1];
        this.pending.updateAndGet(current -> {
            PendingEntry found = current.get(toolCallId);
            if (found == null) return current;
            removed[0] = found;
            LinkedHashMap<String, PendingEntry> next = new LinkedHashMap<>(current);
            next.remove(toolCallId);
            return Collections.unmodifiableMap(next);
        });
        return removed[0];
    }

    @Override
    public List<ToolCallApprovalRequest> listPending() {
        return this.pending.get()
                .values()
                .stream()
                .map(PendingEntry::request)
                .toList();
    }

    @Override
    public boolean submitDecision(String toolCallId, ApprovalDecision decision) {
        PendingEntry entry = removePending(toolCallId);
        if (entry == null) return false;
        entry.future().complete(decision != null ? decision : ApprovalDecision.deny("Empty operator decision."));
        return true;
    }

    @Builder
    private record PendingEntry(ToolCallApprovalRequest request, CompletableFuture<ApprovalDecision> future) {
    }
}
