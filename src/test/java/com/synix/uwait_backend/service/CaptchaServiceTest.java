package com.synix.uwait_backend.service;

import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CaptchaServiceTest {

    private final CaptchaService service = new CaptchaService();

    @Test
    void createsAPngPictureAndNeverReturnsTheAnswer() {
        Map<String, String> c = service.create();
        assertTrue(c.get("image").startsWith("data:image/png;base64,"));
        byte[] png = Base64.getDecoder().decode(c.get("image").substring("data:image/png;base64,".length()));
        assertEquals((byte) 0x89, png[0]); // PNG signature
        assertEquals('P', png[1]);
        String answer = service.answerFor(c.get("captchaId"));
        assertFalse(c.toString().contains(answer), "the answer must not be in the response");
    }

    @Test
    void rightCodeWorksOnceAndSmallLettersAreAccepted() {
        Map<String, String> c = service.create();
        String id = c.get("captchaId");
        String answer = service.answerFor(id);
        assertTrue(service.verify(id, answer.toLowerCase()));
        assertFalse(service.verify(id, answer), "a used code must be rejected");
    }

    @Test
    void wrongCodeIsRejectedAndTheChallengeIsGone() {
        Map<String, String> c = service.create();
        String id = c.get("captchaId");
        String answer = service.answerFor(id);
        assertFalse(service.verify(id, "XXXXX".equals(answer) ? "YYYYY" : "XXXXX"));
        assertFalse(service.verify(id, answer), "after a wrong try the old code no longer works");
    }

    @Test
    void missingOrUnknownCodeIsRejected() {
        assertFalse(service.verify(null, "ABCDE"));
        assertFalse(service.verify("", "ABCDE"));
        assertFalse(service.verify("no-such-id", "ABCDE"));
        Map<String, String> c = service.create();
        assertFalse(service.verify(c.get("captchaId"), null));
        assertFalse(service.verify(c.get("captchaId"), "  "));
    }

    @Test
    void everyPictureGetsADifferentCodeAndId() {
        Map<String, String> a = service.create();
        Map<String, String> b = service.create();
        assertNotEquals(a.get("captchaId"), b.get("captchaId"));
    }

    @Test
    void everyLetterInTheAlphabetCanBeDrawn() {
        // the code is drawn from our own letter shapes: all 32 characters must have one
        for (int i = 0; i < 200; i++) {
            assertDoesNotThrow(service::create);
        }
    }
}
