package com.mcollection.erp.wholesale;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;

/**
 * Wholesale money/credit math — pure functions, BigDecimal only.
 * Money scale 4; per-tax-component rounding via Phase 4 TaxMath.
 */
public final class CreditMath {

    private CreditMath() {}

    /** Price candidates from price lists (already filtered to the effective window). */
    public record PriceCandidate(BigDecimal minQty, BigDecimal fixedPrice, BigDecimal discountPercent, String source) {}

    public record ResolvedPrice(BigDecimal unitPrice, BigDecimal minQty, String source) {}

    /**
     * Resolution order (PRICE-LIST-RULES.md): among candidates with minQty ≤ qty
     * take the highest minQty (caller supplies priority order; first wins ties).
     * fixed_price wins over discount_percent; discount applies to the master price.
     * Never negative. No candidate → master price fallback.
     */
    public static ResolvedPrice resolvePrice(BigDecimal masterPrice, List<PriceCandidate> candidates, BigDecimal qty) {
        BigDecimal q = nz(qty);
        return candidates.stream()
                .filter(c -> nz(c.minQty()).compareTo(q) <= 0)
                .max(Comparator.comparing(PriceCandidate::minQty))
                .map(c -> {
                    BigDecimal price = c.fixedPrice() != null
                            ? c.fixedPrice()
                            : nz(masterPrice).multiply(BigDecimal.ONE.subtract(
                                    nz(c.discountPercent()).divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP)));
                    if (price.signum() < 0) price = BigDecimal.ZERO;
                    return new ResolvedPrice(price.setScale(4, RoundingMode.HALF_UP), c.minQty(), c.source());
                })
                .orElse(new ResolvedPrice(nz(masterPrice).setScale(4, RoundingMode.HALF_UP), BigDecimal.ONE, "MASTER"));
    }

    /** Available Credit = Approved Credit Limit − Current Credit Exposure (never below zero). */
    public static BigDecimal availableCredit(BigDecimal creditLimit, BigDecimal exposure) {
        BigDecimal avail = nz(creditLimit).subtract(nz(exposure));
        return avail.signum() < 0 ? BigDecimal.ZERO : avail.setScale(4, RoundingMode.HALF_UP);
    }

    /** Aging bucket by invoice DUE date (never creation date when a due date exists). */
    public static String agingBucket(LocalDate dueDate, LocalDate today, BigDecimal outstanding) {
        if (nz(outstanding).signum() <= 0) return "SETTLED";
        if (dueDate == null) return "NOT_DUE";
        long days = ChronoUnit.DAYS.between(dueDate, today);
        if (days <= 0) return "NOT_DUE";
        if (days <= 30) return "1_30";
        if (days <= 60) return "31_60";
        if (days <= 90) return "61_90";
        return "ABOVE_90";
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
