@org.springframework.modulith.ApplicationModule(
        id = "hitl",
        displayName = "Human-in-the-Loop Tool Approval",
        allowedDependencies = { "shared :: api", "guardrail :: api", "security :: api" }
)
package com.boot.agent.hitl;
