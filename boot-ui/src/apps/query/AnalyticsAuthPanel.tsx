import { Database, Pause, Play, RefreshCw } from "lucide-react";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";

interface AnalyticsAuthPanelProps {
  authMode: "oauth2" | "basic" | "bearer";
  username: string;
  secret: string;
  bearerToken: string;
  connected: boolean;
  loading: boolean;
  paused: boolean;
  pollIntervalMs: number;
  streamState: "CONNECTING" | "LIVE" | "RECONNECTING" | "DISCONNECTED";
  liveFeedText: string;
  lastUpdated: string;
  error: string | null;
  onAuthModeChange: (mode: "oauth2" | "basic" | "bearer") => void;
  onUsernameChange: (val: string) => void;
  onSecretChange: (val: string) => void;
  onBearerTokenChange: (val: string) => void;
  onPollIntervalChange: (ms: number) => void;
  onTogglePause: () => void;
  onConnect: () => void;
  onRefresh: () => void;
  onDisconnect: () => void;
}

export function AnalyticsAuthPanel({
  authMode,
  username,
  secret,
  bearerToken,
  connected,
  loading,
  paused,
  pollIntervalMs,
  streamState,
  liveFeedText,
  lastUpdated,
  error,
  onAuthModeChange,
  onUsernameChange,
  onSecretChange,
  onBearerTokenChange,
  onPollIntervalChange,
  onTogglePause,
  onConnect,
  onRefresh,
  onDisconnect,
}: AnalyticsAuthPanelProps) {
  return (
    <Card className="border-border bg-card">
      <CardHeader className="pb-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <CardTitle className="flex items-center gap-2 text-sm">
              <Database className="size-4 text-primary" />
              ClickHouse Query Analytics &amp; Live Stream
            </CardTitle>
            <CardDescription className="text-xs">
              HTTP <code className="text-xs">QUERY</code> explorer over turns &amp; spans with real-time SSE ingestion feed.
            </CardDescription>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <Badge
              variant={
                streamState === "LIVE" ? "success" : streamState === "DISCONNECTED" ? "secondary" : "warning"
              }
              className="font-mono text-[11px]"
            >
              <span className="size-1.5 rounded-full bg-current" />
              {streamState === "LIVE" ? "LIVE SSE" : streamState}
            </Badge>
            {connected && (
              <>
                <select
                  value={pollIntervalMs}
                  onChange={(e) => onPollIntervalChange(Number(e.target.value))}
                  className="h-8 rounded-md border border-border bg-background px-2 text-xs text-foreground"
                  aria-label="Auto-sync interval"
                >
                  <option value={3000}>SSE + 3s Poll</option>
                  <option value={5000}>SSE + 5s Poll</option>
                  <option value={15000}>SSE + 15s Poll</option>
                  <option value={0}>SSE Only</option>
                </select>
                <Button size="sm" variant="outline" onClick={onTogglePause}>
                  {paused ? <Play className="size-3.5" /> : <Pause className="size-3.5" />}
                  {paused ? "Resume" : "Pause"}
                </Button>
                <Button size="sm" variant="outline" onClick={onRefresh} disabled={loading}>
                  <RefreshCw className="size-3.5" />
                </Button>
                <Button size="sm" variant="ghost" onClick={onDisconnect}>
                  Sign Out
                </Button>
              </>
            )}
          </div>
        </div>
      </CardHeader>

      <CardContent className="space-y-3">
        {!connected && (
          <>
            <div className="flex flex-wrap gap-2">
              <Button
                size="sm"
                variant={authMode === "oauth2" ? "default" : "outline"}
                onClick={() => onAuthModeChange("oauth2")}
              >
                OAuth 2.1
              </Button>
              <Button
                size="sm"
                variant={authMode === "basic" ? "default" : "outline"}
                onClick={() => onAuthModeChange("basic")}
              >
                Password
              </Button>
              <Button
                size="sm"
                variant={authMode === "bearer" ? "default" : "outline"}
                onClick={() => onAuthModeChange("bearer")}
              >
                Token
              </Button>
            </div>
            <div className="grid gap-3 md:grid-cols-[1fr_1fr_auto]">
              {authMode === "bearer" ? (
                <Input
                  type="password"
                  value={bearerToken}
                  onChange={(e) => onBearerTokenChange(e.target.value)}
                  placeholder="eyJhbGciOiJSUzI1NiIs..."
                  className="md:col-span-2"
                />
              ) : (
                <>
                  <Input
                    value={username}
                    onChange={(e) => onUsernameChange(e.target.value)}
                    placeholder="Client ID / Username"
                  />
                  <Input
                    type="password"
                    value={secret}
                    onChange={(e) => onSecretChange(e.target.value)}
                    placeholder="Secret / Password"
                  />
                </>
              )}
              <Button onClick={onConnect} disabled={loading}>
                Connect &amp; Query
              </Button>
            </div>
          </>
        )}

        {connected && (
          <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-border/80 bg-[#07070b] px-3 py-2 text-xs">
            <div className="flex items-center gap-2 overflow-hidden">
              <Badge variant="outline" className="shrink-0 font-mono text-[10px] text-sky-400">
                LIVE FEED
              </Badge>
              <span className="truncate text-muted-foreground">{liveFeedText}</span>
            </div>
            <span className="shrink-0 font-mono text-[11px] text-muted-foreground">{lastUpdated}</span>
          </div>
        )}

        {error && (
          <Alert variant="destructive">
            <AlertTitle>Analytics Error</AlertTitle>
            <AlertDescription>{error}</AlertDescription>
          </Alert>
        )}
      </CardContent>
    </Card>
  );
}
