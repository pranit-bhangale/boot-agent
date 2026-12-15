import { Check, CheckCheck, ShieldAlert, X, XOctagon } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import type { ApprovalAction, ToolCallApprovalRequest } from "@/types/chat";

interface HitlApprovalCardProps {
  request: ToolCallApprovalRequest;
  nowMs: number;
  submitting: boolean;
  onDecision: (action: ApprovalAction) => void;
}

function formatSecondsRemaining(expiresAt?: string, nowMs = Date.now()): string | null {
  if (!expiresAt) return null;
  const diff = Math.max(0, Math.ceil((new Date(expiresAt).getTime() - nowMs) / 1000));
  return `${diff}s`;
}

export function HitlApprovalCard({
  request,
  nowMs,
  submitting,
  onDecision,
}: HitlApprovalCardProps) {
  const ttl = formatSecondsRemaining(request.expiresAt, nowMs);
  const isExpired = request.expiresAt ? new Date(request.expiresAt).getTime() <= nowMs : false;
  const disabled = submitting || isExpired;

  return (
    <Card className="border-amber-500/50 bg-[#120e07] py-4 shadow-lg">
      <CardHeader className="pb-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <CardTitle className="flex items-center gap-2 text-sm text-amber-300">
            <ShieldAlert className="size-4 shrink-0" />
            {request.promptMessage || `Do you want to execute the tool '${request.toolName}'?`}
          </CardTitle>
          {ttl && (
            <Badge variant={isExpired ? "destructive" : "secondary"}>
              {isExpired ? "Timed out" : `Expires in ${ttl}`}
            </Badge>
          )}
        </div>
      </CardHeader>
      <CardContent>
        <div className="flex flex-wrap gap-2">
          <Button size="sm" disabled={disabled} onClick={() => onDecision("ALLOW_ONCE")}>
            <Check className="size-3.5" />
            Allow Once
          </Button>
          <Button size="sm" variant="secondary" disabled={disabled} onClick={() => onDecision("ALLOW_SESSION")}>
            <CheckCheck className="size-3.5" />
            Allow for Session
          </Button>
          <Button size="sm" variant="outline" disabled={disabled} onClick={() => onDecision("DENY")}>
            <X className="size-3.5" />
            Deny
          </Button>
          <Button size="sm" variant="destructive" disabled={disabled} onClick={() => onDecision("ABORT")}>
            <XOctagon className="size-3.5" />
            Abort Turn
          </Button>
        </div>
      </CardContent>
    </Card>
  );
}
