@org.springframework.modulith.ApplicationModule(
        id = "chat",
        displayName = "Agent Chat & Tool Orchestration",
        allowedDependencies = { "shared :: api", "guardrail :: api", "hitl :: api", "mcp :: api" }
)
package com.boot.agent.chat;
