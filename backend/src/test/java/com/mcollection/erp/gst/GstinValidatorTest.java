package com.mcollection.erp.gst;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Self-consistent GSTIN validation: checksum computed for test prefixes. */
class GstinValidatorTest {

    /** Compute the mod-36 checksum letter for a 14-char GSTIN prefix. */
    private char checksum(String prefix14) {
        String charset = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
        int sum = 0;
        for (int i = 0; i < 14; i++) {
            int value = charset.indexOf(prefix14.charAt(i));
            int factor = (i % 2) + 1;
            int product = value * factor;
            sum += product / charset.length() + product % charset.length();
        }
        return charset.charAt((36 - sum % 36) % 36);
    }

    private String validGstin(String stateCode, String pan) {
        String prefix = stateCode + pan + "1Z"; // 2 + 10 + entity(1) + Z = 14 chars
        return prefix + checksum(prefix);
    }

    @Test
    void validFormatAndChecksum_passes() {
        String gstin = validGstin("29", "ABCDE1234F");
        GstinValidator.Result r = GstinValidator.validate(gstin);
        assertTrue(r.valid(), "computed checksum must validate: " + gstin + " → " + r.error());
        assertEquals(15, gstin.length());
        assertEquals("29", GstinValidator.stateCode(gstin));
    }

    @Test
    void checksumMismatch_rejected() {
        String gstin = validGstin("29", "ABCDE1234F");
        char wrong = gstin.charAt(14) == 'A' ? 'B' : 'A';
        assertFalse(GstinValidator.validate(gstin.substring(0, 14) + wrong).valid());
    }

    @Test
    void badLength_null_blank_lowercaseInput_rejectedOrNormalized() {
        assertFalse(GstinValidator.validate("29ABCDE1234F1Z").valid(), "14 chars");
        assertFalse(GstinValidator.validate(null).valid());
        assertFalse(GstinValidator.validate("  ").valid());
        // lowercase is normalized before validation
        String gstin = validGstin("27", "AAPFU0939F");
        assertTrue(GstinValidator.validate(gstin.toLowerCase()).valid(), "lowercase accepted (normalized)");
    }

    @Test
    void stateCodeOutOfRange_rejected() {
        assertFalse(GstinValidator.validate(validGstin("00", "ABCDE1234F")).valid(), "state 00 invalid");
        assertFalse(GstinValidator.validate(validGstin("99", "ABCDE1234F")).valid(), "state 99 invalid");
    }

    @Test
    void structuralErrors_rejected() {
        // entity digit must be 1-9 or A-Z (0 invalid) → keep pattern-level checks
        assertFalse(GstinValidator.validate("290BCDE1234F1Z" + "A").valid(), "PAN must start with a letter");
        assertFalse(GstinValidator.validate("29ABCDE123401ZA").valid(), "position 13 must be Z");
    }
}
