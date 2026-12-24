package com.synix.uwait_backend.util;

import com.synix.uwait_backend.model.VerificationStatus;
import lombok.Builder;
import lombok.Getter;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Validates uploaded UPI payment screenshots for file integrity, magic bytes,
 * image dimensions, SHA-256 fingerprinting, and screenshot heuristics.
 */
@Component
public class PaymentImageValidator {

    public static final long MAX_FILE_SIZE_BYTES = 5L * 1024 * 1024; // 5 MB
    public static final int MIN_WIDTH = 250;
    public static final int MIN_HEIGHT = 250;

    @Getter
    @Builder
    public static class ValidationResult {
        private final boolean valid;
        private final String errorMessage;
        private final String sha256Hash;
        private final String format;
        private final int width;
        private final int height;
        private final VerificationStatus status;
        private final int score;
        private final String notes;
    }

    public ValidationResult validate(
            MultipartFile file,
            String expectedPayeeUpi,
            String expectedShopName,
            BigDecimal expectedAmount
    ) {
        if (file == null || file.isEmpty()) {
            return rejected("Payment screenshot is required");
        }

        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            return rejected("Payment screenshot must be 5 MB or smaller");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            return rejected("Unable to read uploaded screenshot");
        }

        String format = detectImageFormat(bytes);
        if (format == null) {
            return rejected("Invalid file format. Please upload a PNG, JPEG, or WEBP screenshot");
        }

        String sha256 = sha256Hex(bytes);

        int width = 0;
        int height = 0;
        BufferedImage image;
        try {
            image = ImageIO.read(new ByteArrayInputStream(bytes));
        } catch (IOException e) {
            return rejected("Corrupted image file. Please upload a valid payment screenshot", sha256);
        }

        if (image != null) {
            width = image.getWidth();
            height = image.getHeight();
            if (width < MIN_WIDTH || height < MIN_HEIGHT) {
                return rejected(
                        "Screenshot resolution is too low (" + width + "x" + height + "). Minimum 250x250 required",
                        sha256
                );
            }
        } else if (!"WEBP".equals(format)) {
            return rejected("Corrupted or unreadable image file", sha256);
        } else if (bytes.length < 2048) {
            return rejected("Uploaded WEBP image is too small to be a payment screenshot", sha256);
        }

        // Heuristic confidence scoring based on mobile screenshot characteristics
        boolean isPortraitScreenshot = height > 0 && width > 0 && height >= width * 1.2;
        int score = isPortraitScreenshot ? 85 : 65;
        VerificationStatus status = isPortraitScreenshot
                ? VerificationStatus.AUTO_VERIFIED
                : VerificationStatus.PENDING_REVIEW;

        StringBuilder notes = new StringBuilder();
        notes.append("Verified ").append(format);
        if (width > 0 && height > 0) {
            notes.append(" (").append(width).append("x").append(height).append(")");
        }
        if (expectedPayeeUpi != null && !expectedPayeeUpi.isBlank()) {
            notes.append(" • Target UPI: ").append(expectedPayeeUpi);
        } else if (expectedShopName != null && !expectedShopName.isBlank()) {
            notes.append(" • Shop: ").append(expectedShopName);
        }
        if (expectedAmount != null) {
            notes.append(" • Expected: ₹").append(expectedAmount);
        }
        if (!isPortraitScreenshot) {
            notes.append(" • Non-portrait aspect ratio: manual review recommended");
        }

        return ValidationResult.builder()
                .valid(true)
                .sha256Hash(sha256)
                .format(format)
                .width(width)
                .height(height)
                .status(status)
                .score(score)
                .notes(notes.toString())
                .build();
    }

    private ValidationResult rejected(String reason) {
        return rejected(reason, null);
    }

    private ValidationResult rejected(String reason, String hash) {
        return ValidationResult.builder()
                .valid(false)
                .errorMessage(reason)
                .sha256Hash(hash)
                .status(VerificationStatus.REJECTED)
                .score(0)
                .notes(reason)
                .build();
    }

    public static String detectImageFormat(byte[] bytes) {
        if (bytes == null || bytes.length < 12) {
            return null;
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47) {
            return "PNG";
        }
        // JPEG: FF D8 FF
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "JPEG";
        }
        // WEBP: "RIFF" .... "WEBP"
        String riff = new String(bytes, 0, 4, StandardCharsets.US_ASCII);
        String webp = new String(bytes, 8, 4, StandardCharsets.US_ASCII);
        if ("RIFF".equals(riff) && "WEBP".equals(webp)) {
            return "WEBP";
        }
        return null;
    }

    public static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(bytes);
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
