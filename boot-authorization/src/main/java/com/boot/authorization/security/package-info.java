@ApplicationModule(
        id = "security",
        displayName = "Authorization Server Security Filter Chains",
        allowedDependencies = {"shared :: api", "client :: api", "token :: api"}
)
package com.boot.authorization.security;

import org.springframework.modulith.ApplicationModule;