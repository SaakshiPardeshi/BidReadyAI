package com.bidready.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Milestone 3 smoke unit test verifying Java 25 compilation & execution environment.
 */
class EnvironmentSanityTest {

    @Test
    void runsOnJava25Lts() {
        int majorVersion = Runtime.version().feature();
        assertTrue(majorVersion >= 25, "Expected Java 25+, found: " + Runtime.version());
    }
}
