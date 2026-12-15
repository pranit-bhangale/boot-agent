import { fetchJson, parseApiError } from "@/services/httpClient";
import type {
  AgentTurnResult,
  ApprovalAction,
  ApprovalResolvedEvent,
  ToolCallApprovalRequest,
  ToolEventPayload,
} from "@/types/chat";

export interface ChatStreamCallbacks {
  onSession?: (conversationId: string) => void;
  onToken?: (token: string) => void;
  onTool?: (tool: ToolEventPayload) => void;
  onApprovalRequired?: (req: ToolCallApprovalRequest) => void;
  onApprovalResolved?: (resolved: ApprovalResolvedEvent) => void;
  onAborted?: (message: string) => void;
  onError?: (message: string) => void;
  onDone?: () => void;
}

export const chatService = {
  async createSession(): Promise<string> {
    const data = await fetchJson<{ conversationId: string }>("/api/v1/chat/session", { method: "POST" });
    return data.conversationId;
  },

  async deleteSession(conversationId: string): Promise<void> {
    await fetch(`/api/v1/chat/session/${encodeURIComponent(conversationId)}`, { method: "DELETE" });
  },

  async sendRest(message: string, conversationId: string | null): Promise<AgentTurnResult> {
    return fetchJson<AgentTurnResult>("/api/v1/chat", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ message, conversationId }),
    });
  },

  async sendStream(
    message: string,
    conversationId: string | null,
    callbacks: ChatStreamCallbacks,
    signal?: AbortSignal
  ): Promise<void> {
    const res = await fetch("/api/v1/chat/stream", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Accept: "text/event-stream",
      },
      body: JSON.stringify({ message, conversationId }),
      signal,
    });
    if (!res.ok || !res.body) {
      throw new Error(await parseApiError(res));
    }

    const reader = res.body.getReader();
    const decoder = new TextDecoder();
    let buffer = "";

    const dispatchEvent = (rawBlock: string) => {
      const lines = rawBlock.split(/\r?\n/);
      let eventName = "message";
      const dataLines: string[] = [];
      for (const line of lines) {
        if (line.startsWith("event:")) {
          eventName = line.slice(6).trim();
        } else if (line.startsWith("data:")) {
          dataLines.push(line.slice(5).trimStart());
        }
      }
      const data = dataLines.join("\n");
      if (eventName === "session") {
        callbacks.onSession?.(data.trim());
      } else if (eventName === "token") {
        try {
          callbacks.onToken?.(JSON.parse(data) as string);
        } catch {
          callbacks.onToken?.(data);
        }
      } else if (eventName === "tool") {
        try {
          callbacks.onTool?.(JSON.parse(data) as ToolEventPayload);
        } catch {
          // ignore malformed tool event
        }
      } else if (eventName === "approval_required") {
        try {
          callbacks.onApprovalRequired?.(JSON.parse(data) as ToolCallApprovalRequest);
        } catch {
          // ignore malformed approval event
        }
      } else if (eventName === "approval_resolved") {
        try {
          callbacks.onApprovalResolved?.(JSON.parse(data) as ApprovalResolvedEvent);
        } catch {
          // ignore malformed approval_resolved event
        }
      } else if (eventName === "aborted") {
        try {
          const parsed = JSON.parse(data) as { message?: string };
          callbacks.onAborted?.(parsed.message || "Turn aborted by human operator.");
        } catch {
          callbacks.onAborted?.(data || "Turn aborted by human operator.");
        }
      } else if (eventName === "error") {
        callbacks.onError?.(data);
      } else if (eventName === "done") {
        callbacks.onDone?.();
      }
    };

    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, { stream: true });
      let boundary = buffer.indexOf("\n\n");
      while (boundary !== -1) {
        const block = buffer.slice(0, boundary);
        buffer = buffer.slice(boundary + 2);
        if (block.trim()) dispatchEvent(block);
        boundary = buffer.indexOf("\n\n");
      }
    }
    if (buffer.trim()) {
      dispatchEvent(buffer);
    }
  },

  async listApprovals(conversationId: string): Promise<ToolCallApprovalRequest[]> {
    return fetchJson<ToolCallApprovalRequest[]>(
      `/api/v1/chat/session/${encodeURIComponent(conversationId)}/approvals`
    );
  },

  async submitApproval(
    conversationId: string,
    toolCallId: string,
    action: ApprovalAction,
    reason?: string
  ): Promise<void> {
    const res = await fetch(
      `/api/v1/chat/session/${encodeURIComponent(conversationId)}/approvals/${encodeURIComponent(toolCallId)}`,
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action, reason: reason?.trim() || undefined }),
      }
    );
    if (!res.ok) {
      throw new Error(await parseApiError(res));
    }
  },
};
