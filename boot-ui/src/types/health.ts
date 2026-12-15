export type ServiceId = "boot-auth" | "boot-mcp" | "boot-ai" | "boot-analytics";

export interface ServiceHealth {
  id: ServiceId;
  label: string;
  port: string;
  status: "UP" | "DOWN" | "CHECKING";
}
