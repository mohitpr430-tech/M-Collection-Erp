package com.mcollection.erp.gst;

import java.util.regex.Pattern;

/** HSN code format rules: 4, 6 or 8 digits (8-digit is the current trade norm). */
public final class HsnValidator {

    private static final Pattern PATTERN = Pattern.compile("^[0-9]{4}([0-9]{2}([0-9]{2})?)?$");

    private HsnValidator() {}

    public static boolean validFormat(String hsn) {
        return hsn != null && PATTERN.matcher(hsn.trim()).matches();
    }

    public static String normalize(String hsn) {
        return hsn == null ? null : hsn.trim();
    }
}
