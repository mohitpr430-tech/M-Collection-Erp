package com.mcollection.erp.company;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

public final class CompanyDtos {
    private CompanyDtos() {}

    public record UpdateCompanyRequest(
            @NotBlank @Size(max = 160) String name,
            @Size(max = 200) String legalName,
            @Email String email,
            @Size(max = 32) String phone,
            @Size(max = 200) String addressLine1,
            @Size(max = 200) String addressLine2,
            @Size(max = 80) String city,
            @Size(max = 80) String state,
            @Size(max = 16) String postalCode,
            @Pattern(regexp = "[A-Za-z]{2}") String countryCode,
            @Pattern(regexp = "[A-Za-z]{3}") String currency,
            @Size(max = 64) String timezone,
            @Min(1) @Max(12) Integer fyStartMonth,
            @Schema(description = "Default document numbering configuration (JSON)") String docNumbering) {}

    public record CompanyView(
            String id, String code, String name, String legalName, String email, String phone,
            String addressLine1, String addressLine2, String city, String state, String postalCode,
            String countryCode, String currency, String timezone, int fyStartMonth,
            String docNumbering, long version) {}
}
