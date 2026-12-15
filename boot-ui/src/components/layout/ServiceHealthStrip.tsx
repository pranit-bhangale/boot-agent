import { Badge } from "@/components/ui/badge";
import type { ServiceHealth } from "@/types/health";

export function ServiceHealthStrip({ services }: { services: ServiceHealth[] }) {
  return (
    <div className="flex flex-wrap items-center gap-1.5">
      {services.map((srv) => (
        <Badge
          key={srv.id}
          variant={srv.status === "UP" ? "success" : srv.status === "DOWN" ? "destructive" : "secondary"}
          className="font-mono text-[11px]"
        >
          <span className="size-1.5 rounded-full bg-current" />
          {srv.label}:{srv.port}
        </Badge>
      ))}
    </div>
  );
}
