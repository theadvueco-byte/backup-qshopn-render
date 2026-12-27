package com.synix.uwait_backend.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DtoValidationTest {

    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    @Test
    void loginRequestRejectsInvalidEmailAndBlankPassword() {
        LoginRequest req = new LoginRequest();
        req.setEmail("not-an-email");
        req.setPassword("");

        Set<ConstraintViolation<LoginRequest>> violations = validator.validate(req);
        assertEquals(2, violations.size());
    }

    @Test
    void registerRequestRejectsShortPassword() {
        RegisterRequest req = new RegisterRequest();
        req.setFullName("Test User");
        req.setEmail("test@qshopn.com");
        req.setPhone("9876543210");
        req.setPassword("123");
        req.setConfirmPassword("123");

        Set<ConstraintViolation<RegisterRequest>> violations = validator.validate(req);
        assertFalse(violations.isEmpty());
    }

    @Test
    void createOrderRequestRejectsEmptyItems() {
        CreateOrderRequest req = new CreateOrderRequest();
        req.setCustomerName("John");
        req.setCustomerPhone("9876543210");
        req.setCustomerEmail("john@example.com");
        req.setItems(List.of());

        Set<ConstraintViolation<CreateOrderRequest>> violations = validator.validate(req);
        assertFalse(violations.isEmpty());
    }

    @Test
    void contactRequestMessageIsOptionalButThePhoneIsChecked() {
        // the message is optional on the landing page form
        ContactRequest ok = new ContactRequest();
        ok.setPhone("+91 98765 43210");
        ok.setMessage("   ");
        assertTrue(validator.validate(ok).isEmpty());
        assertEquals("+919876543210", ok.getPhone());

        for (String bad : new String[]{"", "12345", "abcdefghij", "0000000000", "+001234567890", "<script>alert(1)</script>"}) {
            ContactRequest r = new ContactRequest();
            r.setPhone(bad);
            r.setMessage("Hello");
            assertFalse(validator.validate(r).isEmpty(), bad);
        }

        ContactRequest tooLong = new ContactRequest();
        tooLong.setPhone("9876543210");
        tooLong.setMessage("x".repeat(501));
        assertFalse(validator.validate(tooLong).isEmpty());
    }
}

