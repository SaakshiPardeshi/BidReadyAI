package com.bidready.ai;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Milestone 3 integration smoke test verifying:
 * 1. Spring Boot 4 + Vaadin 25 + Spring AI 2.1 context starts on Java 25.
 * 2. Flyway V1 & V2 migrations ran cleanly against PostgreSQL 16 + pgvector.
 * 3. pgvector vector_store table and seeded roles/integrations exist.
 */
@SpringBootTest
class BidReadyContextTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void contextLoadsAndFlywayMigrationsApplied() {
        Integer roleCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM roles", Integer.class);
        Integer ruleCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM compliance_rule_definitions", Integer.class);
        Integer integrationCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM integration_configs", Integer.class);
        Integer vectorTableExists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_name = 'vector_store'", Integer.class);

        assertEquals(5, roleCount, "Expected 5 RBAC roles seeded by V2");
        assertEquals(8, ruleCount, "Expected 8 compliance rules seeded by V2");
        assertEquals(14, integrationCount, "Expected 14 integration configs seeded by V2");
        assertNotNull(vectorTableExists);
        assertEquals(1, vectorTableExists, "Expected Spring AI pgvector vector_store table to be initialized");
    }
}
