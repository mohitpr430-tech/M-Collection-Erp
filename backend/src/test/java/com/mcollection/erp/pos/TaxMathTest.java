package com.mcollection.erp.pos;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * POS money math — includes the brief's mandatory tax scenarios: GST off,
 * exclusive vs inclusive pricing, CGST/SGST split with odd-paise preservation,
 * IGST for inter-state, invoice-level discount and change due.
 */
class TaxMathTest {

    @Test
    void gstDisabled_meansZeroTax_andFullTotal() {
        TaxMath.LineTax t = TaxMath.lineTax(false, false, false, new BigDecimal("1600"), new BigDecimal("5"));
        assertEquals(0, new BigDecimal("1600.0000").compareTo(t.taxable()));
        assertEquals(0, BigDecimal.ZERO.compareTo(t.cgst()));
        assertEquals(0, BigDecimal.ZERO.compareTo(t.sgst()));
        assertEquals(0, BigDecimal.ZERO.compareTo(t.igst()));
        assertEquals(0, new BigDecimal("1600.0000").compareTo(t.lineTotal()));
    }

    @Test
    void exclusiveTax_addsTaxOnTop_intraState_splitsEvenly() {
        TaxMath.LineTax t = TaxMath.lineTax(true, false, false, new BigDecimal("1000"), new BigDecimal("5"));
        assertEquals(0, new BigDecimal("1000.0000").compareTo(t.taxable()));
        assertEquals(0, new BigDecimal("25.00").compareTo(t.cgst()));
        assertEquals(0, new BigDecimal("25.00").compareTo(t.sgst()));
        assertEquals(0, BigDecimal.ZERO.compareTo(t.igst()));
        assertEquals(0, new BigDecimal("1050.0000").compareTo(t.lineTotal()));
    }

    @Test
    void inclusiveTax_extractsTaxFromGross() {
        // 1050 gross @5% inclusive → taxable 1000, tax 50
        TaxMath.LineTax t = TaxMath.lineTax(true, true, false, new BigDecimal("1050"), new BigDecimal("5"));
        assertEquals(0, new BigDecimal("1000.0000").compareTo(t.taxable()));
        assertEquals(0, new BigDecimal("25.00").compareTo(t.cgst()));
        assertEquals(0, new BigDecimal("25.00").compareTo(t.sgst()));
        assertEquals(0, new BigDecimal("1050.0000").compareTo(t.lineTotal()), "inclusive keeps the payable amount");
    }

    @Test
    void oddPaise_landsOnSgst_sumIsPreserved() {
        // 100.15 @5% = 5.0075 → 5.01; halves 2.505 → CGST 2.51 (HALF_UP), SGST 2.50 (remainder)
        TaxMath.LineTax t = TaxMath.lineTax(true, false, false, new BigDecimal("100.15"), new BigDecimal("5"));
        assertEquals(0, new BigDecimal("2.51").compareTo(t.cgst()));
        assertEquals(0, new BigDecimal("2.50").compareTo(t.sgst()));
        assertEquals(0, new BigDecimal("5.01").compareTo(t.cgst().add(t.sgst())), "CGST+SGST must equal the full tax");
    }

    @Test
    void interState_fullAmountIsIgst() {
        TaxMath.LineTax t = TaxMath.lineTax(true, false, true, new BigDecimal("1000"), new BigDecimal("18"));
        assertEquals(0, new BigDecimal("180.00").compareTo(t.igst()));
        assertEquals(0, BigDecimal.ZERO.compareTo(t.cgst()));
        assertEquals(0, BigDecimal.ZERO.compareTo(t.sgst()));
        assertEquals(0, new BigDecimal("1180.0000").compareTo(t.lineTotal()));
    }

    @Test
    void itemDiscount_reducesPriceProportionally() {
        assertEquals(0, new BigDecimal("85.0000").compareTo(
                TaxMath.priceAfterDiscount(new BigDecimal("100"), new BigDecimal("15"))));
        assertEquals(0, new BigDecimal("100.0000").compareTo(
                TaxMath.priceAfterDiscount(new BigDecimal("100"), BigDecimal.ZERO)));
    }

    @Test
    void invoiceDiscount_reducesGrandTotal_neverNegative() {
        assertEquals(0, new BigDecimal("1550.0000").compareTo(
                TaxMath.grandTotal(new BigDecimal("1600"), new BigDecimal("50"))));
        assertEquals(0, BigDecimal.ZERO.compareTo(
                TaxMath.grandTotal(new BigDecimal("100"), new BigDecimal("500"))));
    }

    @Test
    void changeDue_onlyPositive() {
        assertEquals(0, new BigDecimal("400.0000").compareTo(
                TaxMath.changeDue(new BigDecimal("2000"), new BigDecimal("1600"))));
        assertEquals(0, BigDecimal.ZERO.compareTo(
                TaxMath.changeDue(new BigDecimal("100"), new BigDecimal("1600"))));
    }

    @Test
    void collected_isCashPlusVerified() {
        assertEquals(0, new BigDecimal("1600.0000").compareTo(
                TaxMath.collected(new BigDecimal("700"), new BigDecimal("900"))));
    }

    @Test
    void fractionalQuantity_pricingStaysExact() {
        TaxMath.LineTax t = TaxMath.lineTax(true, false, false, new BigDecimal("750.75"), new BigDecimal("12"));
        // tax = 90.09
        assertEquals(0, new BigDecimal("45.05").compareTo(t.cgst()));
        assertEquals(0, new BigDecimal("45.04").compareTo(t.sgst()));
        assertEquals(0, new BigDecimal("840.8400").compareTo(t.lineTotal()));
    }
}
