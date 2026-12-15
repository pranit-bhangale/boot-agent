@ApplicationModule(
        id = "client",
        displayName = "OAuth2 Registered Client Registry",
        allowedDependencies = {"shared :: api"}
)
package com.boot.authorization.client;

import org.springframework.modulith.ApplicationModule;