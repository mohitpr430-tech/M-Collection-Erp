package com.mcollection.erp.gst;

import java.util.Map;

/**
 * Place-of-supply determination (deterministic, rule-based — never a bare
 * shipping-address lookup). For a registered recipient the place of supply is
 * the recipient's REGISTERED state; for unregistered B2C it is the ship-to
 * state. Exports are zero-rated supplies with a country outside India.
 */
public final class PlaceOfSupply {

    private PlaceOfSupply() {}

    public record Decision(String supplyType, String posStateCode, boolean interState, String rule) {}

    /**
     * @param customerRegistered true when the customer has a valid-format GSTIN
     * @param customerRegisteredStateCode recipient's registered state (may be null)
     * @param shipToStateCode delivery state (B2C fallback)
     * @param exportSupply true when delivery destination is outside India
     */
    public static Decision determine(boolean customerRegistered, String customerRegisteredStateCode,
                                     String shipToStateCode, String sellerHomeStateCode,
                                     boolean exportSupply, boolean reverseCharge) {
        if (exportSupply) {
            return new Decision("EXPORT", null, true, "Section 10(1)(a)/(b) — export: zero-rated, place of supply outside India");
        }
        if (customerRegistered && customerRegisteredStateCode != null && !customerRegisteredStateCode.isBlank()) {
            boolean inter = sellerHomeStateCode == null || !sellerHomeStateCode.equalsIgnoreCase(customerRegisteredStateCode);
            return new Decision("B2B", customerRegisteredStateCode, inter,
                    "Place of supply = recipient's registered location");
        }
        String pos = shipToStateCode == null || shipToStateCode.isBlank() ? sellerHomeStateCode : shipToStateCode;
        boolean inter = sellerHomeStateCode != null && pos != null && !sellerHomeStateCode.equalsIgnoreCase(pos);
        return new Decision("B2C", pos, inter,
                "Place of supply = delivery/ship-to location for unregistered recipient");
    }

    /** Union territories (UTGST applies instead of SGST) — official codes. */
    private static final java.util.Set<String> UT_STATE_CODES =
            java.util.Set.of("01", "04", "07", "26", "31", "34", "35", "38");

    public static boolean isUnionTerritory(String stateCode) {
        return stateCode != null && UT_STATE_CODES.contains(stateCode);
    }

    /** Official GST state codes with common name spellings (normalized lookup). */
    private static final Map<String, String> STATE_CODE_BY_NAME = Map.ofEntries(
            Map.entry("JAMMU AND KASHMIR", "01"), Map.entry("JAMMU & KASHMIR", "01"),
            Map.entry("HIMACHAL PRADESH", "02"), Map.entry("PUNJAB", "03"),
            Map.entry("CHANDIGARH", "04"), Map.entry("UTTARAKHAND", "05"),
            Map.entry("UTTARANCHAL", "05"), Map.entry("HARYANA", "06"),
            Map.entry("DELHI", "07"), Map.entry("NCT OF DELHI", "07"),
            Map.entry("RAJASTHAN", "08"), Map.entry("UTTAR PRADESH", "09"),
            Map.entry("BIHAR", "10"), Map.entry("SIKKIM", "11"),
            Map.entry("ARUNACHAL PRADESH", "12"), Map.entry("NAGALAND", "13"),
            Map.entry("MANIPUR", "14"), Map.entry("MIZORAM", "15"),
            Map.entry("TRIPURA", "16"), Map.entry("MEGHALAYA", "17"),
            Map.entry("ANDAMAN AND NICOBAR ISLANDS", "35"), Map.entry("ANDAMAN & NICOBAR", "35"),
            Map.entry("WEST BENGAL", "19"), Map.entry("JHARKHAND", "20"),
            Map.entry("ODISHA", "21"), Map.entry("ORISSA", "21"),
            Map.entry("CHHATTISGARH", "22"), Map.entry("MADHYA PRADESH", "23"),
            Map.entry("GUJARAT", "24"), Map.entry("DAMAN AND DIU", "25"),
            Map.entry("DADRA AND NAGAR HAVELI AND DAMAN AND DIU", "26"),
            Map.entry("DADRA & NAGAR HAVELI AND DAMAN & DIU", "26"),
            Map.entry("MAHARASHTRA", "27"), Map.entry("KARNATAKA", "29"),
            Map.entry("GOA", "30"), Map.entry("LAKSHADWEEP", "31"),
            Map.entry("KERALA", "32"), Map.entry("TAMIL NADU", "33"), Map.entry("TAMILNADU", "33"),
            Map.entry("PUDUCHERRY", "34"), Map.entry("PONDICHERRY", "34"),
            Map.entry("TELANGANA", "36"), Map.entry("ANDHRA PRADESH", "37"), Map.entry("LADAKH", "38"));

    /**
     * Accepts a 2-digit state code or a state name and returns the official
     * GST state code, or null when unmapped. Legacy masters (Phase 1/5) store
     * state NAMES — this normalization keeps snapshots within varchar(2).
     */
    public static String normalizeStateCode(String nameOrCode) {
        if (nameOrCode == null) return null;
        String v = nameOrCode.trim().toUpperCase();
        if (v.matches("[0-9]{2}")) return v;
        return STATE_CODE_BY_NAME.get(v);
    }
}
