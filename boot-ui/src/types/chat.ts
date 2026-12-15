export type ApprovalAction = "ALLOW_ONCE" | "ALLOW_SESSION" | "DENY" | "ABORT";

export interface ToolCallApprovalRequest {
  toolCallId: string;
  conversationId: string;
  toolName: string;
  argumentsJson?: string;
  promptMessage?: string;
  createdAt?: string;
  expiresAt?: string;
}

export interface ApprovalResolvedEvent {
  conversationId: string;
  toolCallId: string;
  toolName: string;
  approved: boolean;
  timedOut: boolean;
  aborted: boolean;
  reason?: string;
}

export interface ToolExecutionSummary {
  toolCallId: string;
  toolName: string;
  approved: boolean;
  decisionNote: string;
}

export interface AgentTurnResult {
  conversationId: string;
  content: string;
  blockedByGuardrail: boolean;
  abortedByHuman: boolean;
  toolExecutions: ToolExecutionSummary[];
  durationMs: number;
}

export interface ToolEventPayload {
  id: string;
  name: string;
  phase: "STARTED" | "COMPLETED";
}

export interface ChatMessage {
  id: string;
  role: "user" | "assistant";
  content: string;
  status?: "ok" | "blocked" | "aborted" | "error" | "streaming";
  tools?: ToolEventPayload[];
  durationMs?: number;
  createdAt: string;
}
