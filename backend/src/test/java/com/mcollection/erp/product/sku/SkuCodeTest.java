package com.mcollection.erp.product.sku;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

/** Unit tests for the SKU code transformation rules. */
class SkuCodeTest {

    @ParameterizedTest(name = "sizeCode({0},{1}) = {2}")
    @CsvSource({
            "UK, UK 9, UK09",
            "UK, uk 9.5, UK095",
            "UK, UK 10, UK10",
            "EU, EU 42, EU42",
            ", 9, 09",
            "M, FREE SIZE, FREE",
            "'', XL, XL"
    })
    void sizeCodeTransformsSizes(String system, String value, String expected) {
        assertEquals(expected, SkuGeneratorService.sizeCode(system, value));
    }

    @Test
    void sanitizeStripsNonAlphanumeric() {
        assertEquals("AF1", SkuGeneratorService.sanitize("af-1"));
        assertEquals("NIKEAIR", SkuGeneratorService.sanitize("Nike Air"));
        assertEquals("", SkuGeneratorService.sanitize(null));
        assertEquals("", SkuGeneratorService.sanitize("  "));
    }

    @Test
    void sizeCodeNeverContainsLowercaseOrSpaces() {
        String code = SkuGeneratorService.sizeCode("UK", "uk 11.5");
        assertTrue(code.matches("[A-Z0-9]+"), "SKU segments must be uppercase alphanumeric: " + code);
    }
}
