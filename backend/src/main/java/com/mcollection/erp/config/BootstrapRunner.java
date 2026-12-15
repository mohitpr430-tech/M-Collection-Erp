package com.mcollection.erp.config;

import com.mcollection.erp.identity.role.RoleRepository;
import com.mcollection.erp.identity.user.User;
import com.mcollection.erp.identity.user.UserRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.security.SecureRandom;
import java.time.OffsetDateTime;

/**
 * First-run bootstrap: when no users exist, creates the Super Admin account.
 * Password comes from MC_INITIAL_ADMIN_PASSWORD; if unset, a random one is
 * generated and logged ONCE (operator must change it at first login).
 */
@Configuration
public class BootstrapRunner {

    private static final Logger log = LoggerFactory.getLogger(BootstrapRunner.class);

    @Bean
    ApplicationRunner bootstrap(UserRepository users, RoleRepository roles, PasswordEncoder encoder,
                                com.mcollection.erp.company.CompanyRepository companies,
                                @Value("${mc.bootstrap.admin-email}") String adminEmail,
                                @Value("${mc.bootstrap.admin-password}") String adminPassword) {
        return args -> {
            if (users.count() > 0) return;
            User admin = new User();
            admin.setEmail(adminEmail);
            String password = (adminPassword == null || adminPassword.isBlank())
                    ? randomPassword() : adminPassword;
            admin.setPasswordHash(encoder.encode(password));
            admin.setFullName("System Administrator");
            admin.setSuperAdmin(true);
            admin.setActive(true);
            admin.setMustChangePassword(true);
            admin.setActivatedAt(OffsetDateTime.now());
            admin.setCompanyId(companies.requirePrimary().getId());
            roles.findByCodeIgnoreCase("SUPER_ADMIN").ifPresent(r -> admin.getRoles().add(r));
            users.save(admin);

            log.warn("BOOTSTRAP: created initial Super Admin user '{}'", adminEmail);
            if (adminPassword == null || adminPassword.isBlank()) {
                log.warn("BOOTSTRAP: temporary password: {}  (change it at first login)", password);
            } else {
                log.info("BOOTSTRAP: password taken from MC_INITIAL_ADMIN_PASSWORD");
            }
        };
    }

    private static String randomPassword() {
        String upper = "ABCDEFGHJKLMNPQRSTUVWXYZ";
        String lower = "abcdefghijkmnpqrstuvwxyz";
        String digits = "23456789";
        String all = upper + lower + digits;
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder("MC-");
        for (int i = 0; i < 4; i++) sb.append(upper.charAt(r.nextInt(upper.length())));
        for (int i = 0; i < 5; i++) sb.append(lower.charAt(r.nextInt(lower.length())));
        for (int i = 0; i < 3; i++) sb.append(digits.charAt(r.nextInt(digits.length())));
        // ensure total length >= 12 with a couple of random chars
        for (int i = 0; i < 2; i++) sb.append(all.charAt(r.nextInt(all.length())));
        return sb.toString();
    }
}
