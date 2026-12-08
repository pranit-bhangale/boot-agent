package com.boot.analytics;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

class ModularStructureTests {

    private static final ApplicationModules MODULES = ApplicationModules.of(BootAnalytics.class);

    @Test
    void verifiesModularStructure() {
        MODULES.verify();
    }

    @Test
    void generatesModuleDocumentation() {
        new Documenter(MODULES).writeDocumentation();
    }
}
