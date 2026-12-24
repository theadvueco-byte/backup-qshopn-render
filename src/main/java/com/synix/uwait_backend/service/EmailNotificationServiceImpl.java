package com.synix.uwait_backend.service;

import com.synix.uwait_backend.util.ResilienceHelper;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class EmailNotificationServiceImpl implements EmailNotificationService {

    private static final Logger log = LoggerFactory.getLogger(EmailNotificationServiceImpl.class);

    private final JavaMailSender mailSender;

    @Value("${spring.mail.username:theadvue@qshopn.com}")
    private String fromEmail;

    @Value("${sendgrid.replyto.email:theadvue@qshopn.com}")
    private String replyToEmail;

    @Override
    public void sendMail(String to, String subject, String body) {
        sendMimeMail(to, subject, body, false, null, null);
    }

    @Override
    public void sendHtmlMail(String to, String subject, String htmlBody) {
        sendMimeMail(to, subject, htmlBody, true, null, null);
    }

    @Override
    public void sendMailWithAttachment(
            String to,
            String subject,
            String body,
            byte[] attachmentBytes,
            String fileName
    ) {
        sendMimeMail(to, subject, body, false, attachmentBytes, fileName);
    }

    @Override
    public void sendHtmlMailWithAttachment(
            String to,
            String subject,
            String htmlBody,
            byte[] attachmentBytes,
            String fileName
    ) {
        sendMimeMail(to, subject, htmlBody, true, attachmentBytes, fileName);
    }

    private void sendMimeMail(
            String to,
            String subject,
            String body,
            boolean isHtml,
            byte[] attachmentBytes,
            String fileName
    ) {
        boolean hasAttachment = attachmentBytes != null && attachmentBytes.length > 0;
        boolean hasInlineLogo = isHtml && body != null && body.contains("cid:qshopn-logo");
        boolean isMultipart = hasAttachment || hasInlineLogo;
        try {
            ResilienceHelper.executeWithResilience(
                    "smtp",
                    hasAttachment ? "sendMailWithAttachment" : "sendMail",
                    3,
                    300L,
                    () -> {
                        MimeMessage message = mailSender.createMimeMessage();
                        MimeMessageHelper helper = new MimeMessageHelper(message, isMultipart, "UTF-8");
                        helper.setFrom(fromEmail);
                        helper.setTo(to);
                        if (replyToEmail != null && !replyToEmail.isBlank()) {
                            helper.setReplyTo(replyToEmail);
                        }
                        helper.setSubject(subject);
                        helper.setText(body, isHtml);

                        if (hasInlineLogo) {
                            ClassPathResource logo = new ClassPathResource("static/qshopn.png");
                            if (logo.exists()) {
                                helper.addInline("qshopn-logo", logo, "image/png");
                            }
                        }

                        if (hasAttachment && fileName != null) {
                            helper.addAttachment(fileName, new ByteArrayResource(attachmentBytes));
                        }

                        mailSender.send(message);
                        return null;
                    }
            );
            log.info("Email sent via SMTP | to={} | html={}", to, isHtml);
        } catch (Exception e) {
            log.error("Email notification degraded (failed to send via SMTP): {}", e.getMessage(), e);
        }
    }
}
