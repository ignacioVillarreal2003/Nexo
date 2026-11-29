package com.nexo.authentication.domain.validation;

import com.nexo.authentication.domain.validation.StrongPasswordValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class StrongPasswordValidatorTest {

    private StrongPasswordValidator validator;

    @BeforeEach
    void setUp() {
        validator = new StrongPasswordValidator();
    }

    @ParameterizedTest
    @ValueSource(strings = {"S3cure!Pass", "Another#1x", "Aa1!aaaa"})
    void acceptsStrongPasswords(String password) {
        assertThat(validator.isValid(password, null)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "short1!",
            "alllowercase1!",
            "ALLUPPERCASE1!",
            "NoDigits!!aa",
            "NoSpecial11aa"
    })
    void rejectsWeakPasswords(String password) {
        assertThat(validator.isValid(password, null)).isFalse();
    }

    @Test
    void nullIsDelegatedToNotBlank() {
        assertThat(validator.isValid(null, null)).isTrue();
    }

    @Test
    void rejectsOverlongPasswords() {
        String overlong = "Aa1!" + "x".repeat(130);
        assertThat(validator.isValid(overlong, null)).isFalse();
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("rejects passwords longer than the 72 bytes bcrypt actually uses")
    void rejectsPasswordsBcryptWouldTruncate() {
        String seventyTwoBytes = "Aa1!" + "x".repeat(68);
        org.assertj.core.api.Assertions.assertThat(StrongPasswordValidator.isStrong(seventyTwoBytes)).isTrue();
        org.assertj.core.api.Assertions.assertThat(StrongPasswordValidator.isStrong(seventyTwoBytes + "x")).isFalse();
        org.assertj.core.api.Assertions.assertThat(StrongPasswordValidator.isStrong("Aa1!" + "ñ".repeat(35))).isFalse();
    }
}
