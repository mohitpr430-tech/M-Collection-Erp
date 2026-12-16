package com.mcollection.erp.gst;

import java.util.regex.Pattern;

/**
 * GSTIN format + checksum validation (15 chars: 2-digit state code, 10-char PAN,
 * entity code, 'Z', mod-36 checksum). FORMAT VALIDITY ONLY — a valid GSTIN is
 * never treated as a verified or active registration; verification_status is a
 * separate, operator-controlled field.
 */
public final class GstinValidator {

    private static final Pattern PATTERN = Pattern.compile(
            "^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z]{1}[1-9A-Z]{1}Z[0-9A-Z]{1}$");

    private static final String CHARSET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    private GstinValidator() {}

    public record Result(boolean valid, String error) {}

    /** @param gstin raw string (null-safe, trimmed, upper-cased inside) */
    public static Result validate(String gstin) {
        if (gstin == null || gstin.isBlank()) return new Result(false, "GSTIN is required");
        String g = gstin.trim().toUpperCase();
        if (g.length() != 15) return new Result(false, "GSTIN must be exactly 15 characters");
        if (!PATTERN.matcher(g).matches()) {
            return new Result(false, "GSTIN format invalid (expected 2-digit state + PAN + entity code + Z + checksum)");
        }
        String stateCode = g.substring(0, 2);
        if (Integer.parseInt(stateCode) < 1 || Integer.parseInt(stateCode) > 38) {
            return new Result(false, "GSTIN state code out of range (01–38)");
        }
        int sum = 0;
        for (int i = 0; i < 14; i++) {
            int value = CHARSET.indexOf(g.charAt(i));
            int factor = (i % 2) + 1;
            int product = value * factor;
            sum += product / CHARSET.length() + product % CHARSET.length();
        }
        char expected = CHARSET.charAt((36 - sum % 36) % 36);
        if (g.charAt(14) != expected) {
            return new Result(false, "GSTIN checksum mismatch");
        }
        return new Result(true, null);
    }

    /** @return the state code portion (first 2 chars) of a format-valid GSTIN, else null */
    public static String stateCode(String gstin) {
        if (gstin == null || gstin.trim().length() != 15) return null;
        return gstin.trim().substring(0, 2);
    }
}
