@org.springframework.modulith.ApplicationModule(
        id = "connector",
        displayName = "Generic Pluggable Connectors & Async Execution",
        allowedDependencies = { "shared :: api", "security :: api" }
)
package com.boot.mcp.connector;
