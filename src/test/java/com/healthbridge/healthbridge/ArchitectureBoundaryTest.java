package com.healthbridge.healthbridge;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.List;
import org.junit.jupiter.api.Test;

class ArchitectureBoundaryTest {

    private static final String PACKAGE_PREFIX = "com/healthbridge/healthbridge/";
    private static final List<String> MODULES =
            List.of("ingestion", "processing", "ledger", "replay", "shared");

    @Test
    void allModulesArePresentOnClasspath() {
        ClassLoader classLoader = getClass().getClassLoader();

        for (String module : MODULES) {
            String packageInfo = PACKAGE_PREFIX + module + "/package-info.class";
            assertNotNull(classLoader.getResource(packageInfo), module + " package is missing");
        }
    }
}
