@org.springframework.modulith.ApplicationModule(
        id = "storage",
        displayName = "ClickHouse Trace Storage",
        allowedDependencies = { "shared :: api" }
)
package com.boot.analytics.storage;
