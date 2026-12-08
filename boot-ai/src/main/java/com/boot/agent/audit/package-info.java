@org.springframework.modulith.ApplicationModule(
        id = "audit",
        displayName = "Client Agent Audit & Metrics",
        allowedDependencies = { "shared :: api", "guardrail :: api", "hitl :: api", "chat :: api" }
)
package com.boot.agent.audit;
