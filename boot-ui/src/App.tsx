import { useEffect, useState } from "react";
import { Activity, Bot, Moon, Shield, Sun } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { AnalyticsWorkspace } from "@/features/analytics/AnalyticsWorkspace";
import { ChatWorkspace } from "@/features/chat/ChatWorkspace";
import { OperatorWorkspace } from "@/features/operator/OperatorWorkspace";
import { checkServiceHealth, type ServiceHealth } from "@/lib/api";

const INITIAL_HEALTH: ServiceHealth[] = [
  { id: "boot-auth", label: "Auth", port: "9000", status: "CHECKING" },
  { id: "boot-mcp", label: "MCP", port: "8081", status: "CHECKING" },
  { id: "boot-ai", label: "AI", port: "8080", status: "CHECKING" },
  { id: "boot-analytics", label: "Analytics", port: "8082", status: "CHECKING" },
];

export function App() {
  const [darkMode, setDarkMode] = useState(true);
  const [services, setServices] = useState<ServiceHealth[]>(INITIAL_HEALTH);
  const [activeConversationId, setActiveConversationId] = useState<string | null>(null);

  useEffect(() => {
    document.documentElement.classList.toggle("dark", darkMode);
  }, [darkMode]);

  useEffect(() => {
    let active = true;
    const poll = async () => {
      const results = await Promise.all(
        INITIAL_HEALTH.map(async (srv) => ({
          ...srv,
          status: await checkServiceHealth(srv.id),
        }))
      );
      if (active) setServices(results);
    };
    void poll();
    const id = window.setInterval(() => void poll(), 15000);
    return () => {
      active = false;
      window.clearInterval(id);
    };
  }, []);

  return (
    <div className="min-h-screen bg-background text-foreground">
      <header className="sticky top-0 z-20 border-b bg-background/90 backdrop-blur">
        <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-3 px-4 py-3">
          <div className="flex items-center gap-3">
            <div className="flex size-9 items-center justify-center rounded-lg border bg-primary/10 text-primary">
              <Shield className="size-5" />
            </div>
            <div>
              <h1 className="text-base font-semibold tracking-tight">boot-agent Control Plane</h1>
              <p className="text-xs text-muted-foreground">
                Spring AI 2.1 · OAuth 2.1 · 4-Phase Guardrails · Persisted HITL
              </p>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            {services.map((srv) => (
              <Badge
                key={srv.id}
                variant={
                  srv.status === "UP"
                    ? "success"
                    : srv.status === "DOWN"
                      ? "destructive"
                      : "secondary"
                }
              >
                <span className="size-1.5 rounded-full bg-current" />
                {srv.label} :{srv.port}
              </Badge>
            ))}
            <Button
              variant="outline"
              size="icon"
              onClick={() => setDarkMode((prev) => !prev)}
              aria-label="Toggle theme"
            >
              {darkMode ? <Sun className="size-4" /> : <Moon className="size-4" />}
            </Button>
          </div>
        </div>
      </header>

      <main className="mx-auto max-w-7xl px-4 py-6">
        <Tabs defaultValue="chat">
          <TabsList>
            <TabsTrigger value="chat">
              <Bot className="size-4" />
              Chat &amp; HITL
            </TabsTrigger>
            <TabsTrigger value="operator">
              <Shield className="size-4" />
              Operator &amp; MCP
            </TabsTrigger>
            <TabsTrigger value="analytics">
              <Activity className="size-4" />
              Analytics &amp; Traces
            </TabsTrigger>
          </TabsList>

          <TabsContent value="chat">
            <ChatWorkspace onSessionChange={setActiveConversationId} />
          </TabsContent>
          <TabsContent value="operator">
            <OperatorWorkspace activeConversationId={activeConversationId} />
          </TabsContent>
          <TabsContent value="analytics">
            <AnalyticsWorkspace />
          </TabsContent>
        </Tabs>
      </main>
    </div>
  );
}

export default App;
