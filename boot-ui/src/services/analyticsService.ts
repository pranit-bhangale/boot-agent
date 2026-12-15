import { fetchJson, parseApiError } from "@/services/httpClient";
import type {
  AnalyticsStreamNotice,
  AnalyticsSummary,
  ConversationTraceView,
  LogsQueryFilter,
  LogsQueryResponse,
  SpanLogsQueryFilter,
  SpanLogsQueryResponse,
} from "@/types/analytics";

function cleanFilter<T extends object>(obj: T): Partial<T> {
  const out: Partial<T> = {};
  for (const [k, v] of Object.entries(obj)) {
    if (v !== undefined && v !== "" && v !== null) {
      (out as Record<string, unknown>)[k] = v;
    }
  }
  return out;
}

export const analyticsService = {
  async fetchSummary(authHeader: string): Promise<AnalyticsSummary> {
    return fetchJson<AnalyticsSummary>("/api/v1/analytics/summary", {
      headers: { Authorization: authHeader },
    });
  },

  async queryLogs(authHeader: string, filter: LogsQueryFilter): Promise<LogsQueryResponse> {
    return fetchJson<LogsQueryResponse>("/api/v1/analytics/logs", {
      method: "QUERY",
      headers: {
        Authorization: authHeader,
        "Content-Type": "application/json",
      },
      body: JSON.stringify(cleanFilter(filter)),
    });
  },

  async querySpanLogs(authHeader: string, filter: SpanLogsQueryFilter): Promise<SpanLogsQueryResponse> {
    return fetchJson<SpanLogsQueryResponse>("/api/v1/analytics/logs/spans", {
      method: "QUERY",
      headers: {
        Authorization: authHeader,
        "Content-Type": "application/json",
      },
      body: JSON.stringify(cleanFilter(filter)),
    });
  },

  async fetchTrace(authHeader: string, traceId: string): Promise<ConversationTraceView> {
    return fetchJson<ConversationTraceView>(`/api/v1/analytics/traces/${encodeURIComponent(traceId)}`, {
      headers: { Authorization: authHeader },
    });
  },

  async fetchConversationTurns(authHeader: string, conversationId: string, limit = 50): Promise<ConversationTraceView[]> {
    return fetchJson<ConversationTraceView[]>(
      `/api/v1/analytics/conversations/${encodeURIComponent(conversationId)}/turns?limit=${limit}`,
      { headers: { Authorization: authHeader } }
    );
  },

  async streamEvents(
    authHeader: string,
    onEvent: (notice: AnalyticsStreamNotice) => void,
    onStateChange: (state: "CONNECTING" | "LIVE" | "RECONNECTING" | "DISCONNECTED") => void,
    signal: AbortSignal
  ): Promise<void> {
    onStateChange("CONNECTING");
    const res = await fetch("/api/v1/analytics/stream", {
      method: "GET",
      headers: {
        Authorization: authHeader,
        Accept: "text/event-stream",
      },
      signal,
    });
    if (!res.ok || !res.body) {
      throw new Error(await parseApiError(res));
    }
    onStateChange("LIVE");
    const reader = res.body.getReader();
    const decoder = new TextDecoder();
    let buffer = "";

    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, { stream: true });
      const frames = buffer.split(/\r?\n\r?\n/);
      buffer = frames.pop() ?? "";
      for (const frame of frames) {
        let eventName = "message";
        const dataLines: string[] = [];
        for (const line of frame.split(/\r?\n/)) {
          if (line.startsWith("event:")) eventName = line.slice(6).trim();
          else if (line.startsWith("data:")) dataLines.push(line.slice(5).trim());
        }
        if (dataLines.length === 0) continue;
        try {
          const parsed = JSON.parse(dataLines.join("\n")) as Partial<AnalyticsStreamNotice>;
          if (eventName === "trace-ingested" || eventName === "db-updated") {
            onEvent({ ...parsed, event: eventName });
          }
        } catch {
          // ignore malformed SSE frame
        }
      }
    }
  },
};
