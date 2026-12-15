export type ApprovalMode = "STRICT" | "RISK_BASED";

export interface PolicyView {
  mode: ApprovalMode;
  sessionAllowlist: string[];
}

export interface TokenStatus {
  active: boolean;
  expiresAt?: string;
  detail: string;
}

export interface McpServerStatus {
  serverName: string;
  version: string;
  reachable: boolean;
  message: string;
}

export interface McpToolEntry {
  serverName: string;
  name: string;
  description: string;
}

export interface McpResourceEntry {
  serverName: string;
  uri: string;
  name: string;
  mimeType: string;
  description: string;
}

export interface McpPromptEntry {
  serverName: string;
  name: string;
  description: string;
  argumentNames: string[];
}
