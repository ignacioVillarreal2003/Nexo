package com.nexo.authentication.domain.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

public class StrongPasswordValidator implements ConstraintValidator<StrongPassword, String> {

    private static final Pattern LOWERCASE = Pattern.compile("[a-z]");
    private static final Pattern UPPERCASE = Pattern.compile("[A-Z]");
    private static final Pattern DIGIT = Pattern.compile("[0-9]");
    private static final Pattern SPECIAL = Pattern.compile("[^A-Za-z0-9]");

    /** bcrypt only uses the first 72 bytes of a password, so anything longer would be silently truncated. */
    static final int MAXIMUM_BYTES = 72;

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        return value == null || isStrong(value);
    }

    public static boolean isStrong(String value) {
        return value != null
                && value.length() >= 8
                && value.getBytes(StandardCharsets.UTF_8).length <= MAXIMUM_BYTES
                && LOWERCASE.matcher(value).find()
                && UPPERCASE.matcher(value).find()
                && DIGIT.matcher(value).find()
                && SPECIAL.matcher(value).find();
    }
}
