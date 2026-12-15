export type AppSurface = "chat" | "query" | "forbidden";

export interface SurfaceResolution {
  surface: AppSurface;
  reason?: string;
}

function requestsQueryRoute(pathname: string, queryParam: string | null): boolean {
  return (
    queryParam === "query" ||
    pathname.startsWith("/analytics") ||
    pathname.startsWith("/query") ||
    pathname.startsWith("/operator")
  );
}

function requestsChatRoute(pathname: string, queryParam: string | null): boolean {
  return queryParam === "chat" || pathname.startsWith("/chat");
}

export function resolveAppSurface(): SurfaceResolution {
  const envSurface = import.meta.env.VITE_APP_SURFACE;
  const port = window.location.port;
  const pathname = window.location.pathname.toLowerCase();
  const querySurface = new URLSearchParams(window.location.search).get("app");

  const lockedChat = envSurface === "chat" || port === "3000";
  if (lockedChat) {
    if (requestsQueryRoute(pathname, querySurface)) {
      return {
        surface: "forbidden",
        reason:
          "403 Forbidden: Port 3000 is strictly isolated to the Chat UI and cannot access Query Analytics or Operator Admin.",
      };
    }
    return { surface: "chat" };
  }

  const lockedQuery = envSurface === "query" || port === "5173";
  if (lockedQuery) {
    if (requestsChatRoute(pathname, querySurface)) {
      return {
        surface: "forbidden",
        reason:
          "403 Forbidden: Port 5173 is strictly isolated to the authenticated Query & Operator Console. Use port 3000 for Chat.",
      };
    }
    return { surface: "query" };
  }

  if (requestsQueryRoute(pathname, querySurface)) {
    return { surface: "query" };
  }
  return { surface: "chat" };
}
