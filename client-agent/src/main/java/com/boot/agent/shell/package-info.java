@org.springframework.modulith.ApplicationModule(
        id = "shell",
        displayName = "Spring Shell 4.0 Interactive CLI",
        allowedDependencies = { "shared :: api", "chat :: api", "mcp :: api", "hitl :: api", "security :: api", "guardrail :: api" }
)
package com.boot.agent.shell;
