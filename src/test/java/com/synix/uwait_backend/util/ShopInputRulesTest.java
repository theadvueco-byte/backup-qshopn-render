package com.synix.uwait_backend.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/** Settings sheet: SET-NEG-002..008, 013, 014 and SET-REG-010. */
class ShopInputRulesTest {

    private static String message(Runnable r) {
        return assertThrows(IllegalArgumentException.class, r::run).getMessage();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Test Shop New", "Ravi's Store", "S&S Traders", "Lenin Biriyani Centre", "A2Z Mart", "தரன் கடை"})
    void goodShopNamesAreAccepted(String name) {
        assertEquals(name, ShopInputRules.shopName(name));
    }

    @Test
    void shopNameIsCleanedOfOuterAndDoubleSpaces() {
        assertEquals("My Shop", ShopInputRules.shopName("   My    Shop  "));
    }

    @Test
    void blankOrSpacesOnlyShopNameIsRequired() {
        assertEquals("Shop name is required", message(() -> ShopInputRules.shopName("")));
        assertEquals("Shop name is required", message(() -> ShopInputRules.shopName("     ")));
        assertEquals("Shop name is required", message(() -> ShopInputRules.shopName(null)));
    }

    @Test
    void aVeryLongShopNameHasAClearLimit() {
        assertEquals("A".repeat(60), ShopInputRules.shopName("A".repeat(60)));
        assertTrue(message(() -> ShopInputRules.shopName("A".repeat(256))).contains("at most 60"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"<script>alert(1)</script>", "@#$%", "Shop <b>1</b>", "' OR '1'='1 --;"})
    void scriptAndSymbolShopNamesAreRefused(String name) {
        assertTrue(message(() -> ShopInputRules.shopName(name)).startsWith("Shop name can only have"), name);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Electronics", "Restaurant", "Grocery & Kirana", "Mobile Shop"})
    void goodCategoriesAreAccepted(String category) {
        assertEquals(category, ShopInputRules.category(category));
    }

    @Test
    void blankOrScriptCategoryIsRefused() {
        assertEquals("Category is required", message(() -> ShopInputRules.category("  ")));
        assertTrue(message(() -> ShopInputRules.category("<script>")).startsWith("Category can only have"));
        assertTrue(message(() -> ShopInputRules.category("1234")).startsWith("Category can only have"));
        assertTrue(message(() -> ShopInputRules.category("A".repeat(80))).startsWith("Category must be"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"9876543210", "+91 98765 43210", "91-98765-43210", "098765 43210"})
    void goodWhatsappNumbersGiveTheTenDigits(String number) {
        assertEquals("9876543210", ShopInputRules.whatsapp(number));
    }

    @ParameterizedTest
    @ValueSource(strings = {"12345", "9876543210123456", "98abc76543", "@#$%", "0000000000", "+001234567890", "5876543210"})
    void badWhatsappNumbersAreRefused(String number) {
        assertEquals("Please enter a valid 10-digit WhatsApp number (with or without +91)", message(() -> ShopInputRules.whatsapp(number)));
    }

    @Test
    void blankWhatsappIsRequired() {
        assertEquals("WhatsApp number is required", message(() -> ShopInputRules.whatsapp("")));
        assertEquals("WhatsApp number is required", message(() -> ShopInputRules.whatsapp(null)));
    }

    @Test
    void bioHasALimitThatMatchesTheDatabase() {
        assertNull(ShopInputRules.bio("   "));
        assertEquals("Quality products", ShopInputRules.bio("  Quality products "));
        assertEquals(120, ShopInputRules.bio("a".repeat(120)).length());
        assertEquals("Bio must be at most 120 characters", message(() -> ShopInputRules.bio("a".repeat(1000))));
        assertEquals("Bio cannot contain < or >", message(() -> ShopInputRules.bio("<script>alert(1)</script>")));
    }

    @Test
    void instagramAcceptsAnIdOrAnAddressAndKeepsOnlyTheId() {
        assertEquals("qshopn_test", ShopInputRules.instagram("qshopn_test"));
        assertEquals("qshopn_test", ShopInputRules.instagram("@qshopn_test"));
        assertEquals("qshopn_test", ShopInputRules.instagram("https://www.instagram.com/qshopn_test/"));
        assertEquals("qshopn_test", ShopInputRules.instagram("instagram.com/qshopn_test"));
        assertNull(ShopInputRules.instagram(""));
        assertNull(ShopInputRules.instagram(null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"www.wrong-site.com/name", "name with spaces", "https://facebook.com/name", "<script>", "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"})
    void otherInstagramValuesAreRefused(String value) {
        assertTrue(message(() -> ShopInputRules.instagram(value)).startsWith("Enter a valid Instagram ID"), value);
    }
}
