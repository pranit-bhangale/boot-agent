import type { ReactNode } from "react";

interface KpiStatCardProps {
  label: string;
  value: string | number;
  subtitle: string;
  accent?: "default" | "cyan" | "emerald" | "amber" | "rose";
  icon?: ReactNode;
}

const ACCENT_CLASSES: Record<NonNullable<KpiStatCardProps["accent"]>, string> = {
  default: "text-foreground",
  cyan: "text-sky-400",
  emerald: "text-emerald-400",
  amber: "text-amber-400",
  rose: "text-rose-400",
};

export function KpiStatCard({ label, value, subtitle, accent = "default", icon }: KpiStatCardProps) {
  return (
    <div className="rounded-xl border border-border bg-card p-4 transition-colors hover:border-border/80">
      <div className="flex items-center justify-between gap-2">
        <span className="text-[11px] font-medium uppercase tracking-wider text-muted-foreground">{label}</span>
        {icon && <span className="text-muted-foreground/80">{icon}</span>}
      </div>
      <div className={`mt-2 text-2xl font-semibold tracking-tight tabular-nums ${ACCENT_CLASSES[accent]}`}>
        {value}
      </div>
      <p className="mt-1 text-xs text-muted-foreground">{subtitle}</p>
    </div>
  );
}
