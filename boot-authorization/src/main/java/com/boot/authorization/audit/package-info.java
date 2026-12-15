@ApplicationModule(
        id = "audit",
        displayName = "Authorization Server Audit & Metrics",
        allowedDependencies = {"shared :: api", "token :: api"}
)
package com.boot.authorization.audit;

import org.springframework.modulith.ApplicationModule;