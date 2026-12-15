export interface AnalyticsSummary {
  totalTurns: number;
  totalTokens: number;
  blockedTurns: number;
  abortedTurns: number;
  avgDurationMs: number;
}

export interface SpanView {
  spanId: string;
  parentSpanId?: string | null;
  spanType: string;
  name: string;
  status: string;
  startTime?: string;
  endTime?: string;
  durationMs: number;
  attributesJson?: string;
}

export interface ConversationLogEntry {
  eventId?: string;
  traceId: string;
  conversationId: string;
  turnSequence: number;
  timestamp: string;
  endTime?: string;
  durationMs: number;
  channel: string;
  finalStatus: string;
  model?: string;
  llmCalls?: number;
  promptTokens: number;
  completionTokens: number;
  totalTokens: number;
  cacheReadTokens?: number;
  blockedByGuardrail: boolean;
  blockedPhase?: string;
  blockedRule?: string;
  guardrailChecks?: number;
  abortedByHuman: boolean;
  hitlMode: string;
  hitlApproved?: number;
  hitlDenied?: number;
  hitlAborted?: number;
  toolsCalled: string[];
  userPrompt?: string;
  finalResponse?: string;
  spans?: SpanView[];
}

export interface LogsQueryFilter {
  conversationId?: string;
  traceId?: string;
  channel?: string;
  finalStatus?: string;
  model?: string;
  toolName?: string;
  searchText?: string;
  blockedByGuardrail?: boolean;
  abortedByHuman?: boolean;
  from?: string;
  to?: string;
  includeSpans?: boolean;
  sortDirection?: "ASC" | "DESC";
  limit?: number;
  offset?: number;
}

export interface LogsQueryResponse {
  totalCount: number;
  limit: number;
  offset: number;
  logs: ConversationLogEntry[];
}

export interface SpanLogEntry {
  traceId: string;
  spanId: string;
  parentSpanId?: string | null;
  conversationId: string;
  spanType: string;
  name: string;
  status: string;
  startTime: string;
  endTime?: string;
  durationMs: number;
  attributesJson?: string;
}

export interface SpanLogsQueryFilter {
  conversationId?: string;
  traceId?: string;
  spanType?: string;
  status?: string;
  name?: string;
  from?: string;
  to?: string;
  sortDirection?: "ASC" | "DESC";
  limit?: number;
  offset?: number;
}

export interface SpanLogsQueryResponse {
  totalCount: number;
  limit: number;
  offset: number;
  spans: SpanLogEntry[];
}

export interface ConversationTraceView {
  traceId: string;
  conversationId: string;
  turnSequence: number;
  channel: string;
  timestamp: string;
  durationMs: number;
  finalStatus: string;
  model?: string;
  promptTokens: number;
  completionTokens: number;
  totalTokens: number;
  blockedByGuardrail: boolean;
  abortedByHuman: boolean;
  userPrompt?: string;
  finalResponse?: string;
  spans: SpanView[];
}

export interface AnalyticsStreamNotice {
  event: "trace-ingested" | "db-updated";
  traceId?: string;
  conversationId?: string;
  spanCount?: number;
  totalTokens?: number;
  timestamp?: string;
  summary?: AnalyticsSummary;
}
