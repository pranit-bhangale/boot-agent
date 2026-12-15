import path from "node:path";
import tailwindcss from "@tailwindcss/vite";
import react from "@vitejs/plugin-react";
import { defineConfig, type Plugin, type ProxyOptions } from "vite";

const AUTH_URL = process.env.VITE_AUTH_URL ?? "http://localhost:9000";
const AI_URL = process.env.VITE_AI_URL ?? "http://localhost:8080";
const MCP_URL = process.env.VITE_MCP_URL ?? "http://localhost:8081";
const ANALYTICS_URL = process.env.VITE_ANALYTICS_URL ?? "http://localhost:8082";

function surfaceIsolationPlugin(blockedPrefixes: string[], reason: string): Plugin {
  return {
    name: "boot-ui-surface-isolation",
    configureServer(server) {
      server.middlewares.use((req, res, next) => {
        const rawUrl = req.url ?? "/";
        const pathname = rawUrl.split("?")[0] ?? "/";
        const blocked = blockedPrefixes.some(
          (prefix) => pathname === prefix || pathname.startsWith(`${prefix}/`)
        );
        if (blocked) {
          res.statusCode = 403;
          res.setHeader("Content-Type", "application/json");
          res.end(JSON.stringify({ status: 403, error: "Forbidden", detail: reason }));
          return;
        }
        next();
      });
    },
  };
}

export default defineConfig(({ mode }) => {
  const isChatMode = mode === "chat";
  const defaultPort = isChatMode ? 3000 : 5173;
  const port = Number(process.env.VITE_PORT ?? defaultPort);

  const healthProxy: Record<string, ProxyOptions> = {
    "/health/boot-auth": {
      target: AUTH_URL,
      changeOrigin: true,
      rewrite: () => "/actuator/health",
    },
    "/health/boot-mcp": {
      target: MCP_URL,
      changeOrigin: true,
      rewrite: () => "/actuator/health",
    },
    "/health/boot-ai": {
      target: AI_URL,
      changeOrigin: true,
      rewrite: () => "/actuator/health",
    },
    "/health/boot-analytics": {
      target: ANALYTICS_URL,
      changeOrigin: true,
      rewrite: () => "/actuator/health",
    },
  };

  const proxy: Record<string, ProxyOptions> = isChatMode
    ? {
        "/api/v1/chat": { target: AI_URL, changeOrigin: true },
        ...healthProxy,
      }
    : {
        "/api/v1/admin": { target: AI_URL, changeOrigin: true },
        "/api/v1/analytics": { target: ANALYTICS_URL, changeOrigin: true },
        "/oauth2": { target: AUTH_URL, changeOrigin: true },
        "/.well-known": { target: AUTH_URL, changeOrigin: true },
        ...healthProxy,
      };

  const isolationPlugin = isChatMode
    ? surfaceIsolationPlugin(
        ["/api/v1/admin", "/api/v1/analytics", "/oauth2", "/.well-known", "/analytics", "/query", "/operator"],
        "Port 3000 (Chat UI) cannot access Query Analytics or Operator Admin endpoints."
      )
    : surfaceIsolationPlugin(
        ["/api/v1/chat"],
        "Port 5173 (Query Console) does not expose public Chat APIs."
      );

  return {
    devtools: {
      apply: "serve",
    },
    plugins: [react(), tailwindcss(), isolationPlugin],
    resolve: {
      alias: {
        "@": path.resolve(import.meta.dirname, "./src"),
      },
    },
    server: {
      port,
      strictPort: true,
      proxy,
    },
  };
});
