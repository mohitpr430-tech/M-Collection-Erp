package com.mcollection.erp.warehouse;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Pure capacity math (unit-tested): pair-equivalent consumption per packaging
 * with a documented fallback chain — explicit BOX/WITHOUT_BOX rule, then the
 * DEFAULT rule, then 1.0. Never assumes every pair occupies identical space.
 */
public final class CapacityCalculator {

    private CapacityCalculator() {}

    public static final String PACKAGING_DEFAULT = "DEFAULT";
    public static final String PACKAGING_BOX = "BOX";
    public static final String PACKAGING_WITHOUT_BOX = "WITHOUT_BOX";

    /** Consumption (pair-equivalents) for one item of the given packaging. */
    public static BigDecimal unitsForItem(String packaging, List<LocationCapacityRule> rules) {
        String p = packaging == null || packaging.isBlank() ? PACKAGING_DEFAULT : packaging;
        for (LocationCapacityRule r : rules) {
            if (p.equals(r.getPackaging())) return r.getUnitsPerItem();
        }
        for (LocationCapacityRule r : rules) {
            if (PACKAGING_DEFAULT.equals(r.getPackaging())) return r.getUnitsPerItem();
        }
        return BigDecimal.ONE;
    }

    /** Total pair-equivalents consumed by a list of (packaging → quantity) entries. */
    public static BigDecimal consumedUnits(Map<String, BigDecimal> quantityByPackaging, List<LocationCapacityRule> rules) {
        BigDecimal total = BigDecimal.ZERO;
        for (var e : quantityByPackaging.entrySet()) {
            total = total.add(unitsForItem(e.getKey(), rules).multiply(e.getValue()));
        }
        return total;
    }
}
