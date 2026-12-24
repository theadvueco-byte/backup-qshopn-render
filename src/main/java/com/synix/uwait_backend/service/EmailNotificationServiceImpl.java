package com.synix.uwait_backend.service;

import com.sendgrid.Method;
import com.sendgrid.Request;
import com.sendgrid.Response;
import com.sendgrid.SendGrid;
import com.sendgrid.helpers.mail.Mail;
import com.sendgrid.helpers.mail.objects.Attachments;
import com.sendgrid.helpers.mail.objects.Content;
import com.sendgrid.helpers.mail.objects.Email;
import com.synix.uwait_backend.util.ResilienceHelper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Base64;

@Service
@RequiredArgsConstructor
public class EmailNotificationServiceImpl implements EmailNotificationService {

    private static final Logger log = LoggerFactory.getLogger(EmailNotificationServiceImpl.class);

    private final SendGrid sendGrid;

    @Value("${sendgrid.from.email:theadvue@qshopn.com}")
    private String fromEmail;

    @Value("${sendgrid.replyto.email:theadvue@qshopn.com}")
    private String replyToEmail;

    @Override
    public void sendMail(String to, String subject, String body) {
        try {
            Email from = new Email(fromEmail);
            Email toEmail = new Email(to);
            Content content = new Content("text/plain", body);
            Mail mail = new Mail(from, subject, toEmail, content);
            if (replyToEmail != null && !replyToEmail.isBlank()) {
                mail.setReplyTo(new Email(replyToEmail));
            }

            Request request = new Request();
            request.setMethod(Method.POST);
            request.setEndpoint("mail/send");
            request.setBody(mail.build());

            Response response = ResilienceHelper.executeWithResilience(
                    "sendgrid",
                    "sendMail",
                    3,
                    300L,
                    () -> {
                        Response res = sendGrid.api(request);
                        if (res.getStatusCode() >= 500) {
                            throw new RuntimeException("SendGrid transient status " + res.getStatusCode());
                        }
                        return res;
                    }
            );
            if (response.getStatusCode() >= 300) {
                // Not accepted by SendGrid: the mail was not sent. Make it visible in the log.
                log.error("Email to {} was REJECTED by SendGrid | status={} body={}",
                        to, response.getStatusCode(), response.getBody());
            } else {
                log.info("Email sent via SendGrid | status={}", response.getStatusCode());
            }
        } catch (Exception e) {
            // Graceful degradation: log failure with MDC context without crashing caller flow
            log.error("Email notification degraded (failed to send via SendGrid): {}", e.getMessage(), e);
        }
    }

    @Override
    public void sendMailWithAttachment(
            String to,
            String subject,
            String body,
            byte[] attachmentBytes,
            String fileName
    ) {
        try {
            Email from = new Email(fromEmail);
            Email toEmail = new Email(to);
            Content content = new Content("text/plain", body);
            Mail mail = new Mail(from, subject, toEmail, content);
            if (replyToEmail != null && !replyToEmail.isBlank()) {
                mail.setReplyTo(new Email(replyToEmail));
            }

            if (attachmentBytes != null && attachmentBytes.length > 0) {
                Attachments attachment = new Attachments();
                attachment.setContent(Base64.getEncoder().encodeToString(attachmentBytes));
                attachment.setType("application/pdf");
                attachment.setFilename(fileName);
                attachment.setDisposition("attachment");
                mail.addAttachments(attachment);
            }

            Request request = new Request();
            request.setMethod(Method.POST);
            request.setEndpoint("mail/send");
            request.setBody(mail.build());

            Response response = ResilienceHelper.executeWithResilience(
                    "sendgrid",
                    "sendMailWithAttachment",
                    3,
                    300L,
                    () -> {
                        Response res = sendGrid.api(request);
                        if (res.getStatusCode() >= 500) {
                            throw new RuntimeException("SendGrid transient status " + res.getStatusCode());
                        }
                        return res;
                    }
            );
            log.info("Email with attachment sent via SendGrid | status={}", response.getStatusCode());
        } catch (Exception e) {
            // Graceful degradation: log failure with MDC context without crashing caller flow
            log.error("Email notification with attachment degraded (failed via SendGrid): {}", e.getMessage(), e);
        }
    }
}
