package com.mcollection.erp;

import com.mcollection.erp.config.AppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

/**
 * M COLLECTION ERP — Phase 1 application entry point.
 *
 * Modular monolith: identity, company, catalog, product, audit, shared.
 * Authorization is enforced server-side via method security (@PreAuthorize).
 */
@SpringBootApplication
@org.springframework.scheduling.annotation.EnableScheduling
@EnableMethodSecurity
@EnableConfigurationProperties(AppProperties.class)
public class ErpApplication {

    public static void main(String[] args) {
        SpringApplication.run(ErpApplication.class, args);
    }
}
