package com.synix.uwait_backend.util;

import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * Checks that an uploaded picture really is a picture. The first bytes of the file are read (a renamed
 * .exe, a PDF or an SVG that carries a script is not accepted just because its name ends in .png).
 * Allowed: PNG, JPEG and WEBP, and GIF where animation is wanted.
 */
public final class ImageUploadValidator {

    public enum Format { PNG, JPEG, WEBP, GIF }

    private ImageUploadValidator() {}

    /**
     * @param maxBytes largest file allowed
     * @param allowGif true for pictures that may be animated (offer cards, product pictures)
     * @param what     name used in the messages, for example "Logo"
     * @return the detected format
     * @throws IllegalArgumentException with a message that can be shown to the owner
     */
    public static Format validate(MultipartFile file, long maxBytes, boolean allowGif, String what) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException(what + " file is empty");
        }
        if (file.getSize() > maxBytes) {
            throw new IllegalArgumentException(what + " must be " + megabytes(maxBytes) + " or smaller");
        }
        byte[] head;
        try {
            byte[] all = file.getBytes();
            head = all.length > 16 ? java.util.Arrays.copyOf(all, 16) : all;
        } catch (IOException e) {
            throw new IllegalArgumentException(what + " could not be read. Please try another file");
        }
        Format format = detect(head);
        if (format == null || (format == Format.GIF && !allowGif)) {
            throw new IllegalArgumentException(allowGif
                    ? what + " must be a PNG, JPG, WEBP or GIF image"
                    : what + " must be a PNG, JPG or WEBP image");
        }
        return format;
    }

    /** The picture format from the first bytes, or null when it is not one of the allowed pictures. */
    public static Format detect(byte[] head) {
        if (head == null) {
            return null;
        }
        if (head.length >= 8 && (head[0] & 0xFF) == 0x89 && head[1] == 'P' && head[2] == 'N' && head[3] == 'G') {
            return Format.PNG;
        }
        if (head.length >= 3 && (head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8 && (head[2] & 0xFF) == 0xFF) {
            return Format.JPEG;
        }
        if (head.length >= 12 && head[0] == 'R' && head[1] == 'I' && head[2] == 'F' && head[3] == 'F'
                && head[8] == 'W' && head[9] == 'E' && head[10] == 'B' && head[11] == 'P') {
            return Format.WEBP;
        }
        if (head.length >= 6 && head[0] == 'G' && head[1] == 'I' && head[2] == 'F' && head[3] == '8'
                && (head[4] == '7' || head[4] == '9') && head[5] == 'a') {
            return Format.GIF;
        }
        return null;
    }

    private static String megabytes(long bytes) {
        double mb = bytes / (1024.0 * 1024.0);
        return (mb == Math.floor(mb) ? String.valueOf((long) mb) : String.format("%.1f", mb)) + " MB";
    }
}
