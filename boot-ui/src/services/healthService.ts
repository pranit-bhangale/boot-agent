import type { ServiceId } from "@/types/health";

export async function checkServiceHealth(id: ServiceId): Promise<"UP" | "DOWN"> {
  try {
    const res = await fetch(`/health/${id}`, { method: "GET" });
    if (!res.ok) return "DOWN";
    const data = (await res.json()) as { status?: string };
    return data.status === "UP" ? "UP" : "DOWN";
  } catch {
    return "DOWN";
  }
}
