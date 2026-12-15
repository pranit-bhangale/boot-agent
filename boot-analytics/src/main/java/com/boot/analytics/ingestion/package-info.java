@org.springframework.modulith.ApplicationModule(
        id = "ingestion",
        displayName = "Kafka Trace Ingestion",
        allowedDependencies = { "shared :: api", "storage :: api" }
)
package com.boot.analytics.ingestion;
