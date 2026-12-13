# boot-agent

Modular-monolith Web AI Agent + MCP Server + OAuth 2.1 Authorization Server + Kafka/ClickHouse Analytics platform built with **Java 25**, **Spring Boot 4.2.0**, **Spring AI 2.1.0**, **Spring Security 7.2**, and **Spring Modulith 2.2.0-M1**.

## Architecture & Ports

| Service | Port | Security Model | Role |
| :--- | :--- | :--- | :--- |
| **`boot-authorization`** | `9000` | OAuth 2.1 / OIDC Authorization Server | Issues audience-scoped RS256 JWTs (`boot-mcp`, `boot-analytics`) via `client_credentials` |
| **`boot-mcp`** | `8081` | Stateless OAuth2 Resource Server (`aud=boot-mcp`) | Hosts `@PreAuthorize`-protected MCP tools, resources, and prompts over Streamable HTTP (`/mcp`) |
| **`boot-ai`** | `8080` | Public Web Chat API + OAuth2 JWT `/api/v1/admin/**` (`ROLE_AGENT_CLIENT`) | Public Chat UI/REST/SSE + 4-phase Guardrails + Per-conversation HITL + AOP/`ThreadLocal` JSON & Kafka tracing |
| **`boot-analytics`** | `8082` | Stateless OAuth2 Resource Server (`aud=boot-analytics`, `ROLE_ADMIN`) + HTTP Basic Admin | Consumes `boot.agent.conversation.traces` from Kafka, writes turns & parent–child spans to ClickHouse, exposes `/api/v1/analytics/**` + Actuator + OpenTelemetry |

## Infrastructure (Docker Compose: Kafka + ClickHouse + UIs)

Start Kafka, Kafka UI, ClickHouse, and ClickHouse UI:

```powershell
docker compose up -d
```

- **ClickHouse Play UI (built-in)**: `http://localhost:8123/play`
- **ClickHouse Web UI (`ch-ui`)**: `http://localhost:5521` (HTTP endpoint `http://localhost:8123`, user `analytics`, password `analytics-local-pass`, DB `boot_analytics`)
- **Kafka UI**: `http://localhost:8085` (broker `localhost:9092`)

> Note: ClickHouse native TCP is mapped to host port `9001:9000` so it never conflicts with `boot-authorization` on port `9000`.

## Running Services Locally

1. Start **`boot-authorization`** (`9000`):
   ```powershell
   cd boot-authorization
   .\gradlew.bat bootRun
   ```
2. Start **`boot-mcp`** (`8081`):
   ```powershell
   cd boot-mcp
   .\gradlew.bat bootRun
   ```
3. Start **`boot-analytics`** (`8082`):
   ```powershell
   cd boot-analytics
   .\gradlew.bat bootRun
   ```
4. Start **`boot-ai`** (`8080`):
   ```powershell
   cd boot-ai
   $env:CHAT_KEY="your-api-key"
   .\gradlew.bat bootRun
   ```
5. Open `http://localhost:8080/` or call `POST http://localhost:8080/api/v1/chat`:
   - Each completed turn writes `logs/conversations/<conversationId>/turn-XXXX-<traceId>.json` **and** publishes to Kafka `boot.agent.conversation.traces` -> persisted into `boot_analytics.agent_conversation_turns` & `boot_analytics.agent_trace_spans`.
   - Query analytics via `boot-analytics` (`GET /api/v1/analytics/summary`, `/conversations/{id}/turns`, `/traces/{traceId}`) using an `analytics-admin` OAuth2 token (`aud=boot-analytics`, `scope=analytics:read`, `roles=[ADMIN]`).
