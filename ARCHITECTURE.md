# High-Level Architecture & Security Flows (`boot-agent`)

`boot-agent` is a four-service modular platform built with **Java 25**, **Spring Boot 4.2**, **Spring AI 2.1**, **Spring Security 7**, and **Spring Modulith**. Each service runs as an independent Spring Boot application with strict OAuth 2.1 audience, client-ID, role, and scope isolation.

---

## 1. Service Topology

| Service | Port | Security Role | Primary Responsibility |
| :--- | :--- | :--- | :--- |
| **`boot-authorization`** | `9000` | OAuth 2.1 / OIDC Authorization Server | Validates client boundaries and issues audience- & role-scoped RS256 JWTs |
| **`boot-ai`** | `8080` | Public Chat Host + OAuth2 Client + JWT Resource Server (`aud=boot-mcp`) | Public Chat UI/REST/SSE with 4-phase guardrails, HITL, outbound MCP OAuth2 client, and JWT-protected `/api/v1/admin/**` |
| **`boot-mcp`** | `8081` | Stateless OAuth2 Resource Server (`aud=boot-mcp`) | Hosts Streamable HTTP MCP tools, resources, and prompts gated by `ROLE_AGENT_CLIENT` + `mcp:*` scopes |
| **`boot-analytics`** | `8082` | Stateless OAuth2 Resource Server (`aud=boot-analytics`) + HTTP Basic Admin | Ingests Kafka conversation traces into ClickHouse and exposes admin-only `/api/v1/analytics/**` REST & HTTP `QUERY` APIs |

```mermaid
flowchart LR
    PublicUser["Public Web / REST / SSE User"] -->|"No Auth (Rate Limit + Guardrails + HITL)"| BootAI["boot-ai :8080"]
    Operator["Agent Operator / Admin Client"] -->|"Bearer JWT (aud=boot-mcp, ROLE_AGENT_CLIENT, mcp:*)"| BootAI

    BootAI -->|"1. client_credentials (boot-ai)"| AuthServer["boot-authorization :9000"]
    BootAI -->|"2. Streamable HTTP /mcp + Bearer JWT"| BootMCP["boot-mcp :8081"]

    BootAI -->|"Async Trace JSON (Kafka)"| Kafka[("Kafka: boot.agent.conversation.traces")]
    Kafka --> BootAnalytics["boot-analytics :8082"]
    BootAnalytics --> ClickHouse[("ClickHouse: boot_analytics")]

    AnalyticsAdmin["Analytics Admin"] -->|"A. client_credentials (analytics-admin)"| AuthServer
    AnalyticsAdmin -->|"B1. Bearer JWT (aud=boot-analytics, ROLE_ADMIN, analytics:read)"| BootAnalytics
    AnalyticsAdmin -->|"B2. HTTP Basic (spring.security.user, ROLE_ADMIN)"| BootAnalytics
```

---

## 2. Token & Trust Isolation Model

`boot-authorization` enforces strict separation between the **agent/MCP domain** and the **analytics admin domain** at both registration time and token-issuance time:

| Client ID | Target Service (`aud`) | Roles Claim (`roles`) | Allowed Scopes (`scope`) | Used By |
| :--- | :--- | :--- | :--- | :--- |
| `boot-ai` | `boot-mcp` | `AGENT_CLIENT` | `mcp:tools:read`, `mcp:tools:execute`, `mcp:resources:read`, `mcp:prompts:read` | `boot-ai` outbound MCP calls & `/api/v1/admin/**` |
| `analytics-admin` | `boot-analytics` | `ADMIN` | `analytics:read` | Admin callers querying `boot-analytics` |

Cross-service token reuse is blocked at **four** independent layers:
1. **Authorization Server boundary check**: `AudienceScopeBoundaryValidator` rejects startup if any client's `scopes` do not match the `scope-prefix` of its configured `boot.auth.resource-servers` audiences.
2. **Scope issuance check**: Requests to `/oauth2/token` for out-of-policy scopes (e.g., `boot-ai` asking for `analytics:read`) fail with `400 invalid_scope`.
3. **Resource Server JWT validation**: Each resource server validates `exp`/`nbf` (`clockSkew`), `iss`, `aud` (`expectedAudience`), and `azp`/`client_id` (`allowedClientIds`).
4. **Method & endpoint authorization**: `boot-mcp` and `boot-ai /api/v1/admin/**` require `ROLE_AGENT_CLIENT` + `SCOPE_mcp:*`, whereas `boot-analytics` requires `ROLE_ADMIN` + `SCOPE_analytics:read` (or HTTP Basic `ROLE_ADMIN`).

---

## 3. End-to-End Security Flows

### Flow A — `boot-authorization` (Token Issuer, Port `9000`)

1. **Startup Validation & Client Registration**
   - `AuthServerProperties` (`boot.auth.*`) binds `issuerUri`, `accessTokenTtl`, `jwk`, `resourceServers`, and `clients`.
   - `RegisteredClientConfiguration` executes all `ClientPolicyValidator` beans (including `AudienceScopeBoundaryValidator`) before registering `CLIENT_CREDENTIALS` clients via `RegisteredClientMapper`.
2. **Signing Key Resolution**
   - `ConfigurableKeyProvider` rejects partial PEM configurations (`JwkSpec.isPartial()`) and resolves the RS256 signing key through an ordered `KeySourceStrategy` chain:
     1. `PemPathKeySource` (`boot.auth.jwk.public-key-path` / `private-key-path`)
     2. `InlinePemKeySource` (`public-key-pem` / `private-key-pem`)
     3. `EphemeralKeySource` (when `allow-ephemeral: true`)
   - `JwkSourceConfiguration` exposes the public key at `GET /oauth2/jwks` and OIDC metadata at `GET /.well-known/openid-configuration`.
3. **Token Issuance & Claim Enrichment**
   - Confidential clients authenticate at `POST /oauth2/token` via `client_secret_basic` or `client_secret_post` (`grant_type=client_credentials`).
   - `McpTokenCustomizer` looks up non-secret metadata from `ClientCatalogPort` (`ConfiguredClientCatalog`) and delegates to `TokenClaimCustomizer` strategies (`StandardClientClaimsCustomizer`) to embed `aud`, `azp`, `client_id`, `tenant_id`, and `roles`, then publishes `TokenIssuedEvent` to `AuthAuditListener`.

---

### Flow B — `boot-ai` -> `boot-mcp` Flow (Ports `8080` & `8081`)

```mermaid
sequenceDiagram
    autonumber
    participant User as Public User
    participant AI as boot-ai (:8080)
    participant Auth as boot-authorization (:9000)
    participant MCP as boot-mcp (:8081)

    AI->>Auth: Startup check + POST /oauth2/token (boot-ai, client_credentials)
    Auth-->>AI: RS256 JWT (aud=[boot-mcp], roles=[AGENT_CLIENT], scope=mcp:*)

    User->>AI: POST /api/v1/chat (Public, rate-limited, opaque sessionId)
    AI->>AI: Input Guardrail + LLM Call + Tool Call Guardrail + HITL Policy
    AI->>MCP: POST /mcp (Authorization: Bearer <JWT>)
    MCP->>Auth: Fetch / cache JWKS (/oauth2/jwks)
    MCP->>MCP: Validate sig, exp, iss, aud=boot-mcp, client_id in [boot-ai]
    MCP->>MCP: Enforce ROLE_AGENT_CLIENT + @PreAuthorize(SCOPE_mcp:*) + ConnectorAuthorizer
    MCP-->>AI: McpEnvelope JSON response
    AI->>AI: Tool-result redaction + Output Guardrail
    AI-->>User: AgentTurnResult (or SSE stream)
```

#### `boot-ai` Security Boundaries (`8080`)
- **No username/password**: `boot-ai` does not configure `spring.security.user` or HTTP Basic.
- **Public Chat Surface**: `/`, `/index.html`, `/favicon.ico`, `/api/v1/chat`, `/api/v1/chat/**`, `/actuator/health/**`, and `/actuator/info` are publicly accessible and guarded by:
  - `ChatRateLimiter` (sliding-window per client IP)
  - `ChatSessionManager` (server-issued UUID conversation IDs)
  - `StrictGuardrailAdvisor` & `ToolCallGuardrailInterceptor` (4-phase input, tool-call, tool-result, and output validation)
  - `HumanApprovalToolCallingManager` & `ToolApprovalCoordinator` (per-conversation HITL policy)
- **Outbound OAuth2 Client Bridge**:
  - `AuthServerConnectionCheck` verifies token acquisition on startup using `ClientSecurityProperties.mcpRegistrationId()`.
  - `OAuth2TokenService` caches the `boot-ai` access token in an `AtomicReference` map with per-registration `ReentrantLock` single-flight refresh.
  - `McpOAuth2RequestCustomizer` injects `Authorization: Bearer <token>` on every Streamable HTTP request to `boot-mcp` (fail-closed if `require-mcp-auth-token: true`).
- **Operator API (`/api/v1/admin/**` & `/actuator/**`)**:
  - Secured as a stateless OAuth2 JWT Resource Server (`ClientSecurityConfiguration`) validating `iss`, `aud=boot-mcp`, `clockSkew`, and `allowed-client-ids: [boot-ai]`, requiring `ROLE_AGENT_CLIENT`.
  - `McpAdminController` enforces `@PreAuthorize("hasRole('AGENT_CLIENT') and hasAuthority('SCOPE_mcp:tools:read')")` (and `SCOPE_mcp:tools:execute` for HITL policy/decision mutations).

#### `boot-mcp` Security Boundaries (`8081`)
- **JWT Validation Chain**: `McpServerSecurityConfiguration` fetches JWKS via Nimbus `JWKSourceBuilder` + `DefaultResourceRetriever` (or local `.pem` in `local`/`test`) and validates tokens through composable `OAuth2TokenValidator<Jwt>` beans:
  1. `JwtTimestampValidator` (`clockSkew`)
  2. `JwtIssuerValidator` (`issuerUri`)
  3. `JwtAudienceValidator` (`expectedAudience = boot-mcp`)
  4. `allowedClientValidator` (`allowedClientIds = [boot-ai]`)
- **Startup Verification**: `McpSecurityVerifier` ensures exactly one of `jwk-set-uri` or `public-key-path` is configured, enforces HTTPS and non-localhost URLs outside `local`/`test`, and blocks pinned `.pem` keys in production.
- **Multi-Layer Authorization**:
  - HTTP Filter Chain: `/actuator/health/**` and `/actuator/info` are public; all other routes (including `/mcp`) require `ROLE_AGENT_CLIENT`.
  - Method Security (`@PreAuthorize`): `ConnectorDispatchTool`, `SystemDiagnosticTool`, `ConnectorResource`, and `AgentPrompt` require `ROLE_AGENT_CLIENT` + the specific `McpScopes` authority (`TOOLS_READ`, `TOOLS_EXECUTE`, `RESOURCES_READ`, `PROMPTS_READ`).
  - Connector Security (`ConnectorAuthorizer`): Uniformly checks each connector's `ConnectorMetadata.requiredScope()` and enforces `SCOPE_mcp:tools:write` for `RiskLevel.ELEVATED` connectors, using `CallerContext` resolved by `JwtCallerContextResolver`.

---

### Flow C — `boot-analytics` Admin Flow (Port `8082`)

```mermaid
sequenceDiagram
    autonumber
    participant Admin as Analytics Admin
    participant Auth as boot-authorization (:9000)
    participant Analytics as boot-analytics (:8082)
    participant CH as ClickHouse

    alt Mode 1: Separate Admin OAuth2 Token
        Admin->>Auth: POST /oauth2/token (analytics-admin, client_credentials, scope=analytics:read)
        Auth-->>Admin: RS256 JWT (aud=[boot-analytics], roles=[ADMIN], scope=analytics:read)
        Admin->>Analytics: GET /api/v1/analytics/summary or QUERY /api/v1/analytics/logs (Bearer JWT)
        Analytics->>Analytics: Validate sig, exp, iss, aud=boot-analytics, client_id in [analytics-admin]
        Analytics->>Analytics: AnalyticsAccessPolicy -> requires ROLE_ADMIN + SCOPE_analytics:read
    else Mode 2: Admin Username & Password
        Admin->>Analytics: GET /api/v1/analytics/summary or QUERY /api/v1/analytics/logs (Basic auth)
        Analytics->>Analytics: Authenticate via analyticsUserDetailsService (spring.security.user)
        Analytics->>Analytics: AnalyticsAccessPolicy -> requires ROLE_ADMIN
    end
    Analytics->>CH: Query agent_conversation_turns & agent_trace_spans
    CH-->>Analytics: Aggregated summary / trace / span rows
    Analytics-->>Admin: JSON response
```

#### `boot-analytics` Security Boundaries (`8082`)
- **Dual Authentication Modes**:
  1. **OAuth2 Bearer JWT**: Validated via `JWKSourceBuilder` / `.pem` through `JwtTimestampValidator`, `JwtIssuerValidator`, `JwtAudienceValidator(boot-analytics)`, and `allowedClientValidator([analytics-admin])`. Tokens issued to `boot-ai` (`boot-mcp`) fail audience, client-ID, role, and scope validation.
  2. **HTTP Basic Username/Password**: `analyticsUserDetailsService` binds `spring.security.user` (`ANALYTICS_ADMIN_USER`, `ANALYTICS_ADMIN_PASSWORD`, `roles: [ ADMIN ]`) with `PasswordEncoderFactories.createDelegatingPasswordEncoder()`.
- **Startup Verification**: `AnalyticsSecurityVerifier` mirrors `McpSecurityVerifier` checks for JWKS/PEM exclusivity, HTTPS outside `local`/`test`, clock skew, and non-duplicate `allowedClientIds`.
- **Filter Chain & Policy Enforcement**:
  - `/actuator/health/**` and `/actuator/info` are public; `/api/v1/analytics/**` and `/actuator/**` require `ROLE_ADMIN`.
  - `AnalyticsQueryController` enforces `@PreAuthorize("@analyticsAccessPolicy.canRead(authentication)")`:
    - For JWT callers: requires **both** `ROLE_ADMIN` and `SCOPE_analytics:read`.
    - For HTTP Basic callers (`UsernamePasswordAuthenticationToken`): requires `ROLE_ADMIN`.
  - `StrictHttpFirewall` (`analyticsHttpFirewall`) extends allowed HTTP methods with custom HTTP `QUERY` used by `/api/v1/analytics/logs` and `/api/v1/analytics/logs/spans`.

---

## 4. Extension Points (SOLID Architecture)

| Goal | Extension Mechanism | Location |
| :--- | :--- | :--- |
| Add a new OAuth2 client validation rule | Implement `@Component ClientPolicyValidator` | `boot-authorization` (`client.internal`) |
| Add custom JWT claims for a new service | Implement `@Component TokenClaimCustomizer` | `boot-authorization` (`token.internal`) |
| Add a new signing key source | Implement `@Order @Component KeySourceStrategy` | `boot-authorization` (`token.internal`) |
| Add a new JWT claim validator on resource servers | Declare an `@Bean OAuth2TokenValidator<Jwt>` | `boot-ai`, `boot-mcp`, `boot-analytics` (`security.internal`) |
| Add a new MCP capability or resource | Implement `CapabilityConnector<REQ, RES>` or `ResourceConnector<Q, R>` | `boot-mcp` (`connector.api`) |
| Add a new analytics access rule | Extend `AnalyticsAccessPolicy` | `boot-analytics` (`security.internal`) |
