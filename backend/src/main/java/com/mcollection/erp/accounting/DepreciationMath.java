package com.mcollection.erp.accounting;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Pure straight-line depreciation math (unit-tested, no Spring context).
 * Monthly charge = (cost − residual) / life_months, scale 4 HALF_UP; the
 * final month absorbs the rounding remainder so the schedule closes exactly
 * at the residual value.
 */
public final class DepreciationMath {

    private DepreciationMath() {}

    public static BigDecimal monthlyCharge(BigDecimal cost, BigDecimal residual, int lifeMonths) {
        return cost.subtract(residual)
                .divide(BigDecimal.valueOf(lifeMonths), 4, RoundingMode.HALF_UP);
    }

    /** @param month 1-based schedule month (1..lifeMonths) */
    public static BigDecimal chargeForMonth(BigDecimal cost, BigDecimal residual,
                                            int lifeMonths, int month) {
        if (month < 1 || month > lifeMonths) return BigDecimal.ZERO;
        BigDecimal monthly = monthlyCharge(cost, residual, lifeMonths);
        if (month == lifeMonths) {
            BigDecimal posted = monthly.multiply(BigDecimal.valueOf(lifeMonths - 1L));
            return cost.subtract(residual).subtract(posted).max(BigDecimal.ZERO)
                    .setScale(4, RoundingMode.HALF_UP);
        }
        return monthly;
    }
}
