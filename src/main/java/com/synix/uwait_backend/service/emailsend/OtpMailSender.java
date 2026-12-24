package com.synix.uwait_backend.service.emailsend;

import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

/**
 * Sends OTP emails through our own mailbox (SMTP), using the spring.mail.* settings.
 * The OTP itself is never written to the log.
 */
@Service
public class OtpMailSender {

    private static final Logger log = LoggerFactory.getLogger(OtpMailSender.class);
    private static final int ATTEMPTS = 2;

    private final JavaMailSender mailSender;
    private final String from;

    public OtpMailSender(JavaMailSender mailSender, @Value("${spring.mail.username}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    /** @return true when the mail server accepted the email */
    public boolean send(String to, String subject, String body) {
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            try {
                MimeMessage message = mailSender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(message, "UTF-8");
                helper.setFrom(from, "Qshopn"); // the sender must be the mailbox we sign in with
                helper.setTo(to);
                helper.setSubject(subject);
                helper.setText(body);
                mailSender.send(message);
                log.info("OTP email sent by SMTP to {}", to);
                return true;
            } catch (Exception e) {
                log.error("OTP email by SMTP to {} failed (attempt {} of {}): {}",
                        to, attempt, ATTEMPTS, e.getMessage());
            }
        }
        return false;
    }
}
