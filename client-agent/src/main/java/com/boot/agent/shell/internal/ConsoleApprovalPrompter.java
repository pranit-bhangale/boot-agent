package com.boot.agent.shell.internal;

import com.boot.agent.hitl.api.ApprovalDecision;
import com.boot.agent.hitl.api.ApprovalPrompter;
import com.boot.agent.hitl.api.ToolCallApprovalRequest;
import com.boot.agent.shared.api.AgentJsonSupport;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.shell.core.InputReader;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Interactive Spring Shell 4.0 terminal prompter for Human-in-the-Loop tool call confirmation.
 * Uses a {@link ReentrantLock} to serialize terminal prompts if multiple tool calls occur in one turn.
 */
@Component
class ConsoleApprovalPrompter implements ApprovalPrompter {

    private final ObjectProvider<InputReader> inputReaderProvider;
    private final ReentrantLock terminalLock = new ReentrantLock();
    private final ExecutorService virtualExecutor = Executors.newVirtualThreadPerTaskExecutor();

    ConsoleApprovalPrompter(ObjectProvider<InputReader> inputReaderProvider) {
        this.inputReaderProvider = inputReaderProvider;
    }

    @Override
    public CompletableFuture<ApprovalDecision> promptAsync(ToolCallApprovalRequest request) {
        return CompletableFuture.supplyAsync(() -> promptBlocking(request), this.virtualExecutor);
    }

    private ApprovalDecision promptBlocking(ToolCallApprovalRequest request) {
        this.terminalLock.lock();
        try {
            IO.println();
            IO.println("+------------------------------------------------------------------+");
            IO.println("| HUMAN APPROVAL REQUIRED BEFORE TOOL EXECUTION                    |");
            IO.println("+------------------------------------------------------------------+");
            IO.println("  Source   : " + request.source());
            IO.println("  Tool     : " + request.toolName());
            IO.println("  Call ID  : " + request.toolCallId());
            IO.println("  Risk     : " + request.riskTier());
            IO.println("  Args     : " + AgentJsonSupport.toPrettyJson(request.argumentsJson()));
            IO.println("--------------------------------------------------------------------");

            String choice = readLine();
            if (choice == null) {
                return ApprovalDecision.deny("No interactive console input available (fail-closed).");
            }
            return switch (choice.trim().toLowerCase(Locale.ROOT)) {
                case "y", "yes" -> ApprovalDecision.allowOnce();
                case "a", "always" -> ApprovalDecision.allowSession();
                case "q", "quit", "abort" -> ApprovalDecision.abort("Operator chose to abort turn.");
                default -> ApprovalDecision.deny("Denied by operator in shell.");
            };
        } finally {
            this.terminalLock.unlock();
        }
    }

    private String readLine() {
        InputReader reader = this.inputReaderProvider.getIfAvailable();
        if (reader != null) {
            try {
                return reader.readInput("Approve tool execution? [y]es / [n]o / [a]lways (session) / [q]uit turn: ");
            } catch (Exception ignored) {
                // Fall back to standard stdin if InputReader is unavailable (e.g. non-interactive IDE pipe)
            }
        }
        try {
            System.out.print("Approve tool execution? [y]es / [n]o / [a]lways (session) / [q]uit turn: ");
            System.out.flush();
            BufferedReader br = new BufferedReader(new InputStreamReader(System.in));
            return br.readLine();
        } catch (Exception ex) {
            return null;
        }
    }
}
