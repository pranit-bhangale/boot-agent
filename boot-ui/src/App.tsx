import { useEffect, useMemo, useState } from "react";
import { resolveAppSurface } from "@/app/resolveAppSurface";
import { ChatApp } from "@/apps/chat/ChatApp";
import { QueryConsoleApp } from "@/apps/query/QueryConsoleApp";
import { AccessDeniedView } from "@/components/layout/AccessDeniedView";
import { checkServiceHealth } from "@/services/healthService";
import type { ServiceHealth } from "@/types/health";

const INITIAL_HEALTH: ServiceHealth[] = [
  { id: "boot-auth", label: "Auth", port: "9000", status: "CHECKING" },
  { id: "boot-mcp", label: "MCP", port: "8081", status: "CHECKING" },
  { id: "boot-ai", label: "AI", port: "8080", status: "CHECKING" },
  { id: "boot-analytics", label: "Analytics", port: "8082", status: "CHECKING" },
];

export function App() {
  const resolution = useMemo(() => resolveAppSurface(), []);
  const [darkMode, setDarkMode] = useState(true);
  const [services, setServices] = useState<ServiceHealth[]>(INITIAL_HEALTH);

  useEffect(() => {
    document.documentElement.classList.toggle("dark", darkMode);
  }, [darkMode]);

  useEffect(() => {
    if (resolution.surface === "forbidden") {
      document.title = "403 Forbidden · boot-agent";
      return;
    }
    document.title =
      resolution.surface === "chat"
        ? "boot-agent · Chat & HITL (:3000)"
        : "boot-agent · Query Analytics & Control Plane (:5173)";
  }, [resolution.surface]);

  useEffect(() => {
    if (resolution.surface === "forbidden") return;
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
  }, [resolution.surface]);

  const toggleTheme = () => setDarkMode((prev) => !prev);

  if (resolution.surface === "forbidden") {
    return <AccessDeniedView reason={resolution.reason ?? "Access denied for this port."} />;
  }

  if (resolution.surface === "query") {
    return <QueryConsoleApp services={services} darkMode={darkMode} onToggleTheme={toggleTheme} />;
  }

  return <ChatApp services={services} darkMode={darkMode} onToggleTheme={toggleTheme} />;
}

export default App;
