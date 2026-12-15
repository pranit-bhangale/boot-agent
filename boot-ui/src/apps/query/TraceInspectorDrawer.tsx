import { X } from "lucide-react";
import { SpanWaterfall } from "@/components/charts/SpanWaterfall";
import { MarkdownRenderer } from "@/components/markdown/MarkdownRenderer";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import type { ConversationTraceView } from "@/types/analytics";

interface TraceInspectorDrawerProps {
  trace: ConversationTraceView | null;
  onClose: () => void;
}

export function TraceInspectorDrawer({ trace, onClose }: TraceInspectorDrawerProps) {
  if (!trace) return null;

  return (
    <div className="fixed inset-0 z-50 flex justify-end bg-black/75 backdrop-blur-xs" onClick={onClose}>
      <aside
        className="flex h-full w-full max-w-2xl flex-col overflow-y-auto border-l border-border bg-card p-5 shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-start justify-between gap-3 border-b border-border pb-4">
          <div className="space-y-1">
            <div className="flex flex-wrap items-center gap-2">
              <h2 className="text-base font-semibold">Trace Inspector</h2>
              <Badge variant={trace.blockedByGuardrail || trace.abortedByHuman ? "destructive" : "success"}>
                {trace.finalStatus}
              </Badge>
              <Badge variant="outline">{trace.channel}</Badge>
            </div>
            <p className="font-mono text-xs text-muted-foreground">
              trace={trace.traceId} · conv={trace.conversationId} · #{trace.turnSequence}
            </p>
          </div>
          <Button size="icon" variant="outline" onClick={onClose} aria-label="Close inspector">
            <X className="size-4" />
          </Button>
        </div>

        <div className="mt-4 space-y-5">
          <div className="grid grid-cols-3 gap-2.5 text-xs">
            <div className="rounded-lg border border-border bg-[#07070b] p-3">
              <span className="text-[11px] text-muted-foreground">Total Tokens</span>
              <p className="mt-1 font-mono text-sm font-semibold tabular-nums">
                {trace.totalTokens} ({trace.promptTokens}+{trace.completionTokens})
              </p>
            </div>
            <div className="rounded-lg border border-border bg-[#07070b] p-3">
              <span className="text-[11px] text-muted-foreground">Turn Latency</span>
              <p className="mt-1 font-mono text-sm font-semibold tabular-nums text-amber-300">
                {trace.durationMs} ms
              </p>
            </div>
            <div className="rounded-lg border border-border bg-[#07070b] p-3">
              <span className="text-[11px] text-muted-foreground">Model</span>
              <p className="mt-1 truncate font-mono text-xs text-zinc-200" title={trace.model || "--"}>
                {trace.model || "--"}
              </p>
            </div>
          </div>

          {trace.userPrompt && (
            <div className="space-y-1.5">
              <h3 className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">User Prompt</h3>
              <div className="rounded-lg border border-border bg-[#07070b] p-3 text-xs text-zinc-200 whitespace-pre-wrap">
                {trace.userPrompt}
              </div>
            </div>
          )}

          {trace.finalResponse && (
            <div className="space-y-1.5">
              <h3 className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">
                Assistant Response
              </h3>
              <div className="rounded-lg border border-border bg-[#07070b] p-3">
                <MarkdownRenderer content={trace.finalResponse} />
              </div>
            </div>
          )}

          <div className="space-y-2">
            <h3 className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">
              Span Waterfall ({trace.spans.length})
            </h3>
            <SpanWaterfall spans={trace.spans} totalDurationMs={trace.durationMs} />
          </div>
        </div>
      </aside>
    </div>
  );
}
