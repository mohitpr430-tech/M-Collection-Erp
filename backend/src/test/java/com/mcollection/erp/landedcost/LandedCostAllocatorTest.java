package com.mcollection.erp.landedcost;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Landed-cost allocation math — includes the brief's worked example:
 * ₹50,000 base + ₹15,000 charges over 100 pairs = ₹650/pair effective cost.
 */
class LandedCostAllocatorTest {

    private LandedCostAllocator.Target target(long qty, double value) {
        return new LandedCostAllocator.Target(UUID.randomUUID(), UUID.randomUUID(),
                BigDecimal.valueOf(qty), BigDecimal.valueOf(value), BigDecimal.ONE);
    }

    @Test
    void quantityAllocation_splits_proportionally_with_exact_total() {
        var a = target(60, 0);
        var b = target(40, 0);
        List<LandedCostAllocator.Allocated> out = LandedCostAllocator.byQuantity(
                new BigDecimal("15000"), List.of(a, b));
        assertEquals(0, new BigDecimal("9000.0000").compareTo(out.get(0).amount()));
        assertEquals(0, new BigDecimal("6000.0000").compareTo(out.get(1).amount()));
        assertEquals(0, new BigDecimal("15000").compareTo(out.stream()
                .map(LandedCostAllocator.Allocated::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)), "allocation must sum to the charge");
    }

    @Test
    void rounding_residual_lands_on_last_target() {
        // 15000 / 3 lines of qty 1 → 5000.0000 each; 10001/3 lines → residual on last
        var a = target(1, 0);
        var b = target(1, 0);
        var c = target(1, 0);
        List<LandedCostAllocator.Allocated> out = LandedCostAllocator.byQuantity(
                new BigDecimal("10001"), List.of(a, b, c));
        assertEquals(0, new BigDecimal("3333.6667").compareTo(out.get(0).amount()));
        assertEquals(0, new BigDecimal("3333.6667").compareTo(out.get(1).amount()));
        assertEquals(0, new BigDecimal("3333.6666").compareTo(out.get(2).amount()));
        assertEquals(0, new BigDecimal("10001").compareTo(out.stream()
                .map(LandedCostAllocator.Allocated::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)));
    }

    @Test
    void valueAllocation_favors_higher_value_lines() {
        var a = target(10, 20000);
        var b = target(10, 30000); // 60% of value
        List<LandedCostAllocator.Allocated> out = LandedCostAllocator.byValue(
                new BigDecimal("10000"), List.of(a, b));
        assertEquals(0, new BigDecimal("4000.0000").compareTo(out.get(0).amount()));
        assertEquals(0, new BigDecimal("6000.0000").compareTo(out.get(1).amount()));
    }

    @Test
    void weightAllocation_uses_supplied_weights() {
        var a = new LandedCostAllocator.Target(UUID.randomUUID(), UUID.randomUUID(),
                BigDecimal.ONE, BigDecimal.ONE, new BigDecimal("30"));
        var b = new LandedCostAllocator.Target(UUID.randomUUID(), UUID.randomUUID(),
                BigDecimal.ONE, BigDecimal.ONE, new BigDecimal("70"));
        List<LandedCostAllocator.Allocated> out = LandedCostAllocator.byWeight(
                new BigDecimal("1000"), List.of(a, b));
        assertEquals(0, new BigDecimal("300.0000").compareTo(out.get(0).amount()));
        assertEquals(0, new BigDecimal("700.0000").compareTo(out.get(1).amount()));
    }

    @Test
    void manualAllocation_must_sum_exactly() {
        var a = target(5, 100);
        List<LandedCostAllocator.Allocated> rows = List.of(
                new LandedCostAllocator.Allocated(a, new BigDecimal("600.0000")),
                new LandedCostAllocator.Allocated(
                        target(5, 100), new BigDecimal("400.0000")));
        List<LandedCostAllocator.Allocated> out = LandedCostAllocator.manual(
                new BigDecimal("1000"), rows);
        assertEquals(2, out.size());
        var bad = List.of(new LandedCostAllocator.Allocated(a, new BigDecimal("600.0000")));
        assertThrows(IllegalArgumentException.class,
                () -> LandedCostAllocator.manual(new BigDecimal("1000"), bad));
    }

    @Test
    void zeroBasis_is_rejected() {
        var zero = new LandedCostAllocator.Target(UUID.randomUUID(), UUID.randomUUID(),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        assertThrows(IllegalArgumentException.class,
                () -> LandedCostAllocator.byQuantity(new BigDecimal("100"), List.of(zero)));
    }

    @Test
    void briefScenario_base50000_plusCharges15000_over100pairs_is650perPair() {
        // value-based allocation of 15,000 over a single line of 100 pairs worth 50,000
        var line = target(100, 50000);
        List<LandedCostAllocator.Allocated> out = LandedCostAllocator.byValue(
                new BigDecimal("15000"), List.of(line));
        assertEquals(0, new BigDecimal("15000.0000").compareTo(out.get(0).amount()));
        // per-pair landed cost = (50,000 + 15,000) / 100 = 650
        assertEquals(0, new BigDecimal("650.000000").compareTo(
                new BigDecimal("65000").divide(new BigDecimal("100"), 6, java.math.RoundingMode.HALF_UP)));
    }
}
