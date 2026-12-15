import { bearerHeaders, fetchJson, parseApiError } from "@/services/httpClient";
import type {
  ApprovalMode,
  McpPromptEntry,
  McpResourceEntry,
  McpServerStatus,
  McpToolEntry,
  PolicyView,
  TokenStatus,
} from "@/types/admin";
import type { ApprovalAction, ToolCallApprovalRequest } from "@/types/chat";

export const adminService = {
  async issueClientToken(
    clientId: string,
    clientSecret: string,
    scope: string
  ): Promise<{ accessToken: string; expiresIn: number }> {
    const body = new URLSearchParams({
      grant_type: "client_credentials",
      client_id: clientId,
      client_secret: clientSecret,
      scope,
    });
    const data = await fetchJson<{ access_token: string; expires_in: number }>("/oauth2/token", {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: body.toString(),
    });
    return {
      accessToken: data.access_token,
      expiresIn: data.expires_in,
    };
  },

  async fetchSnapshot(token: string, conversationId?: string) {
    const query = conversationId?.trim() ? `?conversationId=${encodeURIComponent(conversationId.trim())}` : "";
    const headers = bearerHeaders(token);
    const [authStatus, policy, pending, servers, tools, resources, prompts] = await Promise.all([
      fetchJson<TokenStatus>("/api/v1/admin/auth/status", { headers }),
      fetchJson<PolicyView>(`/api/v1/admin/hitl/policy${query}`, { headers }),
      fetchJson<ToolCallApprovalRequest[]>("/api/v1/admin/hitl/pending", { headers }),
      fetchJson<McpServerStatus[]>("/api/v1/admin/mcp/servers", { headers }),
      fetchJson<McpToolEntry[]>("/api/v1/admin/mcp/tools", { headers }),
      fetchJson<McpResourceEntry[]>("/api/v1/admin/mcp/resources", { headers }),
      fetchJson<McpPromptEntry[]>("/api/v1/admin/mcp/prompts", { headers }),
    ]);
    return { authStatus, policy, pending, servers, tools, resources, prompts };
  },

  async setHitlMode(token: string, mode: ApprovalMode, conversationId?: string): Promise<PolicyView> {
    const params = new URLSearchParams({ mode });
    if (conversationId?.trim()) params.set("conversationId", conversationId.trim());
    return fetchJson<PolicyView>(`/api/v1/admin/hitl/policy/mode?${params.toString()}`, {
      method: "POST",
      headers: bearerHeaders(token),
    });
  },

  async resetAllowlist(token: string, conversationId?: string): Promise<PolicyView> {
    const query = conversationId?.trim() ? `?conversationId=${encodeURIComponent(conversationId.trim())}` : "";
    return fetchJson<PolicyView>(`/api/v1/admin/hitl/policy/reset${query}`, {
      method: "POST",
      headers: bearerHeaders(token),
    });
  },

  async submitDecision(
    token: string,
    toolCallId: string,
    action: ApprovalAction,
    reason?: string
  ): Promise<void> {
    const res = await fetch(`/api/v1/admin/hitl/decisions/${encodeURIComponent(toolCallId)}`, {
      method: "POST",
      headers: bearerHeaders(token, true),
      body: JSON.stringify({ action, reason: reason?.trim() || undefined }),
    });
    if (!res.ok) {
      throw new Error(await parseApiError(res));
    }
  },
};
