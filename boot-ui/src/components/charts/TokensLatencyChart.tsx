import { useState } from "react";
import type { ConversationLogEntry } from "@/types/analytics";

interface TokensLatencyChartProps {
  logs: ConversationLogEntry[];
  onSelectTrace?: (traceId: string) => void;
}

export function TokensLatencyChart({ logs, onSelectTrace }: TokensLatencyChartProps) {
  const [hoveredIdx, setHoveredIdx] = useState<number | null>(null);
  const items = [...logs].slice(0, 24).reverse();

  if (items.length === 0) {
    return (
      <div className="flex h-56 items-center justify-center rounded-lg border border-dashed border-border text-xs text-muted-foreground">
        No turns in the current query window to plot.
      </div>
    );
  }

  const width = 760;
  const height = 230;
  const padL = 48;
  const padR = 52;
  const padT = 18;
  const padB = 28;
  const plotW = width - padL - padR;
  const plotH = height - padT - padB;

  const maxTokens = Math.max(10, ...items.map((item) => item.totalTokens || 0));
  const maxLatency = Math.max(50, ...items.map((item) => item.durationMs || 0));
  const step = plotW / items.length;
  const barW = Math.max(8, Math.min(28, step * 0.56));

  const linePoints = items.map((item, idx) => {
    const x = padL + step * idx + step / 2;
    const y = padT + plotH - ((item.durationMs || 0) / maxLatency) * plotH;
    return `${x.toFixed(1)},${y.toFixed(1)}`;
  });

  const gridSteps = [0.25, 0.5, 0.75, 1];
  const hovered = hoveredIdx !== null ? items[hoveredIdx] : null;

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
        <div className="flex flex-wrap items-center gap-3 text-muted-foreground">
          <span className="inline-flex items-center gap-1.5">
            <span className="size-2 rounded-sm bg-sky-400" />
            Prompt Tokens
          </span>
          <span className="inline-flex items-center gap-1.5">
            <span className="size-2 rounded-sm bg-emerald-400" />
            Completion Tokens
          </span>
          <span className="inline-flex items-center gap-1.5">
            <span className="h-0.5 w-3 bg-amber-400" />
            Latency (ms)
          </span>
        </div>
        {hovered ? (
          <div className="font-mono text-[11px] text-zinc-200">
            Turn #{hovered.turnSequence} · {hovered.promptTokens}+{hovered.completionTokens}={hovered.totalTokens} tok ·{" "}
            {hovered.durationMs} ms
          </div>
        ) : (
          <div className="text-[11px] text-muted-foreground">Hover or click any bar to inspect trace</div>
        )}
      </div>

      <div className="w-full overflow-hidden rounded-lg border border-border/70 bg-[#07070b] p-2">
        <svg viewBox={`0 0 ${width} ${height}`} className="h-56 w-full select-none">
          {gridSteps.map((fraction) => {
            const y = padT + plotH - fraction * plotH;
            return (
              <line
                key={fraction}
                x1={padL}
                y1={y}
                x2={width - padR}
                y2={y}
                stroke="#1c1c28"
                strokeDasharray="3 3"
              />
            );
          })}

          <line x1={padL} y1={padT} x2={padL} y2={padT + plotH} stroke="#272736" />
          <line x1={padL} y1={padT + plotH} x2={width - padR} y2={padT + plotH} stroke="#272736" />

          <text x={6} y={padT + 9} fill="#8e92a4" fontSize="10" fontFamily="monospace">
            {maxTokens}t
          </text>
          <text x={6} y={padT + plotH / 2 + 4} fill="#5c6072" fontSize="10" fontFamily="monospace">
            {Math.round(maxTokens / 2)}t
          </text>
          <text x={14} y={padT + plotH} fill="#5c6072" fontSize="10" fontFamily="monospace">
            0
          </text>
          <text x={width - padR + 6} y={padT + 9} fill="#fbbf24" fontSize="10" fontFamily="monospace">
            {maxLatency}ms
          </text>

          {items.map((item, idx) => {
            const xCenter = padL + step * idx + step / 2;
            const pTok = item.promptTokens || 0;
            const cTok = item.completionTokens || 0;
            const pH = (pTok / maxTokens) * plotH;
            const cH = (cTok / maxTokens) * plotH;
            const xBar = xCenter - barW / 2;
            const yCompletion = padT + plotH - cH;
            const yPrompt = yCompletion - pH;
            const latY = padT + plotH - ((item.durationMs || 0) / maxLatency) * plotH;
            const isActive = hoveredIdx === idx;

            return (
              <g
                key={item.traceId}
                className="cursor-pointer"
                onMouseEnter={() => setHoveredIdx(idx)}
                onMouseLeave={() => setHoveredIdx(null)}
                onClick={() => onSelectTrace?.(item.traceId)}
              >
                <rect
                  x={xBar - 4}
                  y={padT}
                  width={barW + 8}
                  height={plotH}
                  fill={isActive ? "rgba(56, 189, 248, 0.08)" : "transparent"}
                  rx="4"
                />
                <rect
                  x={xBar}
                  y={yPrompt}
                  width={barW}
                  height={Math.max(0, pH)}
                  fill={isActive ? "#7dd3fc" : "#38bdf8"}
                  rx="2"
                />
                <rect
                  x={xBar}
                  y={yCompletion}
                  width={barW}
                  height={Math.max(0, cH)}
                  fill={isActive ? "#6ee7b7" : "#34d399"}
                  rx="2"
                />
                <circle
                  cx={xCenter}
                  cy={latY}
                  r={isActive ? 4.5 : 3}
                  fill="#fbbf24"
                  stroke="#07070b"
                  strokeWidth="1.2"
                />
                {(items.length <= 12 || idx % 2 === 0) && (
                  <text
                    x={xCenter}
                    y={padT + plotH + 16}
                    textAnchor="middle"
                    fill="#71717a"
                    fontSize="9"
                    fontFamily="monospace"
                  >
                    #{item.turnSequence}
                  </text>
                )}
              </g>
            );
          })}

          <polyline fill="none" stroke="#fbbf24" strokeWidth="2" strokeLinejoin="round" points={linePoints.join(" ")} />
        </svg>
      </div>
    </div>
  );
}
