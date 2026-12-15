package com.mcollection.erp.identity.auth;

import com.mcollection.erp.shared.api.ApiExceptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/** Password policy unit tests — mirrors the UI validator rules. */
class PasswordPolicyTest {

    @Test
    void acceptsStrongPassword() {
        assertDoesNotThrow(() -> PasswordPolicy.validate("MCollection2026"));
        assertDoesNotThrow(() -> PasswordPolicy.validate("abc1234567"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"short1", "onlylettersn digits missing", "1234567890", "abcdefghij"})
    void rejectsWeakPasswords(String password) {
        assertThrows(ApiExceptions.ValidationException.class, () -> PasswordPolicy.validate(password));
    }
}
