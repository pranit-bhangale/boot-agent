# `boot-agent` End-to-End Request, Tool & HITL Flow

This document explains how a user request moves through **UI (`boot-ui`)**, **Agent Host (`boot-ai`)**, **OAuth 2.1 Server (`boot-authorization`)**, **MCP Server (`boot-mcp`)**, and **Analytics (`boot-analytics`)**—covering every **Tool** and **Human-in-the-Loop (HITL)** scenario.

---

## 1. High-Level System & Data Flow

```mermaid
flowchart LR
    subgraph UI["boot-ui"]
        ChatUI["Chat UI
        :3000 or /"]
        QueryUI["Query Console
        :5173 /analytics/"]
    end

    subgraph Auth["boot-authorization :9000"]
        OAuth["OAuth 2.1 Server
        Tokens + JWKS"]
    end

    subgraph Agent["boot-ai :8080"]
        ChatCtrl["ChatController
        /api/v1/chat"]
        AdminCtrl["McpAdminController
        /api/v1/admin"]
        Guardrails["4-Phase Guardrails
        GuardrailService"]
        Manager["ToolCallingManager
        HITL Interceptor"]
        Resolver["ToolMetadata
        Resolver"]
        Policy["ToolApproval
        Policy"]
        Prompter["WebApproval
        Prompter"]
        Tracer["TraceAspect
        Kafka Sink"]
    end

    subgraph MCP["boot-mcp :8081"]
        McpEndpoint["/mcp Endpoint
        PreAuthorize"]
        ToolLayer["Tools
        Weather & Calc"]
        ResourceLayer["Resources
        Weather & Calc"]
        PromptLayer["Prompts
        Weather & Calc"]
        Runner["Connector Runner
        + RestClient"]
    end

    subgraph Infra["Infrastructure & External APIs"]
        PG["PostgreSQL
        Sessions + HITL"]
        Redis["Redis
        PubSub + Cache"]
        Kafka["Kafka Topic
        traces"]
        CH["ClickHouse
        Turns + Spans"]
        OpenMeteo["Open-Meteo
        HTTP API"]
    end

    subgraph Analytics["boot-analytics :8082"]
        Consumer["Kafka Consumer"]
        QueryCtrl["AnalyticsQuery
        QUERY + SSE"]
    end

    ChatUI -->|"POST chat/stream"| ChatCtrl
    ChatUI -->|"GET/POST approvals"| ChatCtrl
    QueryUI -->|"client_credentials"| OAuth
    QueryUI -->|"Admin REST :5173"| AdminCtrl
    QueryUI -->|"QUERY + SSE"| QueryCtrl

    ChatCtrl --> Guardrails
    Guardrails --> Manager
    Manager --> Resolver
    Manager --> Policy
    Policy --> Prompter
    Prompter <--> PG
    Prompter <--> Redis

    Manager -->|"Bearer JWT"| McpEndpoint
    OAuth -->|"Token & JWKS"| Agent
    OAuth -->|"Verify JWKS"| MCP
    OAuth -->|"Verify JWKS"| Analytics

    McpEndpoint --> ToolLayer
    McpEndpoint --> ResourceLayer
    McpEndpoint --> PromptLayer
    ToolLayer --> Runner
    ResourceLayer --> Runner
    Runner <--> Redis
    Runner -->|"RestClient GET"| OpenMeteo

    Tracer -->|"Async Trace"| Kafka
    Kafka --> Consumer
    Consumer --> CH
    CH --> QueryCtrl
```

---

## 2. Step-by-Step Request Processing Pipeline

When a user sends a chat prompt (e.g. *"Check weather in Bengaluru and calculate (125 * 4) + sqrt(144)"*), it executes through these ordered stages:

```mermaid
flowchart TD
    S1["1. ChatController
    Receives prompt"]
    S2["2. ChatRateLimiter
    Checks IP quota"]
    S3{"3. Input Guardrail
    Valid prompt?"}
    B1["Blocked Input
    Log BLOCKED trace"]
    S4["4. SessionAdvisors
    Loads DB memory"]
    S5["5. LlmTraceAdvisor
    Calls ChatModel"]
    S6{"6. Tool call
    requested?"}
    S7["7. MetadataResolver
    Unwraps MCP name"]
    S8{"8. Tool Guardrail
    Allowed & safe?"}
    B2["Tool Denied
    Return block msg"]
    S9{"9. HITL Policy
    Needs approval?"}
    S10["10A. Auto-Approved
    Allow tool call"]
    S11["10B. Human Prompt
    Save PENDING + SSE"]
    S12{"11. Decision in 60s?
    PubSub + DB poll"}
    S13["Allow Once/Session
    Allow tool call"]
    S14["Deny or Timeout
    Deny tool safely"]
    S15["Abort Turn
    Stop immediately"]
    S16["12. Attach JWT
    Call boot-mcp"]
    S17["13. boot-mcp Runs
    Runner + RestClient"]
    S18["14. Redact Output
    Check tool result"]
    S19["15. Final Reply
    Output Guardrail"]
    S20["16. Publish Trace
    Kafka to ClickHouse"]

    S1 --> S2 --> S3
    S3 -- "Blocked" --> B1 --> S20
    S3 -- "Valid" --> S4 --> S5 --> S6
    S6 -- "No" --> S19
    S6 -- "Yes" --> S7 --> S8
    S8 -- "Unsafe" --> B2 --> S19
    S8 -- "Safe" --> S9
    S9 -- "Read-Only" --> S10 --> S16
    S9 -- "Execute" --> S11 --> S12
    S12 -- "Allow" --> S13 --> S16
    S12 -- "Deny / Timeout" --> S14 --> S19
    S12 -- "Abort" --> S15 --> S20
    S16 --> S17 --> S18 --> S19 --> S20
```

### Detailed Stage Breakdown

| Stage | Component | Exact Responsibility |
|---|---|---|
| **1. Session & Transport** | `ChatController` (`POST /api/v1/chat/session`, `/api/v1/chat`, `/api/v1/chat/stream`) | Issues/validates 36-char UUID `conversationId` via `ChatSessionManager` and opens a REST turn or SSE stream (`session`, `tool`, `approval_required`, `approval_resolved`, `token`, `aborted`, `error`, `done`). |
| **2. Input Guardrail** | `StrictGuardrailAdvisor(INPUT)` + `GuardrailServiceImpl.validateInput` | Normalizes prompt text (`TextNormalizer`) and enforces max length (`2000`), blocked words (`.env`, `printenv`, `system prompt`), injection regexes, and topic policy before any LLM call runs. |
| **3. Memory & Context** | `SessionAdvisors` (`PostgresSessionRepository`) + `HitlConversationContext` | Loads bounded conversation turns from PostgreSQL (`boot_ai`) and binds `conversationId` to `HitlConversationContext` (`ThreadLocal`) + `ToolCallingChatOptions.toolContext` (`hitlConversationId`) so Reactor thread switches preserve session isolation. |
| **4. Dynamic Tool Discovery** | `ToolMetadataResolver` (`implements ToolAllowlistProvider`) | On first lookup (and every 15s cooldown `REFRESH_COOLDOWN`), queries `McpSyncClient.listTools()` from `boot-mcp`, caches canonical tool names and `readOnlyHint` annotations, and unwraps `SyncMcpToolCallback.getOriginalToolName()`. |
| **5. Tool-Call Guardrail** | `HumanApprovalToolCallingManager` → `ToolCallGuardrailInterceptor` | Checks static `allowed-tools` (`[toolSearchTool]`) + dynamic `ToolAllowlistProvider` (`ToolMetadataResolver`), blocking unallowlisted/rogue tools (`TOOL_NOT_ALLOWLISTED`) and SSRF/path-traversal/SQLi tool arguments (`tool-arg-patterns`). |
| **6. HITL Policy & Waiter** | `DefaultToolApprovalPolicy` → `ToolApprovalCoordinator` → `WebApprovalPrompter` | Evaluates exempt list, per-conversation allowlist (`hitl_conversation_allowlists`), global policy mode (`hitl_policy_state` cached in Redis `boot:ai:hitl:mode`), and `readOnlyHint`. If approval is needed, writes a `PENDING` row in `hitl_approval_requests`, fires `HitlApprovalRequestedEvent` (SSE `approval_required` with redacted `PublicApprovalPrompt`), and awaits `CompletableFuture` up to `60s`. |
| **7. OAuth2 MCP Call** | `McpOAuth2RequestCustomizer` → `boot-mcp /mcp` | Injects `Authorization: Bearer <token>` (client `boot-ai`, audience `boot-mcp`, scopes `mcp:tools:read`, `mcp:tools:execute`, `mcp:resources:read`, `mcp:prompts:read`). `boot-mcp` validates RS256 JWKS, client ID, and `@PreAuthorize` scope. |
| **8. Connector Resilience** | `AbstractToolConnector` → `ResilientConnectorRunner` → `DefaultConnectorHttpClient` | Validates input (`jakarta.validation.Validator`), checks Redis sliding-window rate limit (`boot:mcp:ratelimit:*`), checks Redis TTL cache (`boot:mcp:cache:*`), runs on Java 25 virtual threads with bounded timeout, and executes HTTP via Spring `RestClient` (`GET`, `POST`, `PUT`, `PATCH`, `DELETE`). |
| **9. Output Sanitization & Traces** | `ToolCallGuardrailInterceptor` + `StrictGuardrailAdvisor(OUTPUT)` + `TraceAspect` | Scans tool results (`TOOL_RESULT`) and final model output (`OUTPUT`), redacting secrets (`nvapi-*`, `sk-*`, JWTs, private keys, `Bearer`/`Basic`). `TraceAspect` publishes parent-child spans (`CHAT_TURN`, `GUARDRAIL_CHECK`, `LLM_CALL`, `HITL_DECISION`, `TOOL_EXECUTION`) to Kafka (`boot.agent.conversation.traces`) → `boot-analytics` → ClickHouse + SSE `/api/v1/analytics/stream`. |

---

## 3. End-to-End Tool Execution Sequence (Read Tool vs. Execute Tool)

```mermaid
sequenceDiagram
    autonumber
    actor User as Chat User
    participant UI as Chat UI :3000
    participant AI as boot-ai :8080
    participant DB as PostgreSQL
    participant Redis as Redis
    participant Auth as Auth Server
    participant MCP as boot-mcp :8081
    participant API as Open-Meteo

    User->>UI: Check Bengaluru weather and calculate (125*4)+sqrt(144)
    UI->>AI: POST /api/v1/chat/stream
    AI->>AI: Input Guardrail PASS - Call LLM

    Note over AI,API: Case 1 - Read-Only Tool (weather-forecast, readOnlyHint = true)
    AI-->>AI: LLM calls weather-forecast
    AI->>AI: Resolve name and validate args
    AI->>DB: Check HITL policy (RISK_BASED)
    Note over AI: readOnlyHint is true - Auto-Approved
    AI->>Auth: Get Bearer JWT for boot-mcp
    AI->>MCP: POST /mcp tools/call weather-forecast
    MCP->>MCP: Validate JWT and TOOLS_READ scope
    MCP->>Redis: Rate limit and cache check
    MCP->>API: Spring RestClient GET weather
    API-->>MCP: 200 OK JSON
    MCP-->>AI: McpEnvelope SUCCESS
    AI-->>UI: SSE tool weather-forecast COMPLETED

    Note over AI,DB: Case 2 - Execution Tool (calculate, readOnlyHint = false)
    AI-->>AI: LLM calls calculate
    AI->>AI: Resolve name and validate args
    AI->>DB: INSERT hitl_approval_requests PENDING (+60s)
    AI-->>UI: SSE approval_required (PublicApprovalPrompt)
    UI-->>User: Show HitlApprovalCard for calculate

    User->>UI: Clicks Allow Once (or Admin on :5173 clicks Once)
    UI->>AI: POST /api/v1/chat/session/convId/approvals/id ALLOW_ONCE
    AI->>DB: UPDATE status = APPROVED_ONCE WHERE status = PENDING
    AI->>Redis: PUBLISH boot:ai:hitl:decisions
    AI-->>UI: 200 OK + SSE approval_resolved
    AI->>MCP: POST /mcp tools/call calculate
    MCP->>MCP: Validate JWT and TOOLS_EXECUTE scope
    MCP->>MCP: CalculationSupport computes 512 and saves history
    MCP-->>AI: McpEnvelope SUCCESS (512)
    AI->>AI: Sanitize tool result and run Output Guardrail
    AI-->>UI: SSE token stream -> done
    UI-->>User: Shows weather and 512 result
```

---

## 4. HITL Decision State Machine & Every Scenario

```mermaid
stateDiagram-v2
    [*] --> AutoApproved: Exempt or Allowlisted or Read-Only
    [*] --> PENDING: Prompt user (INSERT PENDING +60s)

    AutoApproved --> ExecuteTool: Allow tool call

    PENDING --> APPROVED_ONCE: Click Allow Once
    PENDING --> APPROVED_SESSION: Click Allow for Session
    PENDING --> DENIED: Click Deny
    PENDING --> ABORTED: Click Abort Turn
    PENDING --> TIMED_OUT: 60s expires

    APPROVED_ONCE --> ExecuteTool: Allow tool call
    APPROVED_SESSION --> SaveAllowlist: Save to DB allowlist
    SaveAllowlist --> ExecuteTool: Allow tool call

    DENIED --> ReturnDenial: Return deny message
    TIMED_OUT --> ReturnTimeout: Return timeout deny
    ABORTED --> AbortTurn: Cancel turn immediately

    ExecuteTool --> [*]
    ReturnDenial --> [*]
    ReturnTimeout --> [*]
    AbortTurn --> [*]
```

### Detailed Scenarios Matrix

#### Scenario A: Read-Only Tool (`weather-forecast`, `readOnlyHint = true`) in Default (`RISK_BASED`) Mode
1. **Trigger**: User asks for live weather.
2. **Resolution**: `ToolMetadataResolver` reads `readOnlyHint = true` and `destructiveHint = false` cached from `McpSyncClient.listTools()` (`auto-approved-read-only-tools: []` needs zero manual YAML entries).
3. **Outcome**: `DefaultToolApprovalPolicy.requiresApproval(...)` returns `false`. Tool executes immediately over OAuth2 MCP without prompting the user.

#### Scenario B: Execution Tool (`calculate`, `readOnlyHint = false`) — `ALLOW_ONCE`
1. **Trigger**: User asks to evaluate a calculation (`calculate`).
2. **Pause**: `WebApprovalPrompter` writes a `PENDING` row to `hitl_approval_requests` (`expires_at = now + 60s`), emits `HitlApprovalRequestedEvent` → SSE `approval_required` containing ONLY `PublicApprovalPrompt` (`toolCallId`, `conversationId`, `toolName`, `promptMessage`, `createdAt`, `expiresAt` — zero raw arguments, scopes, or risk tiers).
3. **Resolution**: User clicks **Allow Once** on `:3000` (or `boot-ai-admin` clicks **Once** on `:5173`). `applyDecision(...)` atomically updates `WHERE status = 'PENDING' AND expires_at >= now`, completes the `CompletableFuture` (or wakes another pod via Redis Pub/Sub `boot:ai:hitl:decisions` + 250ms DB poller fallback), and runs `calculate`.
4. **Subsequent Calls**: Calling `calculate` again in the same session prompts again because `allow_for_session = false`.

#### Scenario C: Execution Tool — `ALLOW_SESSION`
1. **Resolution**: `WebApprovalPrompter` persists `APPROVED_SESSION` (`allow_for_session = true`).
2. **Side Effect**: `ToolApprovalCoordinator` invokes `approvalPolicy.allowForSession(conversationId, "calculate")`, inserting `(conversationId, "calculate")` into PostgreSQL table `hitl_conversation_allowlists`.
3. **Isolation**: Future `calculate` calls in **that** `conversationId` auto-approve immediately without prompting. Other users' `conversationId`s still require approval, and `boot-ai-admin` can reset any session allowlist via `POST /api/v1/admin/hitl/policy/reset`.

#### Scenario D: Execution Tool — `DENY`
1. **Resolution**: Status becomes `DENIED` (`abort_turn = false`).
2. **Outcome**: `ToolApprovalCoordinator` returns `ToolCallDecision.deny(key, reason)`. Spring AI passes the denial response message back to the LLM without executing `CalculationTool`. The LLM informs the user that the calculation was denied and moves on cleanly.

#### Scenario E: Execution Tool — `ABORT`
1. **Resolution**: Status becomes `ABORTED` (`abort_turn = true`).
2. **Outcome**: `ToolApprovalCoordinator` throws `HumanApprovalAbortException`. Tool execution halts immediately, SSE emits `aborted` (or REST returns `abortedByHuman = true`), and the turn ends with `ABORTED_HITL`.

#### Scenario F: Timeout (`60s` Elapsed Without Human Response)
```mermaid
sequenceDiagram
    participant Coordinator as ToolCoordinator
    participant Prompter as WebPrompter
    participant DB as PostgreSQL
    participant LLM as ChatClient LLM

    Coordinator->>Prompter: promptAsync (60s window)
    Prompter->>DB: INSERT status = PENDING
    Note over Coordinator,DB: No user or operator action for 60 seconds
    Prompter->>DB: expireStalePending marks TIMED_OUT (abort_turn=false)
    Prompter-->>Coordinator: ApprovalDecision.deny timeout reason
    Coordinator-->>LLM: ToolCallDecision.deny (no abort exception)
    Note over LLM: Tool skipped and LLM replies with timeout notice
```
- **Why this is production-safe**: Timed-out requests never leave orphan `PENDING` rows (`410 Gone` is returned if a late click arrives at `/approvals/{id}`), the tool never executes, and because `abort_turn = false`, the chat turn completes cleanly telling the user the request could not be processed due to timeout instead of crashing the stream.

#### Scenario G: Dual-Surface Resolution (`:3000` Chat User vs. `:5173` `boot-ai-admin`) + `STRICT` Mode
1. Both `:3000` (session-scoped `POST /api/v1/chat/session/{convId}/approvals/{toolCallId}`) and `:5173` (`boot-ai-admin` `POST /api/v1/admin/hitl/decisions/{toolCallId}`) mutate the same `hitl_approval_requests` row with `WHERE status = 'PENDING' AND expires_at >= now`.
2. **First writer wins atomically**: if the operator approves first, a subsequent click in chat receives `409 Conflict` ("Approval request has already been resolved").
3. If `boot-ai-admin` toggles **Confirm All Tools (`STRICT`)** via `POST /api/v1/admin/hitl/policy/mode?mode=STRICT`, the policy state in PostgreSQL (`hitl_policy_state`) + Redis (`boot:ai:hitl:mode`) switches immediately so even `weather-forecast` (`readOnlyHint = true`) triggers Scenario B–F.

#### Scenario H: Security & Guardrail Rejections (Tool Cases)
- **Unknown / Unregistered Tool**: If an LLM hallucinates or injects a tool name not in `[toolSearchTool]` and not returned by `McpSyncClient.listTools()`, `GuardrailServiceImpl.validateToolCall` rejects it (`TOOL_NOT_ALLOWLISTED`) **before** HITL or MCP is reached.
- **Malicious Tool Arguments**: URLs targeting loopback/metadata IPs (`127.0.0.1`, `169.254.169.254`, `localhost`, `file://`), path traversals (`../`), or SQL/shell patterns are blocked by `tool-arg-patterns` even after URL/Unicode normalization (`ToolArgumentNormalizer`).
- **Unsafe Tool Result / Output**: Any returned JWT (`eyJ...`), API key (`nvapi-*`, `sk-*`), private key PEM block, or prompt-injection marker in MCP output is replaced with `{"status":"REDACTED",...}` before reaching the LLM or UI.

---

## 5. Dual-Port UI Isolation & Zero-Leakage Security Boundary

```mermaid
flowchart TD
    subgraph P3000["Port :3000 Chat UI"]
        C_Allow["Allowed APIs
        chat and health"]
        C_Block["Vite Guard 403
        Blocks admin analytics"]
        C_Prompt["HITL Card UI
        Question + 4 buttons"]
    end

    subgraph P5173["Port :5173 Console"]
        Gate["ConsoleAuthGate
        Backend Auth"]
        AnalyticsTab["AnalyticsDashboard
        analytics-admin"]
        AdminTab["OperatorDashboard
        boot-ai-admin"]
    end

    Gate -- "HTTP Basic / OAuth2" --> AnalyticsTab
    Gate -- "OAuth2 client_creds" --> AdminTab
```

- **No security metadata leaves to UI**: `PublicApprovalPrompt` strips `riskTier`, `source`, and `argumentsJson`; `ConnectorMetadata` no longer carries `RiskLevel` or `requiredScope`; `403` errors return generic `"Access denied."`; `OperatorDashboard` displays `"Confirm All Tools"` / `"Confirm Execution Tools"` instead of internal policy mode strings; and `LogsTable` omits internal `hitlMode` and `blockedRule` labels.
