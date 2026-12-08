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
    void contactRequestRejectsBlankMessage() {
        ContactRequest req = new ContactRequest();
        req.setPhone("9876543210");
        req.setMessage("   ");

        Set<ConstraintViolation<ContactRequest>> violations = validator.validate(req);
        assertFalse(violations.isEmpty());
    }
}

