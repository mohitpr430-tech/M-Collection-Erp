package com.mcollection.erp.costing;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Perpetual moving weighted-average math — pure functions, BigDecimal only.
 * Scale 6 (HALF_UP) for unit costs; totals scale 4. No float/double anywhere.
 */
public final class WacMath {

    private WacMath() {}

    /**
     * New average cost = ((existingQty × existingAvg) + (newQty × newUnitCost))
     *                    / (existingQty + newQty)
     */
    public static BigDecimal newAverage(BigDecimal existingQty, BigDecimal existingAvg,
                                        BigDecimal newQty, BigDecimal newUnitCost) {
        BigDecimal totalQty = nz(existingQty).add(nz(newQty));
        if (totalQty.signum() == 0) return nz(existingAvg);
        if (nz(existingQty).signum() == 0) return nz(newUnitCost).setScale(6, RoundingMode.HALF_UP);
        BigDecimal existingValue = nz(existingQty).multiply(nz(existingAvg));
        BigDecimal newValue = nz(newQty).multiply(nz(newUnitCost));
        return existingValue.add(newValue)
                .divide(totalQty, 6, RoundingMode.HALF_UP);
    }

    /** Spread a value-only delta (landed cost) over the quantity on hand. */
    public static BigDecimal averageAfterValueDelta(BigDecimal qtyOnHand, BigDecimal currentAvg,
                                                    BigDecimal valueDelta) {
        if (nz(qtyOnHand).signum() <= 0) {
            throw new IllegalArgumentException(
                    "Value adjustments require stock on hand; qty=" + qtyOnHand);
        }
        BigDecimal totalValue = nz(qtyOnHand).multiply(nz(currentAvg)).add(nz(valueDelta));
        if (totalValue.signum() < 0) {
            throw new IllegalArgumentException("Adjustment would make total inventory value negative");
        }
        return totalValue.divide(nz(qtyOnHand), 6, RoundingMode.HALF_UP);
    }

    public static BigDecimal value(BigDecimal qty, BigDecimal avgCost) {
        return nz(qty).multiply(nz(avgCost)).setScale(4, RoundingMode.HALF_UP);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
