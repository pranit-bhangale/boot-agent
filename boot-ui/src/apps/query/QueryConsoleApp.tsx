import { useEffect, useState } from "react";
import { Activity, LogOut, Moon, Shield, Sun } from "lucide-react";
import { AnalyticsDashboard } from "@/apps/query/AnalyticsDashboard";
import { ConsoleAuthGate, type ConsoleSession } from "@/apps/query/ConsoleAuthGate";
import { OperatorDashboard } from "@/apps/query/OperatorDashboard";
import { ServiceHealthStrip } from "@/components/layout/ServiceHealthStrip";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { adminService } from "@/services/adminService";
import { analyticsService } from "@/services/analyticsService";
import type { ServiceHealth } from "@/types/health";

const SESSION_KEY = "boot_query_console_session_v1";

function loadStoredSession(): ConsoleSession | null {
  try {
    const raw = sessionStorage.getItem(SESSION_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as ConsoleSession;
    if (!parsed.analyticsAuthHeader && !parsed.adminBearerToken) return null;
    return parsed;
  } catch {
    return null;
  }
}

interface QueryConsoleAppProps {
  services: ServiceHealth[];
  darkMode: boolean;
  onToggleTheme: () => void;
}

export function QueryConsoleApp({ services, darkMode, onToggleTheme }: QueryConsoleAppProps) {
  const [session, setSession] = useState<ConsoleSession | null>(() => loadStoredSession());
  const [verifyingStored, setVerifyingStored] = useState<boolean>(() => Boolean(loadStoredSession()));

  useEffect(() => {
    const current = loadStoredSession();
    if (!current) {
      setVerifyingStored(false);
      return;
    }
    let active = true;
    const verify = async () => {
      try {
        if (current.analyticsAuthHeader) {
          await analyticsService.fetchSummary(current.analyticsAuthHeader);
        } else if (current.adminBearerToken) {
          await adminService.fetchSnapshot(current.adminBearerToken);
        }
        if (active) setSession(current);
      } catch {
        sessionStorage.removeItem(SESSION_KEY);
        if (active) setSession(null);
      } finally {
        if (active) setVerifyingStored(false);
      }
    };
    void verify();
    return () => {
      active = false;
    };
  }, []);

  function handleAuthenticated(next: ConsoleSession) {
    sessionStorage.setItem(SESSION_KEY, JSON.stringify(next));
    setSession(next);
  }

  function handleSignOut() {
    sessionStorage.removeItem(SESSION_KEY);
    setSession(null);
  }

  if (verifyingStored) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-background text-xs text-muted-foreground">
        Verifying administrator session…
      </div>
    );
  }

  if (!session) {
    return <ConsoleAuthGate onAuthenticated={handleAuthenticated} />;
  }

  const defaultTab = session.analyticsAuthHeader ? "analytics" : "operator";

  return (
    <div className="min-h-screen bg-background text-foreground">
      <header className="sticky top-0 z-20 border-b border-border bg-card/85 backdrop-blur">
        <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-3 px-4 py-2.5">
          <div className="flex items-center gap-3">
            <div className="flex size-8 items-center justify-center rounded-lg border border-primary/30 bg-primary/10 text-primary">
              <Activity className="size-4" />
            </div>
            <div>
              <div className="flex items-center gap-2">
                <h1 className="text-sm font-semibold tracking-tight">boot-agent Query &amp; Observability Console</h1>
                <Badge variant="success" className="text-[10px]">
                  Authenticated
                </Badge>
              </div>
              <p className="text-[11px] text-muted-foreground">
                Conversation Analytics · Live Stream · Operations Overview
              </p>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <ServiceHealthStrip services={services} />
            <Button variant="outline" size="sm" onClick={handleSignOut}>
              <LogOut className="size-3.5" />
              Sign Out
            </Button>
            <Button variant="outline" size="icon" onClick={onToggleTheme} aria-label="Toggle theme">
              {darkMode ? <Sun className="size-3.5" /> : <Moon className="size-3.5" />}
            </Button>
          </div>
        </div>
      </header>

      <main className="mx-auto max-w-7xl px-4 py-5">
        <Tabs defaultValue={defaultTab}>
          <TabsList className="mb-4">
            <TabsTrigger value="analytics">
              <Activity className="size-4" />
              Query Analytics
            </TabsTrigger>
            <TabsTrigger value="operator">
              <Shield className="size-4" />
              Operator &amp; MCP
            </TabsTrigger>
          </TabsList>

          <TabsContent value="analytics">
            <AnalyticsDashboard
              initialAuthHeader={session.analyticsAuthHeader}
              onAuthInvalid={handleSignOut}
            />
          </TabsContent>
          <TabsContent value="operator">
            <OperatorDashboard
              initialToken={session.adminBearerToken}
              onAuthInvalid={handleSignOut}
            />
          </TabsContent>
        </Tabs>
      </main>
    </div>
  );
}
