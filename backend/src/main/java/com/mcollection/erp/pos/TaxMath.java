package com.mcollection.erp.pos;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * POS money math — pure functions, BigDecimal only.
 * Money scale 4; per-tax-component rounding scale 2 HALF_UP.
 * No float/double anywhere near money.
 */
public final class TaxMath {

    private TaxMath() {}

    /** Effective unit price after a percentage discount, scale 4. */
    public static BigDecimal priceAfterDiscount(BigDecimal unitPrice, BigDecimal discountPercent) {
        BigDecimal net = nz(unitPrice).multiply(BigDecimal.ONE.subtract(
                nz(discountPercent).divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP)));
        return net.setScale(4, RoundingMode.HALF_UP);
    }

    /**
     * One line's tax split. GST disabled → all zeros. Inclusive: gross / (1 + rate);
     * exclusive: tax added on top. CGST/SGST each half for intra-state; IGST full for inter-state.
     */
    public record LineTax(BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal lineTotal) {}

    public static LineTax lineTax(boolean gstEnabled, boolean taxInclusive, boolean interState,
                                  BigDecimal gross, BigDecimal taxRatePercent) {
        if (!gstEnabled || nz(taxRatePercent).signum() == 0) {
            return new LineTax(scale4(gross), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, scale4(gross));
        }
        BigDecimal rate = nz(taxRatePercent).divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP);
        BigDecimal taxable;
        if (taxInclusive) {
            taxable = gross.divide(BigDecimal.ONE.add(rate), 4, RoundingMode.HALF_UP);
        } else {
            taxable = scale4(gross);
        }
        BigDecimal tax = taxable.multiply(rate).setScale(2, RoundingMode.HALF_UP);
        if (interState) {
            return new LineTax(taxable, BigDecimal.ZERO, BigDecimal.ZERO, tax, taxable.add(tax).setScale(4, RoundingMode.HALF_UP));
        }
        BigDecimal half = tax.divide(new BigDecimal("2"), 2, RoundingMode.HALF_UP);
        BigDecimal other = tax.subtract(half); // odd-paise remainder lands on SGST, Σ preserved
        return new LineTax(taxable, half, other, BigDecimal.ZERO, taxable.add(tax).setScale(4, RoundingMode.HALF_UP));
    }

    /** Σ of line totals minus the invoice-level discount — never below zero. */
    public static BigDecimal grandTotal(BigDecimal sumLineTotals, BigDecimal invoiceDiscount) {
        BigDecimal total = nz(sumLineTotals).subtract(nz(invoiceDiscount));
        return total.signum() < 0 ? BigDecimal.ZERO : total.setScale(4, RoundingMode.HALF_UP);
    }

    /** Collected = CASH payments + verified (PAID) electronic payments. */
    public static BigDecimal collected(BigDecimal cashApplied, BigDecimal paidElectronic) {
        return nz(cashApplied).add(nz(paidElectronic)).setScale(4, RoundingMode.HALF_UP);
    }

    public static BigDecimal changeDue(BigDecimal cashTendered, BigDecimal cashApplied) {
        BigDecimal change = nz(cashTendered).subtract(nz(cashApplied));
        return change.signum() < 0 ? BigDecimal.ZERO : change.setScale(4, RoundingMode.HALF_UP);
    }

    private static BigDecimal scale4(BigDecimal v) {
        return nz(v).setScale(4, RoundingMode.HALF_UP);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
