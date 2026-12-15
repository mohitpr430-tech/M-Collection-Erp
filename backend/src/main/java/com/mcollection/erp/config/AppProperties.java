package com.mcollection.erp.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/**
 * Typed application configuration (mc.* in application.yml).
 * Secrets are never stored here — they come from the environment.
 */
@ConfigurationProperties(prefix = "mc")
public record AppProperties(Security security, Storage storage, Bootstrap bootstrap, Cors cors) {

    public record Security(
            int sessionTtlHours,
            int rememberMeTtlHours,
            int maxFailedLoginAttempts,
            int lockoutMinutes,
            int loginRateLimit,
            int forgotPasswordRateLimit,
            int publicLookupRateLimit
    ) {
        public Duration sessionTtl() { return Duration.ofHours(sessionTtlHours); }
        public Duration rememberMeTtl() { return Duration.ofHours(rememberMeTtlHours); }
        public Duration lockout() { return Duration.ofMinutes(lockoutMinutes); }
    }

    public record Storage(String localRoot) {}

    public record Bootstrap(String adminEmail, String adminPassword) {}

    public record Cors(List<String> allowedOrigins) {}
}
