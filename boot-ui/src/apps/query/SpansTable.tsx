import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import type { SpanLogEntry } from "@/types/analytics";

interface SpansTableProps {
  spans: SpanLogEntry[];
  totalCount: number;
  offset: number;
  limit: number;
  onPageChange: (nextOffset: number) => void;
  onSelectTrace: (traceId: string) => void;
}

function formatTime(iso?: string): string {
  if (!iso) return "--";
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? iso : d.toLocaleString();
}

export function SpansTable({
  spans,
  totalCount,
  offset,
  limit,
  onPageChange,
  onSelectTrace,
}: SpansTableProps) {
  const start = totalCount === 0 ? 0 : offset + 1;
  const end = Math.min(offset + spans.length, totalCount);

  return (
    <div className="space-y-3">
      <div className="overflow-x-auto rounded-lg border border-border bg-[#07070b]">
        <table className="w-full border-collapse text-left text-xs">
          <thead>
            <tr className="border-b border-border bg-white/[0.03] text-[11px] uppercase tracking-wider text-muted-foreground">
              <th className="px-3 py-2.5 whitespace-nowrap">Start Time</th>
              <th className="px-3 py-2.5">Span Type</th>
              <th className="px-3 py-2.5">Name</th>
              <th className="px-3 py-2.5">Status</th>
              <th className="px-3 py-2.5 whitespace-nowrap">Duration</th>
              <th className="px-3 py-2.5">Trace ID</th>
              <th className="px-3 py-2.5">Conversation ID</th>
              <th className="px-3 py-2.5">Attributes JSON</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-border/70">
            {spans.length === 0 ? (
              <tr>
                <td colSpan={8} className="px-4 py-8 text-center text-muted-foreground">
                  No ClickHouse span logs match the current filters.
                </td>
              </tr>
            ) : (
              spans.map((row) => {
                const ok = row.status === "COMPLETED" || row.status === "PASSED" || row.status === "APPROVED";
                return (
                  <tr key={`${row.traceId}-${row.spanId}`} className="transition-colors hover:bg-white/[0.025]">
                    <td className="px-3 py-2.5 font-mono text-[11px] whitespace-nowrap text-zinc-300">
                      {formatTime(row.startTime)}
                    </td>
                    <td className="px-3 py-2.5">
                      <Badge variant="outline" className="font-mono text-[10px]">
                        {row.spanType}
                      </Badge>
                    </td>
                    <td className="px-3 py-2.5 font-mono text-[11px] text-foreground">{row.name}</td>
                    <td className="px-3 py-2.5">
                      <Badge variant={ok ? "success" : "warning"}>{row.status}</Badge>
                    </td>
                    <td className="px-3 py-2.5 font-mono text-[11px] whitespace-nowrap tabular-nums text-amber-300">
                      {row.durationMs} ms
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
                    <td className="px-3 py-2.5 font-mono text-[11px] text-muted-foreground">
                      {row.conversationId}
                    </td>
                    <td className="max-w-64 px-3 py-2.5">
                      <div className="truncate font-mono text-[11px] text-zinc-400" title={row.attributesJson || "{}"}>
                        {row.attributesJson || "{}"}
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
            disabled={offset + spans.length >= totalCount}
            onClick={() => onPageChange(offset + limit)}
          >
            Next
          </Button>
        </div>
      </div>
    </div>
  );
}
