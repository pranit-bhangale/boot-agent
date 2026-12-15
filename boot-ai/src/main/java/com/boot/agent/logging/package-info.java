@org.springframework.modulith.ApplicationModule(
        id = "logging",
        displayName = "AOP & ThreadLocal Conversation Trace Logging",
        allowedDependencies = { "shared :: api", "guardrail :: api", "hitl :: api" }
)
package com.boot.agent.logging;
