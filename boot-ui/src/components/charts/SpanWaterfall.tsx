import { Badge } from "@/components/ui/badge";
import type { SpanView } from "@/types/analytics";

const SPAN_COLORS: Record<string, string> = {
  CHAT_TURN: "bg-sky-400",
  GUARDRAIL_CHECK: "bg-amber-400",
  LLM_CALL: "bg-violet-400",
  HITL_DECISION: "bg-orange-400",
  TOOL_EXECUTION: "bg-emerald-400",
};

export function SpanWaterfall({ spans, totalDurationMs }: { spans: SpanView[]; totalDurationMs: number }) {
  if (spans.length === 0) {
    return <p className="text-xs text-muted-foreground">No child spans recorded for this trace.</p>;
  }

  const maxMs = Math.max(1, totalDurationMs, ...spans.map((s) => s.durationMs || 0));

  return (
    <div className="space-y-2">
      {spans.map((span) => {
        const pct = Math.max(3, Math.min(100, (span.durationMs / maxMs) * 100));
        const barColor = SPAN_COLORS[span.spanType] ?? "bg-sky-400";
        const okStatus = span.status === "PASSED" || span.status === "APPROVED" || span.status === "COMPLETED";

        return (
          <div key={span.spanId} className="rounded-lg border border-border bg-[#07070b] p-3 text-xs">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <span className="font-mono font-medium text-foreground">{span.name}</span>
                <Badge variant="outline" className="text-[10px]">
                  {span.spanType}
                </Badge>
              </div>
              <div className="flex items-center gap-2">
                <Badge variant={okStatus ? "success" : "warning"}>{span.status}</Badge>
                <span className="font-mono text-[11px] text-muted-foreground tabular-nums">{span.durationMs} ms</span>
              </div>
            </div>
            <div className="mt-2 h-1.5 w-full overflow-hidden rounded-full bg-secondary">
              <div className={`h-full rounded-full ${barColor}`} style={{ width: `${pct.toFixed(1)}%` }} />
            </div>
            {span.attributesJson && span.attributesJson !== "{}" && (
              <pre className="mt-2 max-h-28 overflow-auto rounded border border-border/60 bg-black/50 p-2 font-mono text-[11px] text-zinc-400">
                {span.attributesJson}
              </pre>
            )}
          </div>
        );
      })}
    </div>
  );
}
