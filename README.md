# boot-agent

Modular-monolith AI Agent + MCP Server + OAuth 2.1 Authorization Server platform built with **Java 25**, **Spring Boot 4.2.0**, **Spring AI 2.1.0**, **Spring Security 7.2**, **Spring Modulith 2.2.0-M1**, and **Spring Shell 4.0.4**.

## Projects & Ports

1. **`boot-authorization`** (`com.boot.authorization`, port `9000`): Dedicated Spring Security OAuth 2.1 / OIDC Authorization Server (`spring-boot-starter-security-oauth2-authorization-server`):
   - `shared.api`: `AuthServerProperties`
   - `client.api` / `client.internal`: `ClientCatalogPort`, `RegisteredClientRepository` (`client_credentials`, BCrypt secrets, TTL settings)
   - `token.api` / `token.internal`: `TokenIssuedEvent`, cached RS256 `JWKSource`, `McpJwtTokenCustomizer` (adds `aud=boot-mcp`, `azp`, `client_id`, `tenant_id`, `roles`)
   - `security.internal`: `OAuth2AuthorizationServerConfigurer` (`/oauth2/token`, `/oauth2/jwks`, `/.well-known/openid-configuration`)
   - `audit.internal`: Async virtual-thread token issuance metrics & audit logs

2. **`boot-mcp`** (`com.boot.mcp`, port `8081`): Pure stateless OAuth2 Resource Server + Streamable HTTP MCP Server (`/mcp`):
   - Validates RS256 JWTs locally against cached JWKs from `auth-server` (`iss` + `aud=boot-mcp` + `@PreAuthorize` `SCOPE_mcp:*`)
   - Modular `api`/`internal` separation across `shared`, `security`, `connector`, `tool`, `resource`, `prompt`, `audit`
   - Generic `CapabilityConnector<REQ, RES>`, `ResourceConnector<Q, R>`, `ResilientConnectorRunner`, and Java 25 virtual-thread `AsyncFanOutExecutor` (`CompletableFuture`)

3. **`client-agent`** (`com.boot.agent`, port `8080`): Spring Shell 4.0 CLI + Agent Client:
   - Single-flight cached OAuth2 `client_credentials` token manager (`OAuth2TokenService`) + `McpOAuth2RequestCustomizer`
   - 4-phase fail-closed guardrails (`INPUT`, `TOOL_CALL`, `TOOL_RESULT`, `OUTPUT`) + buffered streaming `StrictGuardrailAdvisor`
   - Interactive HITL tool confirmation (`HumanApprovalToolCallingManager` + `ConsoleApprovalPrompter`) using Spring AI 2.1 `ToolCallDecisions`

## Running Locally

1. Start **`boot-authorization`** (port `9000`):
   ```powershell
   cd boot-authorization
   .\gradlew.bat bootRun
   ```
2. Start **`boot-mcp`** (port `8081`):
   ```powershell
   cd boot-mcp
   .\gradlew.bat bootRun
   ```
3. Start **`client-agent`** (port `8080` + interactive Spring Shell):
   ```powershell
   cd client-agent
   $env:CHAT_KEY="your-api-key"
   .\gradlew.bat bootRun
   ```
4. In the Spring Shell prompt:
   - `auth-status` — verify OAuth2 JWT acquired from `auth-server`
   - `mcp-servers`, `mcp-tools`, `mcp-resources`, `mcp-prompts` — inspect MCP capabilities
   - `ask -m "Run system diagnostics"` — triggers HITL approval prompt (`[y]es / [n]o / [a]lways / [q]uit`) before executing on `boot-mcp`
