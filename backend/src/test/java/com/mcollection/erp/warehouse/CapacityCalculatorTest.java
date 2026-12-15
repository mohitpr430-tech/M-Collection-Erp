package com.mcollection.erp.warehouse;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Capacity consumption math: packaging fallback chain + pair-equivalent totals. */
class CapacityCalculatorTest {

    private static LocationCapacityRule rule(String packaging, String units) {
        LocationCapacityRule r = new LocationCapacityRule();
        r.setPackaging(packaging);
        r.setUnitsPerItem(new BigDecimal(units));
        return r;
    }

    @Test
    void explicitPackagingRuleWinsOverDefault() {
        List<LocationCapacityRule> rules = List.of(
                rule("BOX", "1.50"), rule("WITHOUT_BOX", "1.00"), rule("DEFAULT", "1.10"));
        assertEquals(0, new BigDecimal("1.50").compareTo(CapacityCalculator.unitsForItem("BOX", rules)));
        assertEquals(0, BigDecimal.ONE.compareTo(CapacityCalculator.unitsForItem("WITHOUT_BOX", rules)));
    }

    @Test
    void defaultRuleFallsBackWhenPackagingUnknown() {
        List<LocationCapacityRule> rules = List.of(rule("BOX", "1.50"), rule("DEFAULT", "1.10"));
        assertEquals(0, new BigDecimal("1.10").compareTo(CapacityCalculator.unitsForItem("WITHOUT_BOX", rules)));
        assertEquals(0, new BigDecimal("1.10").compareTo(CapacityCalculator.unitsForItem(null, rules)));
    }

    @Test
    void withoutRulesEveryPairConsumesOneUnit() {
        assertEquals(0, BigDecimal.ONE.compareTo(CapacityCalculator.unitsForItem("BOX", List.of())));
        assertEquals(0, BigDecimal.ONE.compareTo(CapacityCalculator.unitsForItem(null, List.of())));
    }

    @Test
    void consumedUnitsSumsAcrossPackagings() {
        List<LocationCapacityRule> rules = List.of(rule("BOX", "1.50"), rule("WITHOUT_BOX", "1.00"));
        BigDecimal total = CapacityCalculator.consumedUnits(Map.of(
                "BOX", new BigDecimal("10"), "WITHOUT_BOX", new BigDecimal("8")), rules);
        assertEquals(0, new BigDecimal("23.0").compareTo(total), "10×1.5 + 8×1.0 = 23 pair-equivalents");
    }

    @Test
    void boxedConsumeMoreSpaceThanUnboxed() {
        List<LocationCapacityRule> rules = List.of(rule("BOX", "1.50"), rule("WITHOUT_BOX", "1.00"));
        assertTrue(CapacityCalculator.unitsForItem("BOX", rules)
                .compareTo(CapacityCalculator.unitsForItem("WITHOUT_BOX", rules)) > 0);
    }
}
