export type ApprovalAction = "ALLOW_ONCE" | "ALLOW_SESSION" | "DENY" | "ABORT";
export type ApprovalMode = "STRICT" | "RISK_BASED";

export interface ToolCallApprovalRequest {
  toolCallId: string;
  conversationId: string;
  toolName: string;
  argumentsJson: string;
  riskTier: string;
  source: string;
  createdAt?: string;
  expiresAt?: string;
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

export interface PolicyView {
  mode: ApprovalMode;
  sessionAllowlist: string[];
}

export interface TokenStatus {
  registrationId: string;
  active: boolean;
  principalName: string;
  scopes: string[];
  expiresAt?: string;
  detail: string;
}

export interface McpServerStatus {
  name: string;
  version: string;
  reachable: boolean;
  detail: string;
}

export interface McpToolEntry {
  server: string;
  name: string;
  description: string;
}

export interface McpResourceEntry {
  server: string;
  uri: string;
  name: string;
  mimeType: string;
  description: string;
}

export interface McpPromptEntry {
  server: string;
  name: string;
  description: string;
  arguments: string[];
}

export interface AnalyticsSummary {
  totalTurns: number;
  completedTurns: number;
  blockedTurns: number;
  abortedTurns: number;
  errorTurns: number;
  totalTokens: number;
  avgDurationMs: number;
}

export interface ConversationLogEntry {
  traceId: string;
  conversationId: string;
  turnSequence: number;
  channel: string;
  finalStatus: string;
  hitlMode: string;
  blockedByGuardrail: boolean;
  abortedByHuman: boolean;
  totalTokens: number;
  durationMs: number;
  startedAt: string;
  promptPreview?: string;
  responsePreview?: string;
}

export interface LogsQueryResponse {
  items: ConversationLogEntry[];
  totalElements: number;
}

export interface TraceSpanView {
  spanId: string;
  parentSpanId?: string;
  spanType: string;
  name: string;
  status: string;
  durationMs: number;
  attributes?: Record<string, unknown>;
}

export interface ConversationTraceView {
  traceId: string;
  conversationId: string;
  turnSequence: number;
  finalStatus: string;
  totalTokens: number;
  durationMs: number;
  spans: TraceSpanView[];
}

export interface ServiceHealth {
  id: "boot-auth" | "boot-mcp" | "boot-ai" | "boot-analytics";
  label: string;
  port: string;
  status: "UP" | "DOWN" | "CHECKING";
}

async function parseError(res: Response): Promise<string> {
  try {
    const body = (await res.json()) as { detail?: string; message?: string; error_description?: string; error?: string };
    return body.detail || body.error_description || body.message || body.error || `HTTP ${res.status}`;
  } catch {
    return `HTTP ${res.status}`;
  }
}

export async function checkServiceHealth(id: ServiceHealth["id"]): Promise<"UP" | "DOWN"> {
  try {
    const res = await fetch(`/health/${id}`, { method: "GET" });
    if (!res.ok) return "DOWN";
    const data = (await res.json()) as { status?: string };
    return data.status === "UP" ? "UP" : "DOWN";
  } catch {
    return "DOWN";
  }
}

export async function createChatSession(): Promise<string> {
  const res = await fetch("/api/v1/chat/session", { method: "POST" });
  if (!res.ok) throw new Error(await parseError(res));
  const data = (await res.json()) as { conversationId: string };
  return data.conversationId;
}

export async function deleteChatSession(conversationId: string): Promise<void> {
  await fetch(`/api/v1/chat/session/${encodeURIComponent(conversationId)}`, { method: "DELETE" });
}

export async function sendChatRest(message: string, conversationId: string | null): Promise<AgentTurnResult> {
  const res = await fetch("/api/v1/chat", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ message, conversationId }),
  });
  if (!res.ok) throw new Error(await parseError(res));
  return (await res.json()) as AgentTurnResult;
}

export interface StreamCallbacks {
  onSession?: (conversationId: string) => void;
  onToken?: (token: string) => void;
  onTool?: (tool: ToolEventPayload) => void;
  onApprovalRequired?: (req: ToolCallApprovalRequest) => void;
  onAborted?: (message: string) => void;
  onError?: (message: string) => void;
  onDone?: () => void;
}

export async function sendChatStream(
  message: string,
  conversationId: string | null,
  callbacks: StreamCallbacks,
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
    throw new Error(await parseError(res));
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
}

export async function listSessionApprovals(conversationId: string): Promise<ToolCallApprovalRequest[]> {
  const res = await fetch(`/api/v1/chat/session/${encodeURIComponent(conversationId)}/approvals`);
  if (!res.ok) throw new Error(await parseError(res));
  return (await res.json()) as ToolCallApprovalRequest[];
}

export async function submitSessionApproval(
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
  if (!res.ok) throw new Error(await parseError(res));
}

export async function issueClientToken(
  clientId: string,
  clientSecret: string,
  scope: string
): Promise<{ accessToken: string; expiresIn: number; scope: string }> {
  const body = new URLSearchParams({
    grant_type: "client_credentials",
    client_id: clientId,
    client_secret: clientSecret,
    scope,
  });
  const res = await fetch("/oauth2/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: body.toString(),
  });
  if (!res.ok) throw new Error(await parseError(res));
  const data = (await res.json()) as { access_token: string; expires_in: number; scope: string };
  return {
    accessToken: data.access_token,
    expiresIn: data.expires_in,
    scope: data.scope,
  };
}

function bearerHeaders(token: string, json = false): HeadersInit {
  return {
    Authorization: `Bearer ${token}`,
    ...(json ? { "Content-Type": "application/json" } : {}),
  };
}

export async function fetchAdminSnapshot(token: string, conversationId?: string) {
  const query = conversationId?.trim() ? `?conversationId=${encodeURIComponent(conversationId.trim())}` : "";
  const [authStatus, policy, pending, servers, tools, resources, prompts] = await Promise.all([
    fetch("/api/v1/admin/auth/status", { headers: bearerHeaders(token) }).then(async (r) => {
      if (!r.ok) throw new Error(await parseError(r));
      return (await r.json()) as TokenStatus;
    }),
    fetch(`/api/v1/admin/hitl/policy${query}`, { headers: bearerHeaders(token) }).then(async (r) => {
      if (!r.ok) throw new Error(await parseError(r));
      return (await r.json()) as PolicyView;
    }),
    fetch("/api/v1/admin/hitl/pending", { headers: bearerHeaders(token) }).then(async (r) => {
      if (!r.ok) throw new Error(await parseError(r));
      return (await r.json()) as ToolCallApprovalRequest[];
    }),
    fetch("/api/v1/admin/mcp/servers", { headers: bearerHeaders(token) }).then(async (r) => {
      if (!r.ok) throw new Error(await parseError(r));
      return (await r.json()) as McpServerStatus[];
    }),
    fetch("/api/v1/admin/mcp/tools", { headers: bearerHeaders(token) }).then(async (r) => {
      if (!r.ok) throw new Error(await parseError(r));
      return (await r.json()) as McpToolEntry[];
    }),
    fetch("/api/v1/admin/mcp/resources", { headers: bearerHeaders(token) }).then(async (r) => {
      if (!r.ok) throw new Error(await parseError(r));
      return (await r.json()) as McpResourceEntry[];
    }),
    fetch("/api/v1/admin/mcp/prompts", { headers: bearerHeaders(token) }).then(async (r) => {
      if (!r.ok) throw new Error(await parseError(r));
      return (await r.json()) as McpPromptEntry[];
    }),
  ]);
  return { authStatus, policy, pending, servers, tools, resources, prompts };
}

export async function setAdminHitlMode(token: string, mode: ApprovalMode, conversationId?: string): Promise<PolicyView> {
  const params = new URLSearchParams({ mode });
  if (conversationId?.trim()) params.set("conversationId", conversationId.trim());
  const res = await fetch(`/api/v1/admin/hitl/policy/mode?${params.toString()}`, {
    method: "POST",
    headers: bearerHeaders(token),
  });
  if (!res.ok) throw new Error(await parseError(res));
  return (await res.json()) as PolicyView;
}

export async function resetAdminAllowlist(token: string, conversationId?: string): Promise<PolicyView> {
  const query = conversationId?.trim() ? `?conversationId=${encodeURIComponent(conversationId.trim())}` : "";
  const res = await fetch(`/api/v1/admin/hitl/policy/reset${query}`, {
    method: "POST",
    headers: bearerHeaders(token),
  });
  if (!res.ok) throw new Error(await parseError(res));
  return (await res.json()) as PolicyView;
}

export async function submitAdminDecision(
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
  if (!res.ok) throw new Error(await parseError(res));
}

export async function fetchAnalyticsSummary(authHeader: string): Promise<AnalyticsSummary> {
  const res = await fetch("/api/v1/analytics/summary", {
    headers: { Authorization: authHeader },
  });
  if (!res.ok) throw new Error(await parseError(res));
  return (await res.json()) as AnalyticsSummary;
}

export async function queryAnalyticsLogs(
  authHeader: string,
  filter: { conversationId?: string; page?: number; size?: number }
): Promise<LogsQueryResponse> {
  const res = await fetch("/api/v1/analytics/logs", {
    method: "QUERY",
    headers: {
      Authorization: authHeader,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      conversationId: filter.conversationId?.trim() || undefined,
      page: filter.page ?? 0,
      size: filter.size ?? 25,
    }),
  });
  if (!res.ok) throw new Error(await parseError(res));
  return (await res.json()) as LogsQueryResponse;
}

export async function fetchAnalyticsTrace(authHeader: string, traceId: string): Promise<ConversationTraceView> {
  const res = await fetch(`/api/v1/analytics/traces/${encodeURIComponent(traceId)}`, {
    headers: { Authorization: authHeader },
  });
  if (!res.ok) throw new Error(await parseError(res));
  return (await res.json()) as ConversationTraceView;
}
