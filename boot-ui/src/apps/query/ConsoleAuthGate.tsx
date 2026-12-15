import { useState } from "react";
import { KeyRound, Lock, ShieldCheck } from "lucide-react";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { adminService } from "@/services/adminService";
import { analyticsService } from "@/services/analyticsService";

export interface ConsoleSession {
  analyticsAuthHeader: string | null;
  adminBearerToken: string | null;
  principal: string;
  authMethod: "HTTP_BASIC" | "OAUTH2" | "BEARER";
}

interface ConsoleAuthGateProps {
  onAuthenticated: (session: ConsoleSession) => void;
}

export function ConsoleAuthGate({ onAuthenticated }: ConsoleAuthGateProps) {
  const [mode, setMode] = useState<"oauth2" | "basic" | "bearer">("basic");
  const [principal, setPrincipal] = useState("");
  const [passwordOrSecret, setPasswordOrSecret] = useState("");
  const [bearerToken, setBearerToken] = useState("");
  const [oauthTarget, setOauthTarget] = useState<"analytics" | "admin">("analytics");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setLoading(true);
    setError(null);

    try {
      if (mode === "basic") {
        const user = principal.trim();
        if (!user || !passwordOrSecret) {
          throw new Error("Admin username and password are required.");
        }
        const header = `Basic ${btoa(`${user}:${passwordOrSecret}`)}`;
        await analyticsService.fetchSummary(header);
        onAuthenticated({
          analyticsAuthHeader: header,
          adminBearerToken: null,
          principal: user,
          authMethod: "HTTP_BASIC",
        });
        return;
      }

      if (mode === "oauth2") {
        const clientId = principal.trim();
        if (!clientId || !passwordOrSecret) {
          throw new Error("OAuth2 Client ID and Client Secret are required.");
        }
        if (oauthTarget === "analytics") {
          const issued = await adminService.issueClientToken(clientId, passwordOrSecret, "analytics:read");
          const header = `Bearer ${issued.accessToken}`;
          await analyticsService.fetchSummary(header);
          onAuthenticated({
            analyticsAuthHeader: header,
            adminBearerToken: null,
            principal: clientId,
            authMethod: "OAUTH2",
          });
        } else {
          const issued = await adminService.issueClientToken(
            clientId,
            passwordOrSecret,
            "ai-admin:read ai-admin:execute"
          );
          await adminService.fetchSnapshot(issued.accessToken);
          onAuthenticated({
            analyticsAuthHeader: null,
            adminBearerToken: issued.accessToken,
            principal: clientId,
            authMethod: "OAUTH2",
          });
        }
        return;
      }

      const raw = bearerToken.trim();
      if (!raw) {
        throw new Error("Bearer JWT access token is required.");
      }
      const header = `Bearer ${raw}`;
      try {
        await analyticsService.fetchSummary(header);
        onAuthenticated({
          analyticsAuthHeader: header,
          adminBearerToken: null,
          principal: "jwt-analytics",
          authMethod: "BEARER",
        });
      } catch {
        await adminService.fetchSnapshot(raw);
        onAuthenticated({
          analyticsAuthHeader: null,
          adminBearerToken: raw,
          principal: "jwt-admin",
          authMethod: "BEARER",
        });
      }
    } catch (err) {
      setError(
        err instanceof Error
          ? err.message
          : "Authentication failed. Verify ROLE_ADMIN credentials with the backend."
      );
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="flex min-h-screen items-center justify-center bg-background p-4 text-foreground">
      <Card className="w-full max-w-md border-border bg-card shadow-2xl">
        <CardHeader className="space-y-2 border-b border-border pb-4">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2.5">
              <div className="flex size-9 items-center justify-center rounded-lg border border-primary/30 bg-primary/10 text-primary">
                <Lock className="size-4" />
              </div>
              <div>
                <CardTitle className="text-base">Query &amp; Operations Console</CardTitle>
                <CardDescription className="text-xs">Sign in to access analytics and operations</CardDescription>
              </div>
            </div>
          </div>
          <p className="text-xs text-muted-foreground">
            Enter your administrator credentials to unlock query analytics and operational controls.
          </p>
        </CardHeader>

        <CardContent className="space-y-4 pt-5">
          <div className="grid grid-cols-3 gap-1.5 rounded-lg border border-border bg-[#07070b] p-1">
            <Button
              type="button"
              size="sm"
              variant={mode === "basic" ? "default" : "ghost"}
              onClick={() => {
                setMode("basic");
                setError(null);
              }}
              className="text-xs"
            >
              Password
            </Button>
            <Button
              type="button"
              size="sm"
              variant={mode === "oauth2" ? "default" : "ghost"}
              onClick={() => {
                setMode("oauth2");
                setError(null);
              }}
              className="text-xs"
            >
              OAuth 2.1
            </Button>
            <Button
              type="button"
              size="sm"
              variant={mode === "bearer" ? "default" : "ghost"}
              onClick={() => {
                setMode("bearer");
                setError(null);
              }}
              className="text-xs"
            >
              Bearer JWT
            </Button>
          </div>

          <form className="space-y-3" onSubmit={(e) => void handleSubmit(e)}>
            {mode === "oauth2" && (
              <div className="grid grid-cols-2 gap-2 text-xs">
                <Button
                  type="button"
                  size="sm"
                  variant={oauthTarget === "analytics" ? "secondary" : "outline"}
                  onClick={() => setOauthTarget("analytics")}
                >
                  Analytics
                </Button>
                <Button
                  type="button"
                  size="sm"
                  variant={oauthTarget === "admin" ? "secondary" : "outline"}
                  onClick={() => setOauthTarget("admin")}
                >
                  Operations
                </Button>
              </div>
            )}

            {mode === "bearer" ? (
              <div className="space-y-1.5">
                <label className="text-[11px] font-medium uppercase tracking-wider text-muted-foreground">
                  Access Token
                </label>
                <Input
                  type="password"
                  value={bearerToken}
                  onChange={(e) => setBearerToken(e.target.value)}
                  placeholder="Paste access token"
                  autoComplete="off"
                  required
                />
              </div>
            ) : (
              <>
                <div className="space-y-1.5">
                  <label className="text-[11px] font-medium uppercase tracking-wider text-muted-foreground">
                    {mode === "basic" ? "Username" : "Client ID"}
                  </label>
                  <Input
                    value={principal}
                    onChange={(e) => setPrincipal(e.target.value)}
                    placeholder={mode === "basic" ? "Enter username" : "Enter client ID"}
                    autoComplete="username"
                    required
                  />
                </div>
                <div className="space-y-1.5">
                  <label className="text-[11px] font-medium uppercase tracking-wider text-muted-foreground">
                    {mode === "basic" ? "Admin Password" : "Client Secret"}
                  </label>
                  <Input
                    type="password"
                    value={passwordOrSecret}
                    onChange={(e) => setPasswordOrSecret(e.target.value)}
                    placeholder="Enter password or secret"
                    autoComplete="current-password"
                    required
                  />
                </div>
              </>
            )}

            {error && (
              <Alert variant="destructive">
                <AlertTitle>Access Denied</AlertTitle>
                <AlertDescription>{error}</AlertDescription>
              </Alert>
            )}

            <Button type="submit" disabled={loading} className="w-full">
              <KeyRound className="size-3.5" />
              {loading ? "Verifying with Backend…" : "Unlock Query Console"}
            </Button>
          </form>

          <div className="flex items-center gap-2 rounded-lg border border-border/70 bg-[#07070b] px-3 py-2 text-[11px] text-muted-foreground">
            <ShieldCheck className="size-3.5 shrink-0 text-emerald-400" />
            <span>Credentials are validated directly by Spring Security &amp; stored only in session memory.</span>
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
