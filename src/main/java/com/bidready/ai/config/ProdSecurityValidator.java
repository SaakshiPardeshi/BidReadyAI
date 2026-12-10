package com.bidready.ai.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * Fail-fast production configuration guard: blocks startup if weak dev secrets or default DB passwords
 * are still active under the 'prod' Spring profile.
 */
@Component
@Profile("prod")
public class ProdSecurityValidator implements ApplicationRunner {

    private final String jwtSecret;
    private final String dbPassword;

    public ProdSecurityValidator(
            @Value("${bidready.security.jwt-secret:}") String jwtSecret,
            @Value("${spring.datasource.password:}") String dbPassword) {
        this.jwtSecret = jwtSecret;
        this.dbPassword = dbPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (jwtSecret == null || jwtSecret.getBytes(StandardCharsets.UTF_8).length < 32
                || jwtSecret.contains("dev-only") || jwtSecret.contains("change-this")) {
            throw new IllegalStateException("Production profile requires a strong >= 32-byte JWT_SECRET environment variable.");
        }
        if (dbPassword == null || dbPassword.isBlank() || "bidready_dev_pass".equals(dbPassword)) {
            throw new IllegalStateException("Production profile requires a non-default DB_PASSWORD environment variable.");
        }
    }
}
