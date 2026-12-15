import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import type { ConversationLogEntry } from "@/types/analytics";

interface LogsTableProps {
  logs: ConversationLogEntry[];
  totalCount: number;
  offset: number;
  limit: number;
  onPageChange: (nextOffset: number) => void;
  onSelectTrace: (traceId: string) => void;
  onFilterConversation: (conversationId: string) => void;
}

function formatTime(iso?: string): string {
  if (!iso) return "--";
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? iso : d.toLocaleString();
}

export function LogsTable({
  logs,
  totalCount,
  offset,
  limit,
  onPageChange,
  onSelectTrace,
  onFilterConversation,
}: LogsTableProps) {
  const start = totalCount === 0 ? 0 : offset + 1;
  const end = Math.min(offset + logs.length, totalCount);

  return (
    <div className="space-y-3">
      <div className="overflow-x-auto rounded-lg border border-border bg-[#07070b]">
        <table className="w-full border-collapse text-left text-xs">
          <thead>
            <tr className="border-b border-border bg-white/[0.03] text-[11px] uppercase tracking-wider text-muted-foreground">
              <th className="px-3 py-2.5 whitespace-nowrap">Timestamp</th>
              <th className="px-3 py-2.5">Status</th>
              <th className="px-3 py-2.5">Conversation / Turn</th>
              <th className="px-3 py-2.5">Trace ID</th>
              <th className="px-3 py-2.5">Model &amp; Channel</th>
              <th className="px-3 py-2.5 whitespace-nowrap">Tokens (P+C=T)</th>
              <th className="px-3 py-2.5 whitespace-nowrap">Latency</th>
              <th className="px-3 py-2.5">Tools &amp; Safety</th>
              <th className="px-3 py-2.5">Prompt / Response</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-border/70">
            {logs.length === 0 ? (
              <tr>
                <td colSpan={9} className="px-4 py-8 text-center text-muted-foreground">
                  No ClickHouse conversation turn logs match the current filters.
                </td>
              </tr>
            ) : (
              logs.map((row) => {
                const isDanger = row.abortedByHuman || row.finalStatus === "ERROR";
                const isWarn = row.blockedByGuardrail;
                return (
                  <tr key={row.traceId} className="transition-colors hover:bg-white/[0.025]">
                    <td className="px-3 py-2.5 font-mono text-[11px] whitespace-nowrap text-zinc-300">
                      {formatTime(row.timestamp)}
                    </td>
                    <td className="px-3 py-2.5">
                      <Badge variant={isDanger ? "destructive" : isWarn ? "warning" : "success"}>
                        {row.finalStatus}
                      </Badge>
                    </td>
                    <td className="px-3 py-2.5">
                      <button
                        type="button"
                        onClick={() => onFilterConversation(row.conversationId)}
                        className="font-mono text-[11px] text-sky-400 underline decoration-sky-400/40 underline-offset-2 hover:text-sky-300"
                      >
                        {row.conversationId}
                      </button>
                      <div className="text-[11px] text-muted-foreground">Turn #{row.turnSequence}</div>
                    </td>
                    <td className="px-3 py-2.5">
                      <button
                        type="button"
                        onClick={() => onSelectTrace(row.traceId)}
                        className="font-mono text-[11px] text-sky-400 underline decoration-sky-400/40 underline-offset-2 hover:text-sky-300"
                      >
                        {row.traceId}
                      </button>
                    </td>
                    <td className="px-3 py-2.5">
                      <div className="max-w-44 truncate text-zinc-200" title={row.model || "--"}>
                        {row.model || "--"}
                      </div>
                      <Badge variant="outline" className="mt-1 text-[10px]">
                        {row.channel || "REST"}
                      </Badge>
                    </td>
                    <td className="px-3 py-2.5 font-mono text-[11px] whitespace-nowrap tabular-nums">
                      {row.promptTokens} + {row.completionTokens} ={" "}
                      <strong className="text-foreground">{row.totalTokens}</strong>
                    </td>
                    <td className="px-3 py-2.5 font-mono text-[11px] whitespace-nowrap tabular-nums text-amber-300">
                      {row.durationMs} ms
                    </td>
                    <td className="px-3 py-2.5">
                      <div className="flex flex-wrap gap-1">
                        {row.blockedByGuardrail && (
                          <Badge variant="warning" className="text-[10px]">
                            Guardrail Blocked
                          </Badge>
                        )}
                        {row.abortedByHuman && (
                          <Badge variant="destructive" className="text-[10px]">
                            HITL Abort
                          </Badge>
                        )}
                        {row.toolsCalled.map((tool, i) => (
                          <Badge key={`${tool}-${i}`} variant="secondary" className="font-mono text-[10px]">
                            {tool}
                          </Badge>
                        ))}
                        {!row.blockedByGuardrail && !row.abortedByHuman && row.toolsCalled.length === 0 && (
                          <span className="text-muted-foreground">none</span>
                        )}
                      </div>
                    </td>
                    <td className="max-w-64 px-3 py-2.5">
                      <div className="truncate text-zinc-200" title={row.userPrompt || ""}>
                        <span className="text-muted-foreground">U:</span> {row.userPrompt || "--"}
                      </div>
                      <div className="truncate text-muted-foreground" title={row.finalResponse || ""}>
                        <span>A:</span> {row.finalResponse || "--"}
                      </div>
                    </td>
                  </tr>
                );
              })
            )}
          </tbody>
        </table>
      </div>

      <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-muted-foreground">
        <span className="font-mono">
          Showing {start}-{end} of {totalCount.toLocaleString()}
        </span>
        <div className="flex gap-2">
          <Button
            size="sm"
            variant="outline"
            disabled={offset <= 0}
            onClick={() => onPageChange(Math.max(0, offset - limit))}
          >
            Previous
          </Button>
          <Button
            size="sm"
            variant="outline"
            disabled={offset + logs.length >= totalCount}
            onClick={() => onPageChange(offset + limit)}
          >
            Next
          </Button>
        </div>
      </div>
    </div>
  );
}
