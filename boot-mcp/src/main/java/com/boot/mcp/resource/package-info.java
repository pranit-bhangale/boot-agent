@org.springframework.modulith.ApplicationModule(
        id = "resource",
        displayName = "MCP Resources",
        allowedDependencies = { "shared :: api", "security :: api", "connector :: api" }
)
package com.boot.mcp.resource;
