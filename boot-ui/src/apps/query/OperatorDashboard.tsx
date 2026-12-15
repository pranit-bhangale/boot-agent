import { useEffect, useState } from "react";
import {
  Check,
  CheckCheck,
  FileCode2,
  KeyRound,
  MessageSquareCode,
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
import { adminService } from "@/services/adminService";
import { isAuthFailure } from "@/services/httpClient";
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

function formatPolicyLabel(mode: ApprovalMode): string {
  return mode === "STRICT" ? "Confirm All Tools" : "Confirm Execution Tools";
}

export function OperatorDashboard({
  initialToken,
  onAuthInvalid,
}: {
  initialToken?: string | null;
  onAuthInvalid?: () => void;
}) {
  const [clientId, setClientId] = useState("");
  const [clientSecret, setClientSecret] = useState("");
  const [token, setToken] = useState(initialToken ?? "");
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

  const effectiveConvId = targetConvId.trim() || undefined;

  useEffect(() => {
    if (initialToken && !token) {
      setToken(initialToken);
      void loadSnapshot(initialToken);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [initialToken]);

  async function handleAcquireAndLoad() {
    setLoading(true);
    setError(null);
    try {
      const issued = await adminService.issueClientToken(clientId.trim(), clientSecret, "ai-admin:read ai-admin:execute");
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
      const snap = await adminService.fetchSnapshot(bearer.trim(), effectiveConvId);
      setAuthStatus(snap.authStatus);
      setPolicy(snap.policy);
      setPending(snap.pending);
      setServers(snap.servers);
      setTools(snap.tools);
      setResources(snap.resources);
      setPrompts(snap.prompts);
    } catch (err) {
      if (isAuthFailure(err)) {
        setToken("");
        onAuthInvalid?.();
      }
      setError(err instanceof Error ? err.message : "Failed to load operator snapshot.");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    if (!token) return;
    const poller = window.setInterval(() => {
      void adminService
        .fetchSnapshot(token.trim(), effectiveConvId)
        .then((snap) => {
          setAuthStatus(snap.authStatus);
          setPolicy(snap.policy);
          setPending(snap.pending);
          setServers(snap.servers);
          setTools(snap.tools);
          setResources(snap.resources);
          setPrompts(snap.prompts);
        })
        .catch(() => {});
    }, 2500);
    return () => window.clearInterval(poller);
  }, [token, effectiveConvId]);

  async function handleModeChange(mode: ApprovalMode) {
    if (!token) return;
    setLoading(true);
    setError(null);
    try {
      setPolicy(await adminService.setHitlMode(token, mode, effectiveConvId));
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
      setPolicy(await adminService.resetAllowlist(token, effectiveConvId));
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
      await adminService.submitDecision(token, toolCallId, action);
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
        <CardHeader className="pb-3">
          <CardTitle className="flex items-center gap-2 text-sm">
            <KeyRound className="size-4 text-primary" />
            Operations &amp; Catalog Connection
          </CardTitle>
          <CardDescription className="text-xs">
            Sign in with operations credentials to view service overview and manage pending approvals.
          </CardDescription>
        </CardHeader>
        <CardContent className="space-y-3">
          <div className="grid gap-3 md:grid-cols-4">
            <Input value={clientId} onChange={(e) => setClientId(e.target.value)} placeholder="Client ID" />
            <Input
              type="password"
              value={clientSecret}
              onChange={(e) => setClientSecret(e.target.value)}
              placeholder="Client Secret"
            />
            <Input
              value={targetConvId}
              onChange={(e) => setTargetConvId(e.target.value)}
              placeholder="Session filter (optional)"
            />
            <div className="flex gap-2">
              <Button onClick={() => void handleAcquireAndLoad()} disabled={loading} className="flex-1">
                Connect
              </Button>
              <Button variant="outline" onClick={() => void loadSnapshot()} disabled={loading || !token}>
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
                  HITL Policy &amp; Conversation Allowlist
                </span>
                <Badge variant={policy.mode === "STRICT" ? "warning" : "success"}>
                  {formatPolicyLabel(policy.mode)}
                </Badge>
              </CardTitle>
            </CardHeader>
            <CardContent className="space-y-3">
              <div className="flex flex-wrap gap-2">
                <Button
                  size="sm"
                  variant={policy.mode === "STRICT" ? "default" : "outline"}
                  onClick={() => void handleModeChange("STRICT")}
                  disabled={loading}
                >
                  Confirm All Tools
                </Button>
                <Button
                  size="sm"
                  variant={policy.mode === "RISK_BASED" ? "default" : "outline"}
                  onClick={() => void handleModeChange("RISK_BASED")}
                  disabled={loading}
                >
                  Confirm Execution Tools
                </Button>
                <Button size="sm" variant="destructive" onClick={() => void handleResetAllowlist()} disabled={loading}>
                  <Trash2 className="size-3.5" />
                  Reset Allowlist
                </Button>
              </div>
              <div className="rounded-lg border border-border bg-[#07070b] p-3 text-xs">
                <p className="mb-1.5 font-medium">Allowlisted tools ({effectiveConvId ?? "__default__"}):</p>
                {policy.sessionAllowlist.length === 0 ? (
                  <p className="text-muted-foreground">No session-allowlisted tools for this scope.</p>
                ) : (
                  <div className="flex flex-wrap gap-1.5">
                    {policy.sessionAllowlist.map((tool) => (
                      <Badge key={tool} variant="secondary" className="font-mono">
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
              <CardTitle className="flex items-center gap-2 text-sm">
                <Terminal className="size-4 text-primary" />
                Pending HITL Approvals ({pending.length})
              </CardTitle>
            </CardHeader>
            <CardContent className="space-y-3">
              {pending.length === 0 ? (
                <p className="text-xs text-muted-foreground">No pending tool calls across any conversation.</p>
              ) : (
                pending.map((item) => (
                  <div key={item.toolCallId} className="space-y-2 rounded-lg border border-border bg-[#07070b] p-3 text-xs">
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-mono font-semibold">{item.toolName}</span>
                      <Badge variant="warning">Pending</Badge>
                    </div>
                    <p className="text-foreground">
                      {item.promptMessage || `Do you want to execute the tool '${item.toolName}'?`}
                    </p>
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
                MCP Server Overview
              </CardTitle>
            </CardHeader>
            <CardContent className="space-y-3 text-xs">
              <div className="space-y-1 rounded-lg border border-border bg-[#07070b] p-3">
                <div className="flex items-center justify-between">
                  <span className="font-medium">MCP Connection</span>
                  <Badge variant={authStatus.active ? "success" : "destructive"}>
                    {authStatus.active ? "ACTIVE" : "INACTIVE"}
                  </Badge>
                </div>
                <p className="text-muted-foreground">{authStatus.detail}</p>
              </div>
              {servers.map((srv) => (
                <div key={srv.serverName} className="flex items-center justify-between rounded-lg border border-border p-2.5">
                  <div>
                    <p className="font-medium">
                      {srv.serverName} <span className="text-muted-foreground">v{srv.version}</span>
                    </p>
                    <p className="text-muted-foreground">{srv.message}</p>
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
                MCP Catalog ({tools.length} tools · {resources.length} resources · {prompts.length} prompts)
              </CardTitle>
            </CardHeader>
            <CardContent className="space-y-3 text-xs">
              {tools.map((tool) => (
                <div key={`${tool.serverName}-${tool.name}`} className="rounded-lg border border-border bg-[#07070b] p-2.5">
                  <div className="flex items-center justify-between">
                    <span className="font-mono font-semibold text-sky-300">{tool.name}</span>
                    <Badge variant="secondary">{tool.serverName}</Badge>
                  </div>
                  <p className="mt-1 text-muted-foreground">{tool.description}</p>
                </div>
              ))}
              {resources.map((res) => (
                <div key={res.uri} className="rounded-lg border border-border bg-[#07070b] p-2.5">
                  <div className="flex items-center justify-between gap-2">
                    <span className="flex items-center gap-1.5 font-mono font-semibold text-emerald-300">
                      <FileCode2 className="size-3.5" />
                      {res.uri}
                    </span>
                    <Badge variant="outline">{res.mimeType}</Badge>
                  </div>
                  <p className="mt-1 text-muted-foreground">{res.description}</p>
                </div>
              ))}
              {prompts.map((pr) => (
                <div key={pr.name} className="rounded-lg border border-border bg-[#07070b] p-2.5">
                  <div className="flex items-center justify-between gap-2">
                    <span className="flex items-center gap-1.5 font-mono font-semibold text-amber-300">
                      <MessageSquareCode className="size-3.5" />
                      {pr.name}
                    </span>
                    <span className="font-mono text-[10px] text-muted-foreground">
                      args: {pr.argumentNames.join(", ") || "none"}
                    </span>
                  </div>
                  <p className="mt-1 text-muted-foreground">{pr.description}</p>
                </div>
              ))}
            </CardContent>
          </Card>
        </div>
      )}
    </div>
  );
}
