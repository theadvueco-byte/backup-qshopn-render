package com.synix.uwait_backend.util;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import static org.junit.jupiter.api.Assertions.*;

/** Settings sheet: SET-POS-015, SET-NEG-015..018, SET-NEG-022, SET-REG-012. */
class ImageUploadValidatorTest {

    private static final long MB = 1024 * 1024;

    private static byte[] withHeader(byte[] header, int size) {
        byte[] data = new byte[size];
        System.arraycopy(header, 0, data, 0, header.length);
        return data;
    }

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] JPG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};
    private static final byte[] WEBP = {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'};
    private static final byte[] GIF = {'G', 'I', 'F', '8', '9', 'a'};

    private static MockMultipartFile file(String name, String type, byte[] data) {
        return new MockMultipartFile("file", name, type, data);
    }

    private static String message(MockMultipartFile f, long max, boolean gif) {
        return assertThrows(IllegalArgumentException.class, () -> ImageUploadValidator.validate(f, max, gif, "Logo")).getMessage();
    }

    @Test
    void realPngJpgAndWebpAreAccepted() {
        assertEquals(ImageUploadValidator.Format.PNG, ImageUploadValidator.validate(file("a.png", "image/png", withHeader(PNG, 100)), 2 * MB, false, "Logo"));
        assertEquals(ImageUploadValidator.Format.JPEG, ImageUploadValidator.validate(file("a.jpg", "image/jpeg", withHeader(JPG, 100)), 2 * MB, false, "Logo"));
        assertEquals(ImageUploadValidator.Format.WEBP, ImageUploadValidator.validate(file("a.webp", "image/webp", withHeader(WEBP, 100)), 2 * MB, false, "Logo"));
    }

    @Test
    void aFileOfExactlyTheLimitIsAcceptedAndOneByteMoreIsNot() {
        assertDoesNotThrow(() -> ImageUploadValidator.validate(file("logo.png", "image/png", withHeader(PNG, (int) (2 * MB))), 2 * MB, false, "Logo"));
        // 2.1 MB
        assertEquals("Logo must be 2 MB or smaller", message(file("logo.png", "image/png", withHeader(PNG, (int) (2.1 * MB))), 2 * MB, false));
    }

    @Test
    void theSizeMessageNamesTheLimit() {
        assertEquals("Logo must be 1 MB or smaller", message(file("c.png", "image/png", withHeader(PNG, (int) (1.1 * MB))), MB, false));
    }

    @Test
    void anAnimatedGifIsOnlyAcceptedWhereAnimationIsWanted() {
        assertEquals(ImageUploadValidator.Format.GIF, ImageUploadValidator.validate(file("a.gif", "image/gif", withHeader(GIF, 100)), MB, true, "Offer card"));
        assertEquals("Logo must be a PNG, JPG or WEBP image", message(file("a.gif", "image/gif", withHeader(GIF, 100)), MB, false));
    }

    @Test
    void aRenamedProgramAPdfATextFileAndAnSvgAreRefused() {
        byte[] exe = withHeader(new byte[]{'M', 'Z', (byte) 0x90, 0}, 200);
        assertTrue(message(file("virus.png", "image/png", exe), MB, true).contains("must be a PNG"));
        assertTrue(message(file("doc.pdf", "application/pdf", "%PDF-1.4 ...".getBytes()), MB, true).contains("must be a PNG"));
        assertTrue(message(file("notes.txt", "text/plain", "hello".getBytes()), MB, true).contains("must be a PNG"));
        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>".getBytes();
        assertTrue(message(file("logo.png", "image/png", svg), MB, true).contains("must be a PNG"));
        assertTrue(message(file("logo.svg", "image/svg+xml", svg), MB, true).contains("must be a PNG"));
    }

    @Test
    void anEmptyFileIsRefused() {
        assertEquals("Logo file is empty", message(file("a.png", "image/png", new byte[0]), MB, false));
    }
}
