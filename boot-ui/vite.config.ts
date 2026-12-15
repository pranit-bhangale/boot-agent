import path from "node:path";
import tailwindcss from "@tailwindcss/vite";
import react from "@vitejs/plugin-react";
import { defineConfig } from "vite";

const AUTH_URL = process.env.VITE_AUTH_URL ?? "http://localhost:9000";
const AI_URL = process.env.VITE_AI_URL ?? "http://localhost:8080";
const MCP_URL = process.env.VITE_MCP_URL ?? "http://localhost:8081";
const ANALYTICS_URL = process.env.VITE_ANALYTICS_URL ?? "http://localhost:8082";

export default defineConfig({
  devtools: {
    apply: "serve",
  },
  plugins: [react(), tailwindcss()],
  resolve: {
    alias: {
      "@": path.resolve(import.meta.dirname, "./src"),
    },
  },
  server: {
    port: 5173,
    proxy: {
      "/api/v1/chat": { target: AI_URL, changeOrigin: true },
      "/api/v1/admin": { target: AI_URL, changeOrigin: true },
      "/api/v1/analytics": { target: ANALYTICS_URL, changeOrigin: true },
      "/oauth2": { target: AUTH_URL, changeOrigin: true },
      "/.well-known": { target: AUTH_URL, changeOrigin: true },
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
    },
  },
});
