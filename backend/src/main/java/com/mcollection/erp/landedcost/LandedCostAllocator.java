package com.mcollection.erp.landedcost;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;

/**
 * Landed-cost allocation math — pure functions (unit-testable, no Spring).
 * Rounding residuals are pushed onto the LAST target so Σallocations == charge amount exactly.
 */
public final class LandedCostAllocator {

    public record Target(UUID grnLineId, UUID variantId, BigDecimal qty, BigDecimal value, BigDecimal weight) {}

    private LandedCostAllocator() {}

    public static List<Allocated> byQuantity(BigDecimal amount, List<Target> targets) {
        return proportional(amount, targets, t -> t.qty());
    }

    public static List<Allocated> byValue(BigDecimal amount, List<Target> targets) {
        return proportional(amount, targets, t -> t.value());
    }

    public static List<Allocated> byWeight(BigDecimal amount, List<Target> targets) {
        return proportional(amount, targets, t -> t.weight());
    }

    private static List<Allocated> proportional(BigDecimal amount, List<Target> targets,
                                                java.util.function.Function<Target, BigDecimal> basis) {
        BigDecimal total = targets.stream().map(basis::apply).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.signum() <= 0) {
            throw new IllegalArgumentException("Allocation basis total must be positive");
        }
        var out = new java.util.ArrayList<Allocated>();
        BigDecimal allocated = BigDecimal.ZERO;
        for (int i = 0; i < targets.size(); i++) {
            Target t = targets.get(i);
            if (i == targets.size() - 1) {
                BigDecimal last = amount.subtract(allocated);
                out.add(new Allocated(t, last));
                allocated = allocated.add(last);
            } else {
                BigDecimal share = amount.multiply(basis.apply(t))
                        .divide(total, 4, RoundingMode.HALF_UP);
                out.add(new Allocated(t, share));
                allocated = allocated.add(share);
            }
        }
        return out;
    }

    /** Validate user-supplied manual amounts: Σ must equal the charge amount exactly (scale 4). */
    public static List<Allocated> manual(BigDecimal amount, List<Allocated> manualRows) {
        BigDecimal sum = manualRows.stream().map(Allocated::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (sum.compareTo(amount) != 0) {
            throw new IllegalArgumentException(
                    "Manual allocation total " + sum + " must equal the charge amount " + amount);
        }
        return manualRows;
    }

    public record Allocated(Target target, BigDecimal amount) {}
}
