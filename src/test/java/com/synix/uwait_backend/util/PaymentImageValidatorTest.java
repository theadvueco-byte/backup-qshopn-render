package com.synix.uwait_backend.util;

import com.synix.uwait_backend.model.VerificationStatus;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class PaymentImageValidatorTest {

    private final PaymentImageValidator validator = new PaymentImageValidator();

    private byte[] createPng(int width, int height) throws Exception {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    @Test
    void rejectsEmptyFile() {
        MockMultipartFile empty = new MockMultipartFile("screenshot", "empty.png", "image/png", new byte[0]);
        PaymentImageValidator.ValidationResult result = validator.validate(empty, "shop@upi", "Demo Shop", BigDecimal.TEN);
        assertFalse(result.isValid());
        assertEquals(VerificationStatus.REJECTED, result.getStatus());
    }

    @Test
    void rejectsNonImageFileWithSpoofedExtension() {
        MockMultipartFile fake = new MockMultipartFile(
                "screenshot",
                "fake.png",
                "image/png",
                "%PDF-1.4 fake document content".getBytes(StandardCharsets.UTF_8)
        );
        PaymentImageValidator.ValidationResult result = validator.validate(fake, "shop@upi", "Demo Shop", BigDecimal.TEN);
        assertFalse(result.isValid());
        assertEquals(VerificationStatus.REJECTED, result.getStatus());
    }

    @Test
    void rejectsLowResolutionImage() throws Exception {
        MockMultipartFile small = new MockMultipartFile("screenshot", "small.png", "image/png", createPng(100, 100));
        PaymentImageValidator.ValidationResult result = validator.validate(small, "shop@upi", "Demo Shop", BigDecimal.TEN);
        assertFalse(result.isValid());
        assertTrue(result.getErrorMessage().contains("resolution"));
    }

    @Test
    void autoVerifiesPortraitMobileScreenshotAndComputesSha256() throws Exception {
        MockMultipartFile portrait = new MockMultipartFile("screenshot", "upi.png", "image/png", createPng(400, 800));
        PaymentImageValidator.ValidationResult result = validator.validate(portrait, "shop@upi", "Demo Shop", new BigDecimal("499"));
        assertTrue(result.isValid());
        assertEquals(VerificationStatus.AUTO_VERIFIED, result.getStatus());
        assertEquals(85, result.getScore());
        assertNotNull(result.getSha256Hash());
        assertEquals(64, result.getSha256Hash().length());
    }

    @Test
    void flagsLandscapeImageForManualReview() throws Exception {
        MockMultipartFile landscape = new MockMultipartFile("screenshot", "wide.png", "image/png", createPng(800, 400));
        PaymentImageValidator.ValidationResult result = validator.validate(landscape, "shop@upi", "Demo Shop", new BigDecimal("499"));
        assertTrue(result.isValid());
        assertEquals(VerificationStatus.PENDING_REVIEW, result.getStatus());
        assertEquals(65, result.getScore());
    }
}

