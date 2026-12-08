@org.springframework.modulith.ApplicationModule(
        id = "mcp",
        displayName = "MCP Client Discovery & Resources",
        allowedDependencies = { "shared :: api", "security :: api", "hitl :: api" }
)
package com.boot.agent.mcp;
