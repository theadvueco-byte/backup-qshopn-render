package com.synix.uwait_backend.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Sign-up rules from the Register test sheet (names, emails, passwords, captcha fields). */
class RegisterRulesTest {

    private static Validator validator;

    @BeforeAll
    static void setUp() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    private static RegisterRequest valid() {
        RegisterRequest r = new RegisterRequest();
        r.setFullName("Dharan Kumar");
        r.setEmail("dharan@example.com");
        r.setPassword("Test@1234");
        r.setConfirmPassword("Test@1234");
        r.setCaptchaId("id");
        r.setCaptchaAnswer("ABCDE");
        return r;
    }

    private static Set<ConstraintViolation<RegisterRequest>> check(RegisterRequest r) {
        return validator.validate(r);
    }

    private static boolean hasErrorOn(RegisterRequest r, String field) {
        return check(r).stream().anyMatch(v -> v.getPropertyPath().toString().equals(field));
    }

    @Test
    void validRequestPasses() {
        assertTrue(check(valid()).isEmpty());
    }

    @Test
    void phoneIsNotRequiredAnyMore() {
        RegisterRequest r = valid();
        r.setPhone(null);
        assertTrue(check(r).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Dharan Kumar", "Dharan", "S. Kumar", "Anne-Marie O'Neil", "தரன் குமார்", "Jo", "Anne\u2019s Shop"})
    void goodNamesAreAccepted(String name) {
        RegisterRequest r = valid();
        r.setFullName(name);
        assertFalse(hasErrorOn(r, "fullName"), name);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "     ", "12345", "@#$%^&*", "D", "<script>alert(1)</script>", "' OR '1'='1"})
    void badNamesAreRejected(String name) {
        RegisterRequest r = valid();
        r.setFullName(name);
        assertTrue(hasErrorOn(r, "fullName"), name);
    }

    @Test
    void nameLengthLimits() {
        RegisterRequest r = valid();
        r.setFullName("A".repeat(50));
        assertFalse(hasErrorOn(r, "fullName"));
        r.setFullName("A".repeat(51));
        assertTrue(hasErrorOn(r, "fullName"));
    }

    @Test
    void spacesAroundNameAndEmailAreTrimmed() {
        RegisterRequest r = valid();
        r.setFullName("  Dharan Kumar  ");
        r.setEmail("  dharan@example.com  ");
        assertEquals("Dharan Kumar", r.getFullName());
        assertEquals("dharan@example.com", r.getEmail());
        assertTrue(check(r).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"user@gmail.com", "yourname.qa+01@gmail.com", "user@mail.company.co.in", "USER@GMAIL.COM", "a_b-c@sub.example.org"})
    void goodEmailsAreAccepted(String email) {
        RegisterRequest r = valid();
        r.setEmail(email);
        assertFalse(hasErrorOn(r, "email"), email);
    }

    @ParameterizedTest
    @ValueSource(strings = {"usergmail.com", "user@", "@gmail.com", "user@gmail", "user@@gmail.com", "us er@gmail.com", "user@gmail..com", ".user@gmail.com", "user.@gmail.com", "user..name@gmail.com"})
    void badEmailsAreRejected(String email) {
        RegisterRequest r = valid();
        r.setEmail(email);
        assertTrue(hasErrorOn(r, "email"), email);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Test@1234", "Test@123", "Aa1!aaaa", "Zz9#xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx"})
    void goodPasswordsAreAccepted(String password) {
        RegisterRequest r = valid();
        r.setPassword(password);
        r.setConfirmPassword(password);
        assertFalse(hasErrorOn(r, "password"), password);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "        ", "Test@12", "test@1234", "TEST@1234", "Test@abcd", "Test12345"})
    void weakPasswordsAreRejected(String password) {
        RegisterRequest r = valid();
        r.setPassword(password);
        assertTrue(hasErrorOn(r, "password"), "[" + password + "]");
    }

    @Test
    void passwordAboveMaximumLengthIsRejectedNotCut() {
        RegisterRequest r = valid();
        r.setPassword("Aa1!" + "x".repeat(61)); // 65 characters
        assertTrue(hasErrorOn(r, "password"));
    }

    @Test
    void captchaFieldsAreRequired() {
        RegisterRequest r = valid();
        r.setCaptchaId(null);
        r.setCaptchaAnswer("");
        assertTrue(hasErrorOn(r, "captchaId"));
        assertTrue(hasErrorOn(r, "captchaAnswer"));
    }

    @Test
    void otpMustBeSixDigits() {
        OtpVerifyRequest ok = new OtpVerifyRequest();
        ok.setEmail("a@b.com");
        ok.setOtp("123456");
        assertTrue(validator.validate(ok).isEmpty());
        for (String bad : new String[]{"", "12345", "1234567", "ab@#12", "12 456"}) {
            OtpVerifyRequest r = new OtpVerifyRequest();
            r.setEmail("a@b.com");
            r.setOtp(bad);
            assertFalse(validator.validate(r).isEmpty(), bad);
        }
    }
}
