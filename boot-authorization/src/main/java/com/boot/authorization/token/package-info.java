@ApplicationModule(
        id = "token",
        displayName = "JWT Signing & Claim Customization",
        allowedDependencies = {"shared :: api", "client :: api"}
)
package com.boot.authorization.token;

import org.springframework.modulith.ApplicationModule;