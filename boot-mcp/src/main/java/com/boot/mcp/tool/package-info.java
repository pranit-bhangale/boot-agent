@org.springframework.modulith.ApplicationModule(
        id = "tool",
        displayName = "MCP Tools",
        allowedDependencies = { "shared :: api", "security :: api", "connector :: api" }
)
package com.boot.mcp.tool;
