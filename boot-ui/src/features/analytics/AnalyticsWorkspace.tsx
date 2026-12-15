import { useState } from "react";
import { Activity, Database, RefreshCw, Search } from "lucide-react";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import {
  fetchAnalyticsSummary,
  fetchAnalyticsTrace,
  issueClientToken,
  queryAnalyticsLogs,
  type AnalyticsSummary,
  type ConversationLogEntry,
  type ConversationTraceView,
} from "@/lib/api";

export function AnalyticsWorkspace() {
  const [authMode, setAuthMode] = useState<"oauth2" | "basic">("oauth2");
  const [username, setUsername] = useState("analytics-admin");
  const [secret, setSecret] = useState("analytics-admin-local-secret");
  const [authHeader, setAuthHeader] = useState("");
  const [convFilter, setConvFilter] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [summary, setSummary] = useState<AnalyticsSummary | null>(null);
  const [logs, setLogs] = useState<ConversationLogEntry[]>([]);
  const [selectedTrace, setSelectedTrace] = useState<ConversationTraceView | null>(null);

  async function handleConnect() {
    setLoading(true);
    setError(null);
    try {
      let header: string;
      if (authMode === "oauth2") {
        const token = await issueClientToken(username.trim(), secret, "analytics:read");
        header = `Bearer ${token.accessToken}`;
      } else {
        header = `Basic ${btoa(`${username.trim()}:${secret}`)}`;
      }
      setAuthHeader(header);
      await refreshAnalytics(header);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Analytics authentication failed.");
    } finally {
      setLoading(false);
    }
  }

  async function refreshAnalytics(header = authHeader) {
    if (!header) return;
    setLoading(true);
    setError(null);
    try {
      const [sum, logRes] = await Promise.all([
        fetchAnalyticsSummary(header),
        queryAnalyticsLogs(header, { conversationId: convFilter }),
      ]);
      setSummary(sum);
      setLogs(logRes.items ?? []);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to query ClickHouse analytics.");
    } finally {
      setLoading(false);
    }
  }

  async function handleInspectTrace(traceId: string) {
    if (!authHeader) return;
    setLoading(true);
    setError(null);
    try {
      const trace = await fetchAnalyticsTrace(authHeader, traceId);
      setSelectedTrace(trace);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load trace spans.");
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="space-y-4">
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <Database className="size-4 text-primary" />
            ClickHouse Analytics &amp; Trace Observability (<code className="text-xs">aud=boot-analytics</code>)
          </CardTitle>
          <CardDescription>
            Connect using OAuth 2.1 <code className="text-xs">analytics-admin</code> JWT or HTTP Basic admin credentials.
          </CardDescription>
        </CardHeader>
        <CardContent className="space-y-3">
          <div className="flex flex-wrap gap-2">
            <Button
              size="sm"
              variant={authMode === "oauth2" ? "default" : "outline"}
              onClick={() => setAuthMode("oauth2")}
            >
              OAuth2 JWT (analytics-admin)
            </Button>
            <Button
              size="sm"
              variant={authMode === "basic" ? "default" : "outline"}
              onClick={() => setAuthMode("basic")}
            >
              HTTP Basic Admin
            </Button>
          </div>
          <div className="grid gap-3 md:grid-cols-4">
            <Input value={username} onChange={(e) => setUsername(e.target.value)} placeholder="Client ID / Username" />
            <Input
              type="password"
              value={secret}
              onChange={(e) => setSecret(e.target.value)}
              placeholder="Secret / Password"
            />
            <Input
              value={convFilter}
              onChange={(e) => setConvFilter(e.target.value)}
              placeholder="Filter conversationId (optional)"
            />
            <div className="flex gap-2">
              <Button onClick={() => void handleConnect()} disabled={loading} className="flex-1">
                Connect &amp; Query
              </Button>
              <Button
                variant="outline"
                onClick={() => void refreshAnalytics()}
                disabled={loading || !authHeader}
              >
                <RefreshCw className="size-4" />
              </Button>
            </div>
          </div>
          {error && (
            <Alert variant="destructive">
              <AlertTitle>Analytics Error</AlertTitle>
              <AlertDescription>{error}</AlertDescription>
            </Alert>
          )}
        </CardContent>
      </Card>

      {summary && (
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
          <Card>
            <CardHeader className="pb-1">
              <CardDescription className="text-xs">Total Turns</CardDescription>
              <CardTitle className="text-2xl">{summary.totalTurns}</CardTitle>
            </CardHeader>
          </Card>
          <Card>
            <CardHeader className="pb-1">
              <CardDescription className="text-xs">Completed</CardDescription>
              <CardTitle className="text-2xl text-emerald-400">{summary.completedTurns}</CardTitle>
            </CardHeader>
          </Card>
          <Card>
            <CardHeader className="pb-1">
              <CardDescription className="text-xs">Guardrail Blocked</CardDescription>
              <CardTitle className="text-2xl text-amber-400">{summary.blockedTurns}</CardTitle>
            </CardHeader>
          </Card>
          <Card>
            <CardHeader className="pb-1">
              <CardDescription className="text-xs">HITL Aborted</CardDescription>
              <CardTitle className="text-2xl text-destructive">{summary.abortedTurns}</CardTitle>
            </CardHeader>
          </Card>
          <Card>
            <CardHeader className="pb-1">
              <CardDescription className="text-xs">Avg Latency / Tokens</CardDescription>
              <CardTitle className="text-xl">
                {Math.round(summary.avgDurationMs)} ms · {summary.totalTokens}
              </CardTitle>
            </CardHeader>
          </Card>
        </div>
      )}

      {authHeader && (
        <div className="grid gap-4 lg:grid-cols-[1.2fr_1fr]">
          <Card>
            <CardHeader>
              <CardTitle className="flex items-center gap-2 text-sm">
                <Activity className="size-4 text-primary" />
                Recent Conversation Turns (HTTP QUERY /logs)
              </CardTitle>
            </CardHeader>
            <CardContent className="space-y-2 text-xs">
              {logs.length === 0 ? (
                <p className="text-muted-foreground">No traces recorded in ClickHouse yet.</p>
              ) : (
                logs.map((entry) => (
                  <div
                    key={entry.traceId}
                    className="flex flex-wrap items-center justify-between gap-2 rounded-lg border p-2.5"
                  >
                    <div className="space-y-0.5">
                      <div className="flex items-center gap-2">
                        <span className="font-mono font-semibold">
                          #{entry.turnSequence} · {entry.conversationId}
                        </span>
                        <Badge
                          variant={
                            entry.blockedByGuardrail || entry.abortedByHuman
                              ? "destructive"
                              : "success"
                          }
                        >
                          {entry.finalStatus}
                        </Badge>
                        <Badge variant="outline">{entry.hitlMode}</Badge>
                      </div>
                      <p className="text-muted-foreground">
                        {entry.channel} · {entry.durationMs} ms · {entry.totalTokens} tokens
                      </p>
                    </div>
                    <Button
                      size="sm"
                      variant="outline"
                      onClick={() => void handleInspectTrace(entry.traceId)}
                    >
                      <Search className="size-3.5" />
                      Spans
                    </Button>
                  </div>
                ))
              )}
            </CardContent>
          </Card>

          <Card>
            <CardHeader>
              <CardTitle className="text-sm">Trace Span Tree</CardTitle>
              <CardDescription className="font-mono text-xs">
                {selectedTrace ? selectedTrace.traceId : "Select a turn to inspect spans"}
              </CardDescription>
            </CardHeader>
            <CardContent className="space-y-2 text-xs">
              {selectedTrace?.spans.map((span) => (
                <div key={span.spanId} className="rounded-lg border bg-muted/30 p-2.5 space-y-1">
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-mono font-medium">{span.name}</span>
                    <div className="flex items-center gap-1.5">
                      <Badge variant="secondary">{span.spanType}</Badge>
                      <Badge variant={span.status === "PASSED" || span.status === "APPROVED" || span.status === "COMPLETED" ? "success" : "warning"}>
                        {span.status}
                      </Badge>
                    </div>
                  </div>
                  <p className="text-muted-foreground">{span.durationMs} ms</p>
                </div>
              ))}
            </CardContent>
          </Card>
        </div>
      )}
    </div>
  );
}
