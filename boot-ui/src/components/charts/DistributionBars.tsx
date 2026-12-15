import type { AnalyticsSummary, ConversationLogEntry } from "@/types/analytics";

interface DistributionBarsProps {
  summary: AnalyticsSummary | null;
  logs: ConversationLogEntry[];
}

export function DistributionBars({ summary, logs }: DistributionBarsProps) {
  const counts = new Map<string, { label: string; count: number; color: string }>();

  for (const row of logs) {
    const model = row.model || "unknown";
    const modelKey = `model:${model}`;
    const existingModel = counts.get(modelKey);
    counts.set(modelKey, {
      label: `Model · ${model}`,
      count: (existingModel?.count ?? 0) + 1,
      color: "bg-sky-400",
    });

    for (const tool of row.toolsCalled ?? []) {
      const toolKey = `tool:${tool}`;
      const existingTool = counts.get(toolKey);
      counts.set(toolKey, {
        label: `Tool · ${tool}`,
        count: (existingTool?.count ?? 0) + 1,
        color: "bg-emerald-400",
      });
    }
  }

  const ranked = [...counts.values()].sort((a, b) => b.count - a.count).slice(0, 6);
  const maxCount = Math.max(1, ...ranked.map((item) => item.count));

  const total = summary?.totalTurns ?? 0;
  const blocked = summary?.blockedTurns ?? 0;
  const aborted = summary?.abortedTurns ?? 0;
  const completed = Math.max(0, total - blocked - aborted);
  const safeDenom = Math.max(1, total);

  return (
    <div className="space-y-5">
      <div className="space-y-2">
        <div className="flex items-center justify-between text-xs">
          <span className="font-medium text-foreground">Turn Outcome Distribution</span>
          <span className="font-mono text-[11px] text-muted-foreground">{total} total</span>
        </div>
        <div className="flex h-2.5 w-full overflow-hidden rounded-full bg-secondary">
          <div
            className="bg-emerald-400 transition-all"
            style={{ width: `${((completed / safeDenom) * 100).toFixed(1)}%` }}
            title={`Completed: ${completed}`}
          />
          <div
            className="bg-amber-400 transition-all"
            style={{ width: `${((blocked / safeDenom) * 100).toFixed(1)}%` }}
            title={`Guardrail Blocked: ${blocked}`}
          />
          <div
            className="bg-rose-400 transition-all"
            style={{ width: `${((aborted / safeDenom) * 100).toFixed(1)}%` }}
            title={`HITL Aborted: ${aborted}`}
          />
        </div>
        <div className="flex flex-wrap gap-3 text-[11px] text-muted-foreground">
          <span className="inline-flex items-center gap-1.5">
            <span className="size-2 rounded-full bg-emerald-400" />
            Completed ({completed})
          </span>
          <span className="inline-flex items-center gap-1.5">
            <span className="size-2 rounded-full bg-amber-400" />
            Blocked ({blocked})
          </span>
          <span className="inline-flex items-center gap-1.5">
            <span className="size-2 rounded-full bg-rose-400" />
            Aborted ({aborted})
          </span>
        </div>
      </div>

      <div className="space-y-2.5">
        <div className="flex items-center justify-between text-xs">
          <span className="font-medium text-foreground">Models &amp; Tools (Loaded Window)</span>
          <span className="font-mono text-[11px] text-muted-foreground">{logs.length} turns</span>
        </div>
        {ranked.length === 0 ? (
          <p className="text-xs text-muted-foreground">No model or tool invocations in the current window.</p>
        ) : (
          <div className="space-y-2.5">
            {ranked.map((item) => (
              <div key={item.label} className="space-y-1 text-xs">
                <div className="flex items-center justify-between gap-2">
                  <span className="truncate font-mono text-[11px] text-zinc-300" title={item.label}>
                    {item.label}
                  </span>
                  <span className="font-mono text-[11px] text-muted-foreground tabular-nums">{item.count}</span>
                </div>
                <div className="h-1.5 w-full overflow-hidden rounded-full bg-secondary">
                  <div
                    className={`h-full rounded-full ${item.color} transition-all`}
                    style={{ width: `${((item.count / maxCount) * 100).toFixed(1)}%` }}
                  />
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
}
