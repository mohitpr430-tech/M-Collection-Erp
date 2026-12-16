package com.mcollection.erp.wholesale;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Pure wholesale math: price resolution (customer-specific priority, quantity
 * tiers, effective fallbacks, no negative prices), available credit and
 * due-date aging buckets.
 */
class CreditMathTest {

    private static CreditMath.PriceCandidate cand(String minQty, String fixed, String disc, String source) {
        return new CreditMath.PriceCandidate(new BigDecimal(minQty),
                fixed == null ? null : new BigDecimal(fixed),
                disc == null ? null : new BigDecimal(disc), source);
    }

    @Test
    void quantityTierPicksHighestQualifyingMinQty() {
        CreditMath.ResolvedPrice r = CreditMath.resolvePrice(new BigDecimal("1499"), List.of(
                cand("1", null, "10", "WHOLESALE"),
                cand("10", "1150", null, "WHOLESALE"),
                cand("50", "1050", null, "DISTRIBUTOR")), new BigDecimal("25"));
        assertEquals(0, new BigDecimal("1150.0000").compareTo(r.unitPrice()));
        assertEquals("WHOLESALE", r.source());
    }

    @Test
    void belowAllTiers_fallsBackToLowestTierPrice() {
        CreditMath.ResolvedPrice r = CreditMath.resolvePrice(new BigDecimal("1499"), List.of(
                cand("1", null, "10", "WHOLESALE"),
                cand("10", "1150", null, "WHOLESALE")), new BigDecimal("5"));
        assertEquals(0, new BigDecimal("1349.1000").compareTo(r.unitPrice()), "1499 − 10% = 1349.10");
    }

    @Test
    void noCandidate_usesMasterPrice() {
        CreditMath.ResolvedPrice r = CreditMath.resolvePrice(new BigDecimal("1499"), List.of(), new BigDecimal("3"));
        assertEquals(0, new BigDecimal("1499.0000").compareTo(r.unitPrice()));
        assertEquals("MASTER", r.source());
    }

    @Test
    void discountAndFixedNeverNegative() {
        CreditMath.ResolvedPrice r = CreditMath.resolvePrice(new BigDecimal("100"), List.of(
                cand("1", null, "150", "SPECIAL")), new BigDecimal("2"));
        assertEquals(0, BigDecimal.ZERO.compareTo(r.unitPrice()), "150% discount clamps to zero");
    }

    @Test
    void customerSpecificBeatsCategoryViaCandidateOrder() {
        // resolver is source-agnostic: the caller orders candidates customer-first;
        // equal minQty → first (max) wins deterministically
        CreditMath.ResolvedPrice r = CreditMath.resolvePrice(new BigDecimal("1499"), List.of(
                cand("1", "1000", null, "CUST-SPECIAL"),
                cand("1", "1150", null, "CATEGORY")), new BigDecimal("2"));
        assertEquals(0, new BigDecimal("1000.0000").compareTo(r.unitPrice()));
        assertEquals("CUST-SPECIAL", r.source());
    }

    @Test
    void availableCredit_neverNegative() {
        assertEquals(0, new BigDecimal("0.0000").compareTo(
                CreditMath.availableCredit(new BigDecimal("50000"), new BigDecimal("60000"))));
        assertEquals(0, new BigDecimal("20000.0000").compareTo(
                CreditMath.availableCredit(new BigDecimal("50000"), new BigDecimal("30000"))));
    }

    @Test
    void agingBuckets_followDueDate() {
        LocalDate today = LocalDate.of(2026, 12, 16);
        assertEquals("NOT_DUE", CreditMath.agingBucket(today.plusDays(5), today, new BigDecimal("100")));
        assertEquals("NOT_DUE", CreditMath.agingBucket(today, today, new BigDecimal("100")));
        assertEquals("1_30", CreditMath.agingBucket(today.minusDays(30), today, new BigDecimal("100")));
        assertEquals("31_60", CreditMath.agingBucket(today.minusDays(45), today, new BigDecimal("100")));
        assertEquals("61_90", CreditMath.agingBucket(today.minusDays(75), today, new BigDecimal("100")));
        assertEquals("ABOVE_90", CreditMath.agingBucket(today.minusDays(120), today, new BigDecimal("100")));
        assertEquals("SETTLED", CreditMath.agingBucket(today.minusDays(120), today, BigDecimal.ZERO),
                "settled invoices do not age");
    }
}
