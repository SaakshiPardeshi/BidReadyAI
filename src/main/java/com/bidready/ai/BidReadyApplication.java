package com.bidready.ai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Entry point for the BidReady AI platform.
 * Uses Java 25 LTS, Spring Boot 4, Vaadin 25, Spring AI 2, and PostgreSQL (pgvector).
 */
@SpringBootApplication
@EnableAsync
public class BidReadyApplication {

    public static void main(String[] args) {
        SpringApplication.run(BidReadyApplication.class, args);
    }
}
