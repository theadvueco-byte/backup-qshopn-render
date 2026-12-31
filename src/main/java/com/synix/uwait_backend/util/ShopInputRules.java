package com.synix.uwait_backend.util;

import java.util.regex.Pattern;

/** Rules for the shop details an owner types (onboarding and Settings). The pages check the same rules. */
public final class ShopInputRules {

    public static final int NAME_MIN = 2;
    public static final int NAME_MAX = 60;
    public static final int CATEGORY_MAX = 50;
    public static final int BIO_MAX = 120; // the database column holds 120 characters
    public static final int INSTAGRAM_MAX = 30;
    public static final int ADDRESS_MAX = 250; // the database column holds 255 characters
    public static final int AREA_MAX = 100;
    public static final int CITY_MAX = 60;
    public static final int UPI_ID_MAX = 100;

    private static final Pattern CITY = Pattern.compile("^[\\p{L}][\\p{L}\\p{M} .'\u2019\\-]*$");
    private static final Pattern PINCODE = Pattern.compile("^[1-9]\\d{5}$");
    private static final Pattern UPI_ID = Pattern.compile("^[A-Za-z0-9._\\-]{2,64}@[A-Za-z][A-Za-z0-9]{1,30}$");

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

    private static String text(String raw) {
        return raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
    }

    public static String fullAddress(String raw) {
        String v = text(raw);
        if (v.isEmpty()) {
            throw new IllegalArgumentException("Full address is required");
        }
        if (v.length() < 10) {
            throw new IllegalArgumentException("Address must contain at least 10 characters");
        }
        if (v.length() > ADDRESS_MAX) {
            throw new IllegalArgumentException("Address must be at most " + ADDRESS_MAX + " characters");
        }
        if (v.indexOf('<') >= 0 || v.indexOf('>') >= 0) {
            throw new IllegalArgumentException("Address cannot contain < or >");
        }
        if (!v.matches("^[\\p{L}\\p{M}\\p{N}\\s,./#()-]+$")) {
            throw new IllegalArgumentException("Address contains invalid characters");
        }
        return v;
    }

    /** @return the area / landmark, or null when empty */
    public static String area(String raw) {
        String v = text(raw);
        if (v.isEmpty()) {
            return null;
        }
        if (v.length() > AREA_MAX) {
            throw new IllegalArgumentException("Area must be at most " + AREA_MAX + " characters");
        }
        if (v.indexOf('<') >= 0 || v.indexOf('>') >= 0) {
            throw new IllegalArgumentException("Area cannot contain < or >");
        }
        return v;
    }

    public static String city(String raw) {
        String v = text(raw);
        if (v.isEmpty()) {
            throw new IllegalArgumentException("City is required");
        }
        if (v.length() < 2 || v.length() > CITY_MAX) {
            throw new IllegalArgumentException("City must be 2 to " + CITY_MAX + " characters");
        }
        if (!CITY.matcher(v).matches()) {
            throw new IllegalArgumentException("City can only have letters and spaces");
        }
        return v;
    }

    public static String pincode(String raw) {
        String v = raw == null ? "" : raw.trim();
        if (!PINCODE.matcher(v).matches()) {
            throw new IllegalArgumentException("Please enter a valid 6-digit pincode");
        }
        return v;
    }

    /** @return the UPI id (like name@bank), or null when empty */
    public static String upiId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String v = raw.trim();
        if (v.length() > UPI_ID_MAX || !UPI_ID.matcher(v).matches()) {
            throw new IllegalArgumentException("Please enter a valid UPI ID (for example name@bank)");
        }
        return v;
    }

    /** @return "latitude,longitude" with both numbers in range */
    public static String gps(String raw) {
        String v = raw == null ? "" : raw.trim();
        if (v.isEmpty()) {
            throw new IllegalArgumentException("Location is required. Please allow location access");
        }
        String[] parts = v.split(",");
        if (parts.length != 2) {
            throw new IllegalArgumentException("Location is not valid. Please capture it again");
        }
        try {
            double lat = Double.parseDouble(parts[0].trim());
            double lng = Double.parseDouble(parts[1].trim());
            if (Double.isNaN(lat) || Double.isNaN(lng) || Double.isInfinite(lat) || Double.isInfinite(lng)
                    || lat < -90 || lat > 90 || lng < -180 || lng > 180) {
                throw new IllegalArgumentException("Location is not valid. Please capture it again");
            }
            return parts[0].trim() + "," + parts[1].trim();
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Location is not valid. Please capture it again");
        }
    }
}
