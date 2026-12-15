@org.springframework.modulith.ApplicationModule(
        id = "query",
        displayName = "OAuth2-Secured Analytics Query API",
        allowedDependencies = { "shared :: api", "storage :: api" }
)
package com.boot.analytics.query;
