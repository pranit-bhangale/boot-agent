@org.springframework.modulith.ApplicationModule(
        id = "audit",
        displayName = "Audit & Observability",
        allowedDependencies = { "shared :: api", "security :: api", "tool :: api", "resource :: api", "prompt :: api" }
)
package com.boot.mcp.audit;
