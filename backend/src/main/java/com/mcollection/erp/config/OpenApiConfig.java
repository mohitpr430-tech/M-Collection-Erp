package com.mcollection.erp.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** OpenAPI metadata + bearer scheme so Swagger UI can call secured endpoints. */
@Configuration
public class OpenApiConfig {

    private static final String SCHEME = "bearerAuth";

    @Bean
    public OpenAPI erpOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("M COLLECTION ERP API")
                        .version("v1")
                        .description("""
                                Phase 1 foundation APIs: authentication, users/roles, company,
                                categories, brands, dynamic attributes, products, variants,
                                SKU generation, barcode/QR registry, media, import/export, audit.
                                """))
                .components(new Components().addSecuritySchemes(SCHEME,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("opaque-session-token")))
                .addSecurityItem(new SecurityRequirement().addList(SCHEME));
    }
}
