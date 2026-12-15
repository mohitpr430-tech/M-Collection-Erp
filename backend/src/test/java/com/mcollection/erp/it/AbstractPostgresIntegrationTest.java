package com.mcollection.erp.it;

import org.junit.jupiter.api.BeforeAll;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Integration-test base.
 *
 * Strategy: use Testcontainers PostgreSQL when Docker is available (CI/dev);
 * otherwise fall back to an externally started PostgreSQL provided via
 * -Dmc.it.pg.url / MC_IT_PG_URL (used in environments without Docker).
 * Tests abort (not fail) when neither is available.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class AbstractPostgresIntegrationTest {

    static PostgreSQLContainer CONTAINER;

    @LocalServerPort
    int port;

    static String externalUrl() {
        String prop = System.getProperty("mc.it.pg.url");
        if (prop != null && !prop.isBlank()) return prop;
        String env = System.getenv("MC_IT_PG_URL");
        return env != null && !env.isBlank() ? env : null;
    }

    @BeforeAll
    static void startDatabase() {
        if (externalUrl() != null) {
            return; // external PostgreSQL
        }
        try {
            CONTAINER = new PostgreSQLContainer("postgres:17-alpine");
            CONTAINER.start();
        } catch (Exception e) {
            assumeTrue(false, "No Docker available and no external PostgreSQL URL provided; skipping integration tests. Cause: " + e.getMessage());
        }
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        String external = externalUrl();
        if (external != null) {
            registry.add("spring.datasource.url", () -> external);
            registry.add("spring.datasource.username", () -> "erp");
            registry.add("spring.datasource.password", () -> "erp");
            registry.add("mc.storage.local-root", () -> "target/it-media");
        } else if (CONTAINER != null) {
            registry.add("spring.datasource.url", CONTAINER::getJdbcUrl);
            registry.add("spring.datasource.username", CONTAINER::getUsername);
            registry.add("spring.datasource.password", CONTAINER::getPassword);
            registry.add("mc.storage.local-root", () -> "target/it-media");
        }
        // deterministic bootstrap admin for tests
        registry.add("mc.bootstrap.admin-email", () -> "admin-test@mcollection.in");
        registry.add("mc.bootstrap.admin-password", () -> "BootStrap!2026");
        // both ordered suites log in several users from 127.0.0.1 within one minute window —
        // raise the (production-safe) fixed-window limits for IT only; limiter logic itself
        // stays covered by RateLimiterTest and the 429 behaviour in production config.
        registry.add("mc.security.login-rate-limit", () -> "1000");
        registry.add("mc.security.public-lookup-rate-limit", () -> "1000");
    }

    protected String base() {
        return "http://127.0.0.1:" + port + "/api/v1";
    }
}
