@org.springframework.modulith.ApplicationModule(
        id = "prompt",
        displayName = "MCP Prompts",
        allowedDependencies = { "shared :: api", "security :: api", "connector :: api" }
)
package com.boot.mcp.prompt;
