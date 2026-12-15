import { ShieldAlert } from "lucide-react";
import { Button } from "@/components/ui/button";

export function AccessDeniedView({ reason }: { reason: string }) {
  return (
    <div className="flex min-h-screen items-center justify-center bg-background p-6 text-foreground">
      <div className="w-full max-w-md space-y-4 rounded-2xl border border-destructive/40 bg-card p-6 shadow-2xl">
        <div className="flex items-center gap-3 text-destructive">
          <div className="flex size-10 items-center justify-center rounded-xl border border-destructive/30 bg-destructive/10">
            <ShieldAlert className="size-5" />
          </div>
          <div>
            <p className="font-mono text-xs uppercase tracking-wider">HTTP 403 · Access Denied</p>
            <h1 className="text-base font-semibold text-foreground">Port Surface Policy Blocked</h1>
          </div>
        </div>
        <p className="text-xs leading-relaxed text-muted-foreground">{reason}</p>
        <Button variant="outline" size="sm" onClick={() => window.location.assign("/")}>
          Return to Allowed Home
        </Button>
      </div>
    </div>
  );
}
