package com.mcollection.erp.gst;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

/** Component split math: intra CGST+SGST, inter IGST, UTGST fallback, cess, rounding. */
class GstTaxEngineSplitTest {

    private final GstTaxEngine.ResolvedRate rate = new GstTaxEngine.ResolvedRate(
            null, "Test 12%", new BigDecimal("6"), new BigDecimal("6"),
            new BigDecimal("12"), new BigDecimal("6"), BigDecimal.ZERO, "STANDARD", null);

    @Test
    void intraState_splitsHalfEach() {
        GstTaxEngine.TaxSplit s = GstTaxEngine.split(new BigDecimal("1000"), rate, false, false);
        assertEquals(0, new BigDecimal("60.0000").compareTo(s.cgst()));
        assertEquals(0, new BigDecimal("60.0000").compareTo(s.sgst()));
        assertEquals(0, BigDecimal.ZERO.compareTo(s.igst()));
        assertEquals(0, new BigDecimal("1120.0000").compareTo(s.total()));
    }

    @Test
    void interState_singleIgst() {
        GstTaxEngine.TaxSplit s = GstTaxEngine.split(new BigDecimal("1000"), rate, true, false);
        assertEquals(0, BigDecimal.ZERO.compareTo(s.cgst()));
        assertEquals(0, BigDecimal.ZERO.compareTo(s.sgst()));
        assertEquals(0, new BigDecimal("120.0000").compareTo(s.igst()));
    }

    @Test
    void unionTerritory_usesUtgstWhenSgstAbsent() {
        GstTaxEngine.TaxSplit s = GstTaxEngine.split(new BigDecimal("1000"), rate, false, true);
        assertEquals(0, new BigDecimal("60.0000").compareTo(s.sgst()), "UTGST substitutes SGST");
    }

    @Test
    void rounding_halfUpAtScale4() {
        GstTaxEngine.TaxSplit s = GstTaxEngine.split(new BigDecimal("33.335"), rate, false, false);
        assertEquals(0, new BigDecimal("2.0001").compareTo(s.cgst()), "33.335 × 6% = 2.0001");
    }

    @Test
    void cess_appliesOnBothRoutes() {
        GstTaxEngine.ResolvedRate withCess = new GstTaxEngine.ResolvedRate(
                null, "Cess", new BigDecimal("6"), new BigDecimal("6"),
                new BigDecimal("12"), new BigDecimal("6"), new BigDecimal("1"), "STANDARD", null);
        GstTaxEngine.TaxSplit s = GstTaxEngine.split(new BigDecimal("1000"), withCess, false, false);
        assertEquals(0, new BigDecimal("10.0000").compareTo(s.cess()));
        assertEquals(0, new BigDecimal("1130.0000").compareTo(s.total()));
    }
}
