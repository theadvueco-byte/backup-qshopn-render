package com.synix.uwait_backend.util;

import java.util.regex.Pattern;

/** Rules for the shop details an owner types (onboarding and Settings). The pages check the same rules. */
public final class ShopInputRules {

    public static final int NAME_MIN = 2;
    public static final int NAME_MAX = 60;
    public static final int CATEGORY_MAX = 50;
    public static final int BIO_MAX = 120; // the database column holds 120 characters
    public static final int INSTAGRAM_MAX = 30;

    // starts with a letter or digit; letters (any language), digits, spaces and & . , ' ( ) - / _ are allowed
    private static final Pattern NAME = Pattern.compile("^[\\p{L}\\p{N}][\\p{L}\\p{M}\\p{N} &.,'\u2019()\\-/_]*$");
    private static final Pattern CATEGORY = Pattern.compile("^[\\p{L}][\\p{L}\\p{M}\\p{N} &.,'\u2019()\\-/]*$");
    private static final Pattern MOBILE = Pattern.compile("^(?:\\+91|91|0)?([6-9]\\d{9})$");
    private static final Pattern INSTAGRAM_HANDLE = Pattern.compile("^[A-Za-z0-9._]{1,30}$");
    private static final Pattern INSTAGRAM_URL = Pattern.compile("^(?:https?://)?(?:www\\.)?instagram\\.com/([A-Za-z0-9._]{1,30})/?(?:\\?.*)?$", Pattern.CASE_INSENSITIVE);

    private ShopInputRules() {}

    public static String shopName(String raw) {
        String v = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (v.isEmpty()) {
            throw new IllegalArgumentException("Shop name is required");
        }
        if (v.length() < NAME_MIN) {
            throw new IllegalArgumentException("Shop name must be at least " + NAME_MIN + " characters");
        }
        if (v.length() > NAME_MAX) {
            throw new IllegalArgumentException("Shop name must be at most " + NAME_MAX + " characters");
        }
        if (!NAME.matcher(v).matches()) {
            throw new IllegalArgumentException("Shop name can only have letters, numbers, spaces and & . , ' ( ) - / _");
        }
        return v;
    }

    public static String category(String raw) {
        String v = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (v.isEmpty()) {
            throw new IllegalArgumentException("Category is required");
        }
        if (v.length() < 2 || v.length() > CATEGORY_MAX) {
            throw new IllegalArgumentException("Category must be 2 to " + CATEGORY_MAX + " characters");
        }
        if (!CATEGORY.matcher(v).matches()) {
            throw new IllegalArgumentException("Category can only have letters, numbers and spaces");
        }
        return v;
    }

    /** @return the 10 digits of a valid Indian mobile number (+91, 91 or 0 in front is accepted) */
    public static String whatsapp(String raw) {
        String cleaned = raw == null ? "" : raw.replaceAll("[\\s\\-().]", "");
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("WhatsApp number is required");
        }
        var m = MOBILE.matcher(cleaned);
        if (!m.matches()) {
            throw new IllegalArgumentException("Please enter a valid 10-digit WhatsApp number (with or without +91)");
        }
        return m.group(1);
    }

    /** @return the bio without outer spaces, or null when it is empty */
    public static String bio(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String v = raw.trim();
        if (v.length() > BIO_MAX) {
            throw new IllegalArgumentException("Bio must be at most " + BIO_MAX + " characters");
        }
        if (v.indexOf('<') >= 0 || v.indexOf('>') >= 0) {
            throw new IllegalArgumentException("Bio cannot contain < or >");
        }
        return v;
    }

    /** @return just the Instagram user name (no @, no address), or null when empty */
    public static String instagram(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String v = raw.trim();
        var url = INSTAGRAM_URL.matcher(v);
        if (url.matches()) {
            return url.group(1);
        }
        if (v.startsWith("@")) {
            v = v.substring(1);
        }
        if (!INSTAGRAM_HANDLE.matcher(v).matches()) {
            throw new IllegalArgumentException("Enter a valid Instagram ID (for example qshopn_test) or your instagram.com address");
        }
        return v;
    }
}
