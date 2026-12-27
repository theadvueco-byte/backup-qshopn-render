package com.synix.uwait_backend.service;

import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side captcha for the sign-up form.
 * The code is only ever sent as a picture (drawn here pixel by pixel, so no system fonts are needed),
 * and each challenge can be used once and expires after 5 minutes.
 */
@Service
public class CaptchaService {

    public static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int LENGTH = 5;
    private static final long VALID_MILLIS = 5 * 60 * 1000L;
    private static final int MAX_OPEN_CHALLENGES = 20_000;

    private static final class Challenge {
        final String answer;
        final long expiresAt;
        Challenge(String answer, long expiresAt) {
            this.answer = answer;
            this.expiresAt = expiresAt;
        }
    }

    private final Map<String, Challenge> open = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    /** Creates a new challenge: {captchaId, image (data URL)}. */
    public Map<String, String> create() {
        purgeExpired();
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < LENGTH; i++) {
            code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        String id = UUID.randomUUID().toString();
        open.put(id, new Challenge(code.toString(), System.currentTimeMillis() + VALID_MILLIS));

        Map<String, String> response = new LinkedHashMap<>();
        response.put("captchaId", id);
        response.put("image", "data:image/png;base64," + Base64.getEncoder().encodeToString(render(code.toString())));
        return response;
    }

    /**
     * Checks the answer. The challenge is removed first, so a wrong guess, a repeated guess
     * and an old code are all rejected and the visitor needs a new picture.
     */
    public boolean verify(String id, String answer) {
        if (id == null || id.isBlank() || answer == null || answer.isBlank()) {
            return false;
        }
        Challenge challenge = open.remove(id.trim());
        if (challenge == null || challenge.expiresAt < System.currentTimeMillis()) {
            return false;
        }
        return challenge.answer.equalsIgnoreCase(answer.trim());
    }

    /** The answer for a challenge (tests only). */
    String answerFor(String id) {
        Challenge c = open.get(id);
        return c == null ? null : c.answer;
    }

    private void purgeExpired() {
        if (open.size() < 1000) {
            return;
        }
        long now = System.currentTimeMillis();
        open.entrySet().removeIf(e -> e.getValue().expiresAt < now);
        if (open.size() > MAX_OPEN_CHALLENGES) {
            open.clear();
        }
    }

    // ---------- drawing ----------

    private static final Map<Character, String[]> FONT = buildFont();

    private byte[] render(String code) {
        int scale = 5;
        int glyphW = 5 * scale;
        int glyphH = 7 * scale;
        int gap = 10;
        int width = LENGTH * glyphW + (LENGTH - 1) * gap + 40;
        int height = glyphH + 36;

        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(236, 244, 251));
            g.fillRect(0, 0, width, height);

            // background noise
            for (int i = 0; i < 6; i++) {
                g.setColor(new Color(150 + random.nextInt(80), 170 + random.nextInt(70), 200 + random.nextInt(50)));
                g.setStroke(new BasicStroke(1f + random.nextFloat() * 2f));
                g.drawLine(random.nextInt(width), random.nextInt(height), random.nextInt(width), random.nextInt(height));
            }

            int x = 20;
            for (int i = 0; i < code.length(); i++) {
                String[] rows = FONT.get(code.charAt(i));
                int offsetY = 14 + random.nextInt(9);
                int shear = random.nextInt(7) - 3;
                g.setColor(new Color(10 + random.nextInt(40), 40 + random.nextInt(50), 90 + random.nextInt(60)));
                for (int r = 0; r < rows.length; r++) {
                    for (int c = 0; c < rows[r].length(); c++) {
                        if (rows[r].charAt(c) == '#') {
                            int px = x + c * scale + (r * shear) / 3;
                            int py = offsetY + r * scale;
                            g.fillRect(px, py, scale, scale);
                        }
                    }
                }
                x += glyphW + gap;
            }

            // lines across the letters
            for (int i = 0; i < 3; i++) {
                g.setColor(new Color(20 + random.nextInt(120), 60 + random.nextInt(120), 120 + random.nextInt(100)));
                g.setStroke(new BasicStroke(1.5f));
                g.drawLine(0, random.nextInt(height), width, random.nextInt(height));
            }
            // dots
            for (int i = 0; i < 90; i++) {
                g.setColor(new Color(random.nextInt(200), random.nextInt(200), random.nextInt(220)));
                g.fillRect(random.nextInt(width), random.nextInt(height), 2, 2);
            }
        } finally {
            g.dispose();
        }

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Could not create the captcha image");
        }
    }

    private static Map<Character, String[]> buildFont() {
        Map<Character, String[]> f = new ConcurrentHashMap<>();
        f.put('A', new String[]{".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"});
        f.put('B', new String[]{"####.", "#...#", "#...#", "####.", "#...#", "#...#", "####."});
        f.put('C', new String[]{".####", "#....", "#....", "#....", "#....", "#....", ".####"});
        f.put('D', new String[]{"####.", "#...#", "#...#", "#...#", "#...#", "#...#", "####."});
        f.put('E', new String[]{"#####", "#....", "#....", "####.", "#....", "#....", "#####"});
        f.put('F', new String[]{"#####", "#....", "#....", "####.", "#....", "#....", "#...."});
        f.put('G', new String[]{".####", "#....", "#....", "#.###", "#...#", "#...#", ".###."});
        f.put('H', new String[]{"#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"});
        f.put('J', new String[]{"..###", "...#.", "...#.", "...#.", "...#.", "#..#.", ".##.."});
        f.put('K', new String[]{"#...#", "#..#.", "#.#..", "##...", "#.#..", "#..#.", "#...#"});
        f.put('L', new String[]{"#....", "#....", "#....", "#....", "#....", "#....", "#####"});
        f.put('M', new String[]{"#...#", "##.##", "#.#.#", "#.#.#", "#...#", "#...#", "#...#"});
        f.put('N', new String[]{"#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#", "#...#"});
        f.put('P', new String[]{"####.", "#...#", "#...#", "####.", "#....", "#....", "#...."});
        f.put('Q', new String[]{".###.", "#...#", "#...#", "#...#", "#.#.#", "#..#.", ".##.#"});
        f.put('R', new String[]{"####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#"});
        f.put('S', new String[]{".####", "#....", "#....", ".###.", "....#", "....#", "####."});
        f.put('T', new String[]{"#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."});
        f.put('U', new String[]{"#...#", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."});
        f.put('V', new String[]{"#...#", "#...#", "#...#", "#...#", "#...#", ".#.#.", "..#.."});
        f.put('W', new String[]{"#...#", "#...#", "#...#", "#.#.#", "#.#.#", "##.##", "#...#"});
        f.put('X', new String[]{"#...#", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "#...#"});
        f.put('Y', new String[]{"#...#", "#...#", ".#.#.", "..#..", "..#..", "..#..", "..#.."});
        f.put('Z', new String[]{"#####", "....#", "...#.", "..#..", ".#...", "#....", "#####"});
        f.put('2', new String[]{".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####"});
        f.put('3', new String[]{".###.", "#...#", "....#", "..##.", "....#", "#...#", ".###."});
        f.put('4', new String[]{"...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#."});
        f.put('5', new String[]{"#####", "#....", "####.", "....#", "....#", "#...#", ".###."});
        f.put('6', new String[]{"..##.", ".#...", "#....", "####.", "#...#", "#...#", ".###."});
        f.put('7', new String[]{"#####", "....#", "...#.", "..#..", ".#...", ".#...", ".#..."});
        f.put('8', new String[]{".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###."});
        f.put('9', new String[]{".###.", "#...#", "#...#", ".####", "....#", "...#.", ".##.."});
        return f;
    }
}
