import { useCallback, useEffect, useRef, useState } from "react";
import { Activity, Clock, Download, ShieldAlert, Sparkles, XOctagon } from "lucide-react";
import { AnalyticsAuthPanel } from "@/apps/query/AnalyticsAuthPanel";
import { LogsFilterBar, SpansFilterBar } from "@/apps/query/AnalyticsFilterBar";
import { LogsTable } from "@/apps/query/LogsTable";
import { SpansTable } from "@/apps/query/SpansTable";
import { TraceInspectorDrawer } from "@/apps/query/TraceInspectorDrawer";
import { DistributionBars } from "@/components/charts/DistributionBars";
import { KpiStatCard } from "@/components/charts/KpiStatCard";
import { TokensLatencyChart } from "@/components/charts/TokensLatencyChart";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { adminService } from "@/services/adminService";
import { analyticsService } from "@/services/analyticsService";
import { isAuthFailure } from "@/services/httpClient";
import type {
  AnalyticsSummary,
  ConversationLogEntry,
  ConversationTraceView,
  LogsQueryFilter,
  SpanLogEntry,
  SpanLogsQueryFilter,
} from "@/types/analytics";

const DEFAULT_LOGS_FILTER: LogsQueryFilter = {
  sortDirection: "DESC",
  limit: 25,
  offset: 0,
  includeSpans: false,
};

const DEFAULT_SPANS_FILTER: SpanLogsQueryFilter = {
  sortDirection: "DESC",
  limit: 25,
  offset: 0,
};

function downloadFile(filename: string, content: string, mimeType: string) {
  const blob = new Blob([content], { type: mimeType });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement("a");
  anchor.href = url;
  anchor.download = filename;
  anchor.click();
  URL.revokeObjectURL(url);
}

export function AnalyticsDashboard({
  initialAuthHeader,
  onAuthInvalid,
}: {
  initialAuthHeader?: string | null;
  onAuthInvalid?: () => void;
}) {
  const [authMode, setAuthMode] = useState<"oauth2" | "basic" | "bearer">("basic");
  const [username, setUsername] = useState("");
  const [secret, setSecret] = useState("");
  const [bearerToken, setBearerToken] = useState("");
  const [authHeader, setAuthHeader] = useState(initialAuthHeader ?? "");

  const [activeTab, setActiveTab] = useState<"logs" | "spans">("logs");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [paused, setPaused] = useState(false);
  const [pollIntervalMs, setPollIntervalMs] = useState(3000);
  const [streamState, setStreamState] = useState<"CONNECTING" | "LIVE" | "RECONNECTING" | "DISCONNECTED">(
    "DISCONNECTED"
  );
  const [liveFeedText, setLiveFeedText] = useState("Waiting for database or Kafka ingestion activity…");
  const [lastUpdated, setLastUpdated] = useState("--");

  const [summary, setSummary] = useState<AnalyticsSummary | null>(null);
  const [logsFilter, setLogsFilter] = useState<LogsQueryFilter>(DEFAULT_LOGS_FILTER);
  const [logs, setLogs] = useState<ConversationLogEntry[]>([]);
  const [logsTotal, setLogsTotal] = useState(0);

  const [spansFilter, setSpansFilter] = useState<SpanLogsQueryFilter>(DEFAULT_SPANS_FILTER);
  const [spans, setSpans] = useState<SpanLogEntry[]>([]);
  const [spansTotal, setSpansTotal] = useState(0);

  const [selectedTrace, setSelectedTrace] = useState<ConversationTraceView | null>(null);
  const sseAbortRef = useRef<AbortController | null>(null);

  const refreshData = useCallback(
    async (
      headerOverride?: string,
      tabOverride?: "logs" | "spans",
      logsFilterOverride?: LogsQueryFilter,
      spansFilterOverride?: SpanLogsQueryFilter
    ) => {
      const effectiveHeader = headerOverride ?? authHeader;
      if (!effectiveHeader) return;
      const targetTab = tabOverride ?? activeTab;
      setLoading(true);
      setError(null);
      try {
        const [sum, logRes] = await Promise.all([
          analyticsService.fetchSummary(effectiveHeader),
          analyticsService.queryLogs(effectiveHeader, logsFilterOverride ?? logsFilter),
        ]);
        setSummary(sum);
        setLogs(logRes.logs);
        setLogsTotal(logRes.totalCount);
        if (targetTab === "spans") {
          const spanRes = await analyticsService.querySpanLogs(effectiveHeader, spansFilterOverride ?? spansFilter);
          setSpans(spanRes.spans);
          setSpansTotal(spanRes.totalCount);
        }
        setLastUpdated(`Updated ${new Date().toLocaleTimeString()}`);
      } catch (err) {
        if (isAuthFailure(err)) {
          onAuthInvalid?.();
          return;
        }
        setError(err instanceof Error ? err.message : "Failed to query ClickHouse analytics.");
      } finally {
        setLoading(false);
      }
    },
    [authHeader, activeTab, logsFilter, spansFilter, onAuthInvalid]
  );

  useEffect(() => {
    if (initialAuthHeader && initialAuthHeader !== authHeader) {
      setAuthHeader(initialAuthHeader);
    }
  }, [initialAuthHeader, authHeader]);

  useEffect(() => {
    if (authHeader) {
      void refreshData(authHeader);
    }
    // Load initial snapshot when authHeader becomes available
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [authHeader]);

  useEffect(() => {
    if (!authHeader || paused) {
      sseAbortRef.current?.abort();
      setStreamState("DISCONNECTED");
      return;
    }

    let cancelled = false;
    let reconnectTimer: number | undefined;

    const connectStream = async () => {
      const controller = new AbortController();
      sseAbortRef.current = controller;
      try {
        await analyticsService.streamEvents(
          authHeader,
          (notice) => {
            if (notice.summary) setSummary(notice.summary);
            if (notice.event === "trace-ingested") {
              setLiveFeedText(
                `New trace ${notice.traceId ?? ""} (conv ${notice.conversationId ?? ""}, ${notice.spanCount ?? 0} spans, +${notice.totalTokens ?? 0} tokens)`
              );
            } else {
              setLiveFeedText(`ClickHouse totals updated at ${new Date().toLocaleTimeString()}`);
            }
            void refreshData();
          },
          (nextState) => {
            if (!cancelled) setStreamState(nextState);
          },
          controller.signal
        );
      } catch {
        if (!cancelled && !controller.signal.aborted) {
          setStreamState("RECONNECTING");
          reconnectTimer = window.setTimeout(() => void connectStream(), 3000);
        }
      }
    };

    void connectStream();

    return () => {
      cancelled = true;
      if (reconnectTimer) window.clearTimeout(reconnectTimer);
      sseAbortRef.current?.abort();
    };
  }, [authHeader, paused, refreshData]);

  useEffect(() => {
    if (!authHeader || paused || pollIntervalMs <= 0) return;
    const id = window.setInterval(() => void refreshData(), pollIntervalMs);
    return () => window.clearInterval(id);
  }, [authHeader, paused, pollIntervalMs, refreshData]);

  async function handleConnect() {
    setLoading(true);
    setError(null);
    try {
      let header: string;
      if (authMode === "oauth2") {
        const token = await adminService.issueClientToken(username.trim(), secret, "analytics:read");
        header = `Bearer ${token.accessToken}`;
      } else if (authMode === "basic") {
        header = `Basic ${btoa(`${username.trim()}:${secret}`)}`;
      } else {
        header = `Bearer ${bearerToken.trim()}`;
      }
      setAuthHeader(header);
      await refreshData(header);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Analytics authentication failed.");
    } finally {
      setLoading(false);
    }
  }

  function handleDisconnect() {
    sseAbortRef.current?.abort();
    setAuthHeader("");
    setSummary(null);
    setLogs([]);
    setSpans([]);
    setSelectedTrace(null);
    setStreamState("DISCONNECTED");
    onAuthInvalid?.();
  }

  async function handleInspectTrace(traceId: string) {
    if (!authHeader) return;
    setLoading(true);
    setError(null);
    try {
      const trace = await analyticsService.fetchTrace(authHeader, traceId);
      setSelectedTrace(trace);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load trace spans.");
    } finally {
      setLoading(false);
    }
  }

  function handleExportJson() {
    const payload = activeTab === "logs" ? logs : spans;
    downloadFile(`boot-analytics-${activeTab}.json`, JSON.stringify(payload, null, 2), "application/json");
  }

  function handleExportCsv() {
    if (activeTab === "logs") {
      const headers = ["timestamp", "finalStatus", "conversationId", "turnSequence", "traceId", "model", "channel", "totalTokens", "durationMs"];
      const rows = logs.map((r) =>
        [r.timestamp, r.finalStatus, r.conversationId, r.turnSequence, r.traceId, r.model ?? "", r.channel, r.totalTokens, r.durationMs]
          .map((v) => `"${String(v).replace(/"/g, '""')}"`)
          .join(",")
      );
      downloadFile("boot-analytics-logs.csv", [headers.join(","), ...rows].join("\n"), "text/csv");
    } else {
      const headers = ["startTime", "spanType", "name", "status", "durationMs", "traceId", "conversationId"];
      const rows = spans.map((r) =>
        [r.startTime, r.spanType, r.name, r.status, r.durationMs, r.traceId, r.conversationId]
          .map((v) => `"${String(v).replace(/"/g, '""')}"`)
          .join(",")
      );
      downloadFile("boot-analytics-spans.csv", [headers.join(","), ...rows].join("\n"), "text/csv");
    }
  }

  const totalTurns = summary?.totalTurns ?? 0;
  const totalTokens = summary?.totalTokens ?? 0;
  const blockedTurns = summary?.blockedTurns ?? 0;
  const abortedTurns = summary?.abortedTurns ?? 0;
  const avgDurationMs = summary?.avgDurationMs ?? 0;

  return (
    <div className="space-y-4">
      <AnalyticsAuthPanel
        authMode={authMode}
        username={username}
        secret={secret}
        bearerToken={bearerToken}
        connected={Boolean(authHeader)}
        loading={loading}
        paused={paused}
        pollIntervalMs={pollIntervalMs}
        streamState={streamState}
        liveFeedText={liveFeedText}
        lastUpdated={lastUpdated}
        error={error}
        onAuthModeChange={setAuthMode}
        onUsernameChange={setUsername}
        onSecretChange={setSecret}
        onBearerTokenChange={setBearerToken}
        onPollIntervalChange={setPollIntervalMs}
        onTogglePause={() => setPaused((p) => !p)}
        onConnect={() => void handleConnect()}
        onRefresh={() => void refreshData()}
        onDisconnect={handleDisconnect}
      />

      {summary && (
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
          <KpiStatCard
            label="Total Turns"
            value={totalTurns.toLocaleString()}
            subtitle="ClickHouse ingested turns"
            icon={<Activity className="size-4" />}
          />
          <KpiStatCard
            label="Total Tokens"
            value={totalTokens.toLocaleString()}
            subtitle={`Avg ${totalTurns > 0 ? Math.round(totalTokens / totalTurns).toLocaleString() : 0} tokens / turn`}
            accent="emerald"
            icon={<Sparkles className="size-4" />}
          />
          <KpiStatCard
            label="Guardrail Blocked"
            value={blockedTurns.toLocaleString()}
            subtitle={`${totalTurns > 0 ? ((blockedTurns / totalTurns) * 100).toFixed(1) : "0.0"}% of turns`}
            accent="amber"
            icon={<ShieldAlert className="size-4" />}
          />
          <KpiStatCard
            label="HITL Aborted"
            value={abortedTurns.toLocaleString()}
            subtitle={`${totalTurns > 0 ? ((abortedTurns / totalTurns) * 100).toFixed(1) : "0.0"}% of turns`}
            accent="rose"
            icon={<XOctagon className="size-4" />}
          />
          <KpiStatCard
            label="Avg Latency"
            value={`${Math.round(avgDurationMs)} ms`}
            subtitle="End-to-end turn duration"
            accent="cyan"
            icon={<Clock className="size-4" />}
          />
        </div>
      )}

      {authHeader && (
        <>
          <div className="grid gap-4 lg:grid-cols-[1.65fr_1fr]">
            <Card>
              <CardHeader className="pb-2">
                <CardTitle className="text-sm">Turn Tokens &amp; Latency Timeline</CardTitle>
                <CardDescription className="text-xs">
                  Stacked prompt/completion token bars overlaid with latency across recent turns
                </CardDescription>
              </CardHeader>
              <CardContent>
                <TokensLatencyChart logs={logs} onSelectTrace={(id) => void handleInspectTrace(id)} />
              </CardContent>
            </Card>

            <Card>
              <CardHeader className="pb-2">
                <CardTitle className="text-sm">Safety, Model &amp; Tool Breakdown</CardTitle>
                <CardDescription className="text-xs">
                  Aggregated outcomes and active window tool/model distribution
                </CardDescription>
              </CardHeader>
              <CardContent>
                <DistributionBars summary={summary} logs={logs} />
              </CardContent>
            </Card>
          </div>

          <Card>
            <CardContent className="pt-5">
              <Tabs
                value={activeTab}
                onValueChange={(val) => {
                  const next = val as "logs" | "spans";
                  setActiveTab(next);
                  void refreshData(undefined, next);
                }}
              >
                <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
                  <TabsList>
                    <TabsTrigger value="logs">Conversation Logs (HTTP QUERY)</TabsTrigger>
                    <TabsTrigger value="spans">Span Logs (HTTP QUERY)</TabsTrigger>
                  </TabsList>
                  <div className="flex gap-2">
                    <Button size="sm" variant="outline" onClick={handleExportJson}>
                      <Download className="size-3.5" />
                      Export JSON
                    </Button>
                    <Button size="sm" variant="outline" onClick={handleExportCsv}>
                      <Download className="size-3.5" />
                      Export CSV
                    </Button>
                  </div>
                </div>

                <TabsContent value="logs" className="space-y-4">
                  <LogsFilterBar
                    filter={logsFilter}
                    loading={loading}
                    onChange={setLogsFilter}
                    onRun={() => {
                      const next = { ...logsFilter, offset: 0 };
                      setLogsFilter(next);
                      void refreshData(undefined, "logs", next);
                    }}
                    onReset={() => {
                      setLogsFilter(DEFAULT_LOGS_FILTER);
                      void refreshData(undefined, "logs", DEFAULT_LOGS_FILTER);
                    }}
                  />
                  <LogsTable
                    logs={logs}
                    totalCount={logsTotal}
                    offset={logsFilter.offset ?? 0}
                    limit={logsFilter.limit ?? 25}
                    onPageChange={(nextOffset) => {
                      const next = { ...logsFilter, offset: nextOffset };
                      setLogsFilter(next);
                      void refreshData(undefined, "logs", next);
                    }}
                    onSelectTrace={(id) => void handleInspectTrace(id)}
                    onFilterConversation={(convId) => {
                      const next = { ...logsFilter, conversationId: convId, offset: 0 };
                      setLogsFilter(next);
                      void refreshData(undefined, "logs", next);
                    }}
                  />
                </TabsContent>

                <TabsContent value="spans" className="space-y-4">
                  <SpansFilterBar
                    filter={spansFilter}
                    loading={loading}
                    onChange={setSpansFilter}
                    onRun={() => {
                      const next = { ...spansFilter, offset: 0 };
                      setSpansFilter(next);
                      void refreshData(undefined, "spans", undefined, next);
                    }}
                    onReset={() => {
                      setSpansFilter(DEFAULT_SPANS_FILTER);
                      void refreshData(undefined, "spans", undefined, DEFAULT_SPANS_FILTER);
                    }}
                  />
                  <SpansTable
                    spans={spans}
                    totalCount={spansTotal}
                    offset={spansFilter.offset ?? 0}
                    limit={spansFilter.limit ?? 25}
                    onPageChange={(nextOffset) => {
                      const next = { ...spansFilter, offset: nextOffset };
                      setSpansFilter(next);
                      void refreshData(undefined, "spans", undefined, next);
                    }}
                    onSelectTrace={(id) => void handleInspectTrace(id)}
                  />
                </TabsContent>
              </Tabs>
            </CardContent>
          </Card>
        </>
      )}

      <TraceInspectorDrawer trace={selectedTrace} onClose={() => setSelectedTrace(null)} />
    </div>
  );
}
