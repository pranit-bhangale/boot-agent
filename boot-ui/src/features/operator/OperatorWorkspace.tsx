import { useState } from "react";
import {
  Check,
  CheckCheck,
  KeyRound,
  RefreshCw,
  Server,
  Shield,
  Terminal,
  Trash2,
  Wrench,
  X,
  XOctagon,
} from "lucide-react";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import {
  fetchAdminSnapshot,
  issueClientToken,
  resetAdminAllowlist,
  setAdminHitlMode,
  submitAdminDecision,
  type ApprovalAction,
  type ApprovalMode,
  type McpPromptEntry,
  type McpResourceEntry,
  type McpServerStatus,
  type McpToolEntry,
  type PolicyView,
  type TokenStatus,
  type ToolCallApprovalRequest,
} from "@/lib/api";

export function OperatorWorkspace({ activeConversationId }: { activeConversationId: string | null }) {
  const [clientId, setClientId] = useState("boot-ai-admin");
  const [clientSecret, setClientSecret] = useState("ai-admin-local-secret");
  const [token, setToken] = useState("");
  const [targetConvId, setTargetConvId] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [authStatus, setAuthStatus] = useState<TokenStatus | null>(null);
  const [policy, setPolicy] = useState<PolicyView | null>(null);
  const [pending, setPending] = useState<ToolCallApprovalRequest[]>([]);
  const [servers, setServers] = useState<McpServerStatus[]>([]);
  const [tools, setTools] = useState<McpToolEntry[]>([]);
  const [resources, setResources] = useState<McpResourceEntry[]>([]);
  const [prompts, setPrompts] = useState<McpPromptEntry[]>([]);

  const effectiveConvId = targetConvId.trim() || activeConversationId || undefined;

  async function handleAcquireAndLoad() {
    setLoading(true);
    setError(null);
    try {
      const issued = await issueClientToken(clientId.trim(), clientSecret, "ai-admin:read ai-admin:execute");
      setToken(issued.accessToken);
      await loadSnapshot(issued.accessToken);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to acquire OAuth2 token.");
    } finally {
      setLoading(false);
    }
  }

  async function loadSnapshot(bearer = token) {
    if (!bearer.trim()) return;
    setLoading(true);
    setError(null);
    try {
      const snap = await fetchAdminSnapshot(bearer.trim(), effectiveConvId);
      setAuthStatus(snap.authStatus);
      setPolicy(snap.policy);
      setPending(snap.pending);
      setServers(snap.servers);
      setTools(snap.tools);
      setResources(snap.resources);
      setPrompts(snap.prompts);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load operator snapshot.");
    } finally {
      setLoading(false);
    }
  }

  async function handleModeChange(mode: ApprovalMode) {
    if (!token) return;
    setLoading(true);
    setError(null);
    try {
      const next = await setAdminHitlMode(token, mode, effectiveConvId);
      setPolicy(next);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to switch HITL mode.");
    } finally {
      setLoading(false);
    }
  }

  async function handleResetAllowlist() {
    if (!token) return;
    setLoading(true);
    setError(null);
    try {
      const next = await resetAdminAllowlist(token, effectiveConvId);
      setPolicy(next);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to reset allowlist.");
    } finally {
      setLoading(false);
    }
  }

  async function handleDecision(toolCallId: string, action: ApprovalAction) {
    if (!token) return;
    setLoading(true);
    setError(null);
    try {
      await submitAdminDecision(token, toolCallId, action);
      await loadSnapshot(token);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to submit operator decision.");
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="space-y-4">
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <KeyRound className="size-4 text-primary" />
            Operator OAuth 2.1 Authentication (<code className="text-xs">aud=boot-ai-admin</code>)
          </CardTitle>
          <CardDescription>
            Admin endpoints are isolated from MCP client tokens and require <code className="text-xs">ROLE_ADMIN</code> +{" "}
            <code className="text-xs">ai-admin:read/execute</code>.
          </CardDescription>
        </CardHeader>
        <CardContent className="space-y-3">
          <div className="grid gap-3 md:grid-cols-4">
            <Input
              value={clientId}
              onChange={(e) => setClientId(e.target.value)}
              placeholder="Client ID (boot-ai-admin)"
            />
            <Input
              type="password"
              value={clientSecret}
              onChange={(e) => setClientSecret(e.target.value)}
              placeholder="Client Secret"
            />
            <Input
              value={targetConvId}
              onChange={(e) => setTargetConvId(e.target.value)}
              placeholder={activeConversationId ? `Session: ${activeConversationId}` : "Optional conversationId"}
            />
            <div className="flex gap-2">
              <Button onClick={() => void handleAcquireAndLoad()} disabled={loading} className="flex-1">
                Connect
              </Button>
              <Button
                variant="outline"
                onClick={() => void loadSnapshot()}
                disabled={loading || !token}
                title="Refresh"
              >
                <RefreshCw className="size-4" />
              </Button>
            </div>
          </div>
          {error && (
            <Alert variant="destructive">
              <AlertTitle>Operator Error</AlertTitle>
              <AlertDescription>{error}</AlertDescription>
            </Alert>
          )}
        </CardContent>
      </Card>

      {policy && (
        <div className="grid gap-4 lg:grid-cols-2">
          <Card>
            <CardHeader>
              <CardTitle className="flex items-center justify-between text-sm">
                <span className="flex items-center gap-2">
                  <Shield className="size-4 text-primary" />
                  Global HITL Policy &amp; Session Allowlist
                </span>
                <Badge variant={policy.mode === "STRICT" ? "warning" : "success"}>
                  {policy.mode}
                </Badge>
              </CardTitle>
              <CardDescription>
                Persisted in PostgreSQL (<code className="text-xs">hitl_policy_state</code> &amp;{" "}
                <code className="text-xs">hitl_conversation_allowlists</code>)
              </CardDescription>
            </CardHeader>
            <CardContent className="space-y-3">
              <div className="flex flex-wrap gap-2">
                <Button
                  size="sm"
                  variant={policy.mode === "STRICT" ? "default" : "outline"}
                  onClick={() => void handleModeChange("STRICT")}
                  disabled={loading}
                >
                  STRICT Mode
                </Button>
                <Button
                  size="sm"
                  variant={policy.mode === "RISK_BASED" ? "default" : "outline"}
                  onClick={() => void handleModeChange("RISK_BASED")}
                  disabled={loading}
                >
                  RISK_BASED Mode
                </Button>
                <Button
                  size="sm"
                  variant="destructive"
                  onClick={() => void handleResetAllowlist()}
                  disabled={loading}
                >
                  <Trash2 className="size-3.5" />
                  Reset Session Allowlist
                </Button>
              </div>
              <div className="rounded-lg border bg-muted/30 p-3 text-xs">
                <p className="mb-1.5 font-medium">
                  Allowlisted tools ({effectiveConvId ?? "__default__"}):
                </p>
                {policy.sessionAllowlist.length === 0 ? (
                  <p className="text-muted-foreground">No session-allowlisted tools for this scope.</p>
                ) : (
                  <div className="flex flex-wrap gap-1.5">
                    {policy.sessionAllowlist.map((tool) => (
                      <Badge key={tool} variant="secondary">
                        {tool}
                      </Badge>
                    ))}
                  </div>
                )}
              </div>
            </CardContent>
          </Card>

          <Card>
            <CardHeader>
              <CardTitle className="flex items-center justify-between text-sm">
                <span className="flex items-center gap-2">
                  <Terminal className="size-4 text-primary" />
                  Global Pending HITL Approvals ({pending.length})
                </span>
              </CardTitle>
              <CardDescription>
                Cross-replica PostgreSQL pending approval queue
              </CardDescription>
            </CardHeader>
            <CardContent className="space-y-3">
              {pending.length === 0 ? (
                <p className="text-xs text-muted-foreground">No pending tool calls across any conversation.</p>
              ) : (
                pending.map((item) => (
                  <div key={item.toolCallId} className="space-y-2 rounded-lg border p-3 text-xs">
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-mono font-semibold">{item.toolName}</span>
                      <Badge variant="warning">{item.riskTier}</Badge>
                    </div>
                    <p className="font-mono text-[11px] text-muted-foreground">
                      conv={item.conversationId} · call={item.toolCallId}
                    </p>
                    <pre className="max-h-24 overflow-auto rounded bg-muted/50 p-2 font-mono text-[11px]">
                      {item.argumentsJson}
                    </pre>
                    <div className="flex flex-wrap gap-1.5">
                      <Button size="sm" onClick={() => void handleDecision(item.toolCallId, "ALLOW_ONCE")}>
                        <Check className="size-3" />
                        Once
                      </Button>
                      <Button
                        size="sm"
                        variant="secondary"
                        onClick={() => void handleDecision(item.toolCallId, "ALLOW_SESSION")}
                      >
                        <CheckCheck className="size-3" />
                        Session
                      </Button>
                      <Button size="sm" variant="outline" onClick={() => void handleDecision(item.toolCallId, "DENY")}>
                        <X className="size-3" />
                        Deny
                      </Button>
                      <Button
                        size="sm"
                        variant="destructive"
                        onClick={() => void handleDecision(item.toolCallId, "ABORT")}
                      >
                        <XOctagon className="size-3" />
                        Abort
                      </Button>
                    </div>
                  </div>
                ))
              )}
            </CardContent>
          </Card>
        </div>
      )}

      {authStatus && (
        <div className="grid gap-4 lg:grid-cols-2">
          <Card>
            <CardHeader>
              <CardTitle className="flex items-center gap-2 text-sm">
                <Server className="size-4 text-primary" />
                MCP Servers &amp; Outbound Token
              </CardTitle>
            </CardHeader>
            <CardContent className="space-y-3 text-xs">
              <div className="rounded-lg border bg-muted/30 p-3 space-y-1">
                <div className="flex items-center justify-between">
                  <span className="font-medium">Registration: {authStatus.registrationId}</span>
                  <Badge variant={authStatus.active ? "success" : "destructive"}>
                    {authStatus.active ? "ACTIVE" : "INACTIVE"}
                  </Badge>
                </div>
                <p className="text-muted-foreground">{authStatus.detail}</p>
                <div className="flex flex-wrap gap-1 pt-1">
                  {authStatus.scopes.map((s) => (
                    <Badge key={s} variant="outline">
                      {s}
                    </Badge>
                  ))}
                </div>
              </div>
              {servers.map((srv) => (
                <div key={srv.name} className="flex items-center justify-between rounded-lg border p-2.5">
                  <div>
                    <p className="font-medium">
                      {srv.name} <span className="text-muted-foreground">v{srv.version}</span>
                    </p>
                    <p className="text-muted-foreground">{srv.detail}</p>
                  </div>
                  <Badge variant={srv.reachable ? "success" : "destructive"}>
                    {srv.reachable ? "REACHABLE" : "UNREACHABLE"}
                  </Badge>
                </div>
              ))}
            </CardContent>
          </Card>

          <Card>
            <CardHeader>
              <CardTitle className="flex items-center gap-2 text-sm">
                <Wrench className="size-4 text-primary" />
                Discovered MCP Capabilities ({tools.length} tools · {resources.length} resources · {prompts.length} prompts)
              </CardTitle>
            </CardHeader>
            <CardContent className="space-y-2 text-xs">
              {tools.map((tool) => (
                <div key={`${tool.server}-${tool.name}`} className="rounded-lg border p-2.5">
                  <div className="flex items-center justify-between">
                    <span className="font-mono font-semibold">{tool.name}</span>
                    <Badge variant="secondary">{tool.server}</Badge>
                  </div>
                  <p className="mt-1 text-muted-foreground">{tool.description}</p>
                </div>
              ))}
              {tools.length === 0 && (
                <p className="text-muted-foreground">No MCP tools discovered.</p>
              )}
            </CardContent>
          </Card>
        </div>
      )}
    </div>
  );
}
