package com.mcollection.erp.identity.auth;

import com.mcollection.erp.shared.api.ApiExceptions;

/** Password strength policy. Matches the UI validator (kept in one place). */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 10;

    private PasswordPolicy() {}

    public static void validate(String password) {
        if (password == null || password.length() < MIN_LENGTH) {
            throw new ApiExceptions.ValidationException("Password must be at least " + MIN_LENGTH + " characters long");
        }
        boolean hasLetter = password.chars().anyMatch(Character::isLetter);
        boolean hasDigit = password.chars().anyMatch(Character::isDigit);
        if (!hasLetter || !hasDigit) {
            throw new ApiExceptions.ValidationException("Password must contain both letters and digits");
        }
    }
}
