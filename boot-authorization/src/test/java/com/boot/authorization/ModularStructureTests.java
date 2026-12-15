package com.boot.authorization;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

class ModularStructureTests {

    private static final ApplicationModules MODULES = ApplicationModules.of(BootAuthorization.class);

    @Test
    void verifiesModularStructure() {
        MODULES.verify();
    }

    @Test
    void generatesModuleDocumentation() {
        new Documenter(MODULES).writeDocumentation();
    }
}
