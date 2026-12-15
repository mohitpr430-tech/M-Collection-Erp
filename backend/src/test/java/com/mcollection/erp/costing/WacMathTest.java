package com.mcollection.erp.costing;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Weighted-average math — includes the exact worked examples from the approved
 * Phase 3 brief (20×₹500 + 30×₹600 → 50 @ ₹560) and precision/edge cases.
 */
class WacMathTest {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    @Test
    void briefExample_20at500_plus_30at600_equals_50at560() {
        BigDecimal avg = WacMath.newAverage(new BigDecimal("20"), new BigDecimal("500"),
                new BigDecimal("30"), new BigDecimal("600"));
        assertEquals(0, new BigDecimal("560.000000").compareTo(avg), "brief example: avg must be 560");
        assertEquals(0, HUNDRED.multiply(new BigDecimal("560"))
                .compareTo(WacMath.value(HUNDRED, avg)));
    }

    @Test
    void firstReceipt_adopts_unit_cost_exactly() {
        BigDecimal avg = WacMath.newAverage(BigDecimal.ZERO, new BigDecimal("999"),
                new BigDecimal("7"), new BigDecimal("123.456789"));
        assertEquals(0, new BigDecimal("123.456789").compareTo(avg));
    }

    @Test
    void scale6_halfUp_rounding() {
        // 10 @ 100 + 3 @ 105 → (1000 + 315)/13 = 101.1538461538... → 101.153846
        BigDecimal avg = WacMath.newAverage(BigDecimal.TEN, HUNDRED,
                new BigDecimal("3"), new BigDecimal("105"));
        assertEquals(0, new BigDecimal("101.153846").compareTo(avg));
    }

    @Test
    void zeroTotalQuantity_keeps_previous_average() {
        BigDecimal avg = WacMath.newAverage(BigDecimal.ZERO, new BigDecimal("500"),
                BigDecimal.ZERO, new BigDecimal("700"));
        assertEquals(0, new BigDecimal("500").compareTo(avg));
    }

    @Test
    void valueIsQuantityTimesAverage_scale4() {
        assertEquals(0, new BigDecimal("28000.0000")
                .compareTo(WacMath.value(new BigDecimal("50"), new BigDecimal("560"))));
    }

    @Test
    void valueDelta_onZeroQty_is_rejected() {
        assertThrows(IllegalArgumentException.class,
                () -> WacMath.averageAfterValueDelta(BigDecimal.ZERO, HUNDRED, new BigDecimal("5000")));
    }

    @Test
    void valueDelta_increases_average_over_stock() {
        // 100 pairs @ 500 = 50,000; +15,000 freight → 650/pair (brief worked example)
        BigDecimal avg = WacMath.averageAfterValueDelta(new BigDecimal("100"),
                new BigDecimal("500"), new BigDecimal("15000"));
        assertEquals(0, new BigDecimal("650.000000").compareTo(avg));
    }

    @Test
    void valueDelta_thatWouldGoNegative_is_rejected() {
        assertThrows(IllegalArgumentException.class,
                () -> WacMath.averageAfterValueDelta(new BigDecimal("100"),
                        new BigDecimal("500"), new BigDecimal("-60000")));
    }

    @Test
    void halfUp_cent_rounding_on_value() {
        // 3 units @ 101.153846 → 303.461538 → scale 4 = 303.4615 (HALF_UP on 5th decimal 3→ stays .4615)
        assertEquals(0, new BigDecimal("303.4615")
                .compareTo(WacMath.value(new BigDecimal("3"), new BigDecimal("101.153846"))));
    }

    @Test
    void multiple_origins_roll_into_one_variant_average() {
        // China batch 20 @ 500, then India batch 30 @ 600 → single WAC 560 (per brief:
        // origin quantities tracked separately, valuation stays variant-level WAC)
        BigDecimal after1 = WacMath.newAverage(BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("20"), new BigDecimal("500"));
        BigDecimal after2 = WacMath.newAverage(new BigDecimal("20"), after1,
                new BigDecimal("30"), new BigDecimal("600"));
        assertEquals(0, new BigDecimal("560.000000").compareTo(after2));
    }
}
