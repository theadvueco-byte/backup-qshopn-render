package com.synix.uwait_backend.service.emailsend;

import com.sendgrid.Method;
import com.sendgrid.Request;
import com.sendgrid.Response;
import com.sendgrid.SendGrid;
import com.sendgrid.helpers.mail.Mail;
import com.sendgrid.helpers.mail.objects.Email;
import com.sendgrid.helpers.mail.objects.Personalization;
import com.synix.uwait_backend.model.Order;
import com.synix.uwait_backend.service.EmailNotificationService;
import com.synix.uwait_backend.util.ResilienceHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import com.sendgrid.helpers.mail.objects.Attachments;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;


import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    @Value("${sendgrid.from.email}")
    private String fromEmail;

    @Value("${sendgrid.replyto.email}")
    private String replyToEmail;

    @Value("${app.admin.email:theadvue@qshopn.com}")
    private String adminEmail = "theadvue@qshopn.com";

    @Value("${sendgrid.otp.template-id}")
    private String templateId;

    @Value("${sendgrid.order.info.template-id}")
    private String orderInfoMessageTemplateId;

    @Value("${sendgrid.owner.welcome.template-id}")
    private String ownerWelcomeTemplateId;

    @Value("${sendgrid.support.ticket.template-id}")
    private String supportTicketTemplateId;

    @Value("${sendgrid.subscription.alert.template-id}")
    private String subscriptionAlertTemplateId;


    @Value("${sendgrid.attachment.template-id}")
    private String attachmentTemplateId;


    @Value("${app.mail.provider:smtp}")
    private String mailProvider;

    private final SendGrid sendGrid;
    private final EmailNotificationService emailNotificationService;
    private final EmailTemplateRenderer templateRenderer;

    public EmailService(
            SendGrid sendGrid,
            EmailNotificationService emailNotificationService,
            EmailTemplateRenderer templateRenderer
    ) {
        this.sendGrid = sendGrid;
        this.emailNotificationService = emailNotificationService;
        this.templateRenderer = templateRenderer;
    }

    private boolean useSmtp() {
        return !"sendgrid".equalsIgnoreCase(mailProvider);
    }

    public void sendOtp(String toEmail, String otp) throws IOException {
        if (useSmtp()) {
            String html = templateRenderer.render("otp.html", Map.of("otp", otp));
            emailNotificationService.sendHtmlMail(toEmail, "Your Qshopn Verification Code", html);
            return;
        }

        Email from = new Email(fromEmail);
        Email to = new Email(toEmail);

        Mail mail = new Mail();
        mail.setFrom(from);
        mail.setTemplateId(templateId);

        // Reply-To (required by SendGrid UI)
        mail.setReplyTo(new Email(replyToEmail));

        Personalization personalization = new Personalization();
        personalization.addTo(to);

        // 🔹 Dynamic variable used in template {{otp}}
        personalization.addDynamicTemplateData("otp", otp);

        mail.addPersonalization(personalization);

        Request request = new Request();
        request.setMethod(Method.POST);
        request.setEndpoint("mail/send");
        request.setBody(mail.build());

        try {
            Response response = ResilienceHelper.executeWithResilience(
                    "sendgrid",
                    "sendOtp",
                    3,
                    300L,
                    () -> {
                        Response res = sendGrid.api(request);
                        if (res.getStatusCode() >= 500) {
                            throw new IOException("SendGrid transient status " + res.getStatusCode());
                        }
                        return res;
                    }
            );
            log.info("SendGrid OTP email status={}", response.getStatusCode());
            // SendGrid answers 202 when it accepts the mail. Anything else (400 bad template or data,
            // 401 bad API key, 403 sender not verified) means the OTP was NOT sent, so fail loudly
            // and let the caller use the plain-text fallback.
            if (response.getStatusCode() >= 300) {
                throw new IOException("SendGrid rejected the OTP email: status "
                        + response.getStatusCode() + " " + response.getBody());
            }
        } catch (IOException ex) {
            log.error("Failed to send OTP email via SendGrid: {}", ex.getMessage(), ex);
            throw ex;
        } catch (Exception ex) {
            log.error("Failed to send OTP email via SendGrid: {}", ex.getMessage(), ex);
            throw new IOException("Email delivery service is temporarily unavailable", ex);
        }
    }



    public void sendOwnerWelcome(String ownerEmail, String shopName) throws IOException {
        if (useSmtp()) {
            String html = templateRenderer.render("owner-welcome.html", Map.of("shopName", shopName));
            emailNotificationService.sendHtmlMail(ownerEmail, "Welcome to Qshopn!", html);
            return;
        }

        sendTemplateEmail(
                ownerEmail,
                ownerWelcomeTemplateId,
                Map.of("shopName", shopName)
        );
    }


//tier-last
    public void sendSubscriptionAlert(
            String ownerEmail,
            String ownerName,
            String shopName,
            int daysLeft
    ) throws IOException {
        if (useSmtp()) {
            String html = templateRenderer.render(
                    "subscription-alert.html",
                    Map.of("ownerName", ownerName, "shopName", shopName, "daysLeft", daysLeft)
            );
            emailNotificationService.sendHtmlMail(
                    ownerEmail,
                    "Subscription Renewal Reminder - " + shopName,
                    html
            );
            return;
        }

        sendTemplateEmail(
                ownerEmail,
                subscriptionAlertTemplateId,
                Map.of(
                        "ownerName", ownerName,
                        "shopName", shopName,
                        "daysLeft", daysLeft
                )
        );
    }



    public void sendOrderInfoMail(
            String toEmail,
            String subject,
            String title,
            String recipientName,
            Order order,
            String mainMessage,
            String extraMessage
    ) throws IOException {

        Map<String, Object> data = new HashMap<>();

        data.put("subject", subject);
        data.put("title", title);
        data.put("recipientName", recipientName);
        data.put("mainMessage", mainMessage);
        data.put("orderId", order.getId());
        data.put("orderNumber", order.getFormattedOrderNumber());
        data.put("shopName", order.getShop().getShopName());

        // Optional fields
        data.put(
                "amountLine",
                order.getTotalAmount() != null
                        ? "Amount: ₹" + order.getTotalAmount()
                        : ""
        );

        data.put(
                "extraMessage",
                extraMessage != null ? extraMessage : ""
        );

        if (useSmtp()) {
            String html = templateRenderer.render("order-info.html", data);
            emailNotificationService.sendHtmlMail(toEmail, subject, html);
            return;
        }

        sendTemplateEmail(
                toEmail,
                orderInfoMessageTemplateId,
                data
        );
    }





    public void sendSupportTicketEmail(
            String toEmail,
            String recipientRole,
            String shopName,
            String issueType,
            String message,
            String response // nullable
    ) throws IOException {
        if (useSmtp()) {
            String responseBlock = (response != null && !response.isBlank())
                    ? "<div style='padding:12px 16px;background:#ecfdf5;border:1px solid #a7f3d0;border-radius:8px;font-size:13px;color:#065f46;'>"
                    + "<strong>Response:</strong><br/>" + EmailTemplateRenderer.escapeHtml(response) + "</div>"
                    : "";
            String html = templateRenderer.renderWithRawBlock(
                    "support-ticket.html",
                    Map.of(
                            "recipientRole", recipientRole != null ? recipientRole : "User",
                            "shopName", shopName != null ? shopName : "Qshopn",
                            "issueType", issueType != null ? issueType : "Support",
                            "message", message != null ? message : ""
                    ),
                    Map.of("responseBlock", responseBlock)
            );
            emailNotificationService.sendHtmlMail(
                    toEmail,
                    "Support Ticket Update - " + (shopName != null ? shopName : "Qshopn"),
                    html
            );
            return;
        }

        Map<String, Object> data = new HashMap<>();
        data.put("recipientRole", recipientRole);
        data.put("shopName", shopName);
        data.put("issueType", issueType);
        data.put("message", message);

        if (response != null) {
            data.put("isResponse", true);
            data.put("response", response);
        } else {
            data.put("isResponse", false);
        }

        sendTemplateEmail(
                toEmail,
                supportTicketTemplateId,
                data
        );
    }

    public void sendTemplateMailWithAttachment(
            String toEmail,
            String subject,
            String title,
            String recipientName,
            String mainMessage,
            byte[] fileBytes,
            String fileName
    ) throws IOException {
        if (useSmtp()) {
            String html = templateRenderer.render(
                    "attachment.html",
                    Map.of(
                            "title", title != null ? title : subject,
                            "recipientName", recipientName != null ? recipientName : "Customer",
                            "mainMessage", mainMessage != null ? mainMessage : ""
                    )
            );
            emailNotificationService.sendHtmlMailWithAttachment(toEmail, subject, html, fileBytes, fileName);
            return;
        }

        if (attachmentTemplateId == null || attachmentTemplateId.isBlank()) {
            throw new IllegalStateException("SendGrid attachment template ID is not configured");
        }

        Mail mail = new Mail();
        mail.setFrom(new Email(fromEmail));
        mail.setReplyTo(new Email(replyToEmail));
        mail.setTemplateId(attachmentTemplateId);

        Personalization personalization = new Personalization();
        personalization.addTo(new Email(toEmail));

        personalization.addDynamicTemplateData("subject", subject);
        personalization.addDynamicTemplateData("title", title);
        personalization.addDynamicTemplateData("recipientName", recipientName);
        personalization.addDynamicTemplateData("mainMessage", mainMessage);

        mail.addPersonalization(personalization);

        // 🔹 Attachment
        Attachments attachment = new Attachments();
        attachment.setContent(Base64.getEncoder().encodeToString(fileBytes));
        attachment.setType("application/pdf");
        attachment.setFilename(fileName);
        attachment.setDisposition("attachment");

        mail.addAttachments(attachment);

        Request request = new Request();
        request.setMethod(Method.POST);
        request.setEndpoint("mail/send");
        request.setBody(mail.build());

        sendGrid.api(request);
    }

    public void sendSimpleContactEmail(
            String phone,
            String message
    ) throws IOException {

        Email from = new Email(fromEmail);
        Email to = new Email(adminEmail);

        String subject = "New Contact Request";

        LocalDateTime now = LocalDateTime.now();

        DateTimeFormatter formatter =
                DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");

        String formattedTime = now.format(formatter);

        String cleanPhone = phone.replaceAll("[^0-9]", "");


        String whatsappLink = "https://wa.me/91" + cleanPhone +
                "?text=Hi%20I%20received%20your%20query.";

        if (useSmtp()) {
            String html = templateRenderer.render(
                    "contact-request.html",
                    Map.of(
                            "phone", phone,
                            "message", message != null && !message.isBlank() ? message : "N/A",
                            "formattedTime", formattedTime,
                            "whatsappLink", whatsappLink
                    )
            );
            emailNotificationService.sendHtmlMail(adminEmail, subject, html);
            return;
        }



        String contentText =
                "<div style='font-family: Arial, sans-serif; padding: 20px; background-color: #f9f9f9;'>"

                        + "<div style='max-width: 600px; margin: auto; background: #ffffff; "
                        + "padding: 20px; border-radius: 8px; border: 1px solid #e5e5e5;'>"

                        + "<h2 style='margin-top: 0; color: #111827;'>New WhatsApp Contact Request</h2>"

                        + "<hr style='border: none; border-top: 1px solid #e5e7eb; margin: 20px 0;'/>"

                        + "<p style='margin: 8px 0;'><strong>Phone Number:</strong><br/>"
                        + phone + "</p>"

                        + "<p style='margin: 8px 0;'><strong>Message:</strong><br/>"
                        + (message != null && !message.isBlank() ? message : "N/A") + "</p>"

                        + "<p style='margin: 8px 0; color: #6b7280; font-size: 12px;'>"
                        + "Submitted at: " + formattedTime + "</p>"

                        + "<div style='margin-top:20px;'>"
                        + "<a href='" + whatsappLink + "' "
                        + "style='display:inline-block;"
                        + "padding:12px 18px;"
                        + "background-color:#25D366;"
                        + "color:#ffffff;"
                        + "text-decoration:none;"
                        + "border-radius:6px;"
                        + "font-weight:bold;"
                        + "font-size:14px;'>"
                        + "Open in WhatsApp"
                        + "</a>"
                        + "</div>"



                        + "</div></div>";


        com.sendgrid.helpers.mail.objects.Content content =
                new com.sendgrid.helpers.mail.objects.Content("text/html", contentText);

        Mail mail = new Mail(from, subject, to, content);
        mail.setReplyTo(new Email(replyToEmail));

        Request request = new Request();
        request.setMethod(Method.POST);
        request.setEndpoint("mail/send");
        request.setBody(mail.build());

        Response response = sendGrid.api(request);

        log.info("Contact email sent | status={}", response.getStatusCode());
    }


// Utility method to send any template email with dynamic data
    private void sendTemplateEmail(
            String toEmail,
            String templateId,
            Map<String, Object> dynamicData
    ) throws IOException {

        Mail mail = new Mail();
        mail.setFrom(new Email(fromEmail));
        mail.setReplyTo(new Email(replyToEmail));
        mail.setTemplateId(templateId);

        Personalization personalization = new Personalization();
        personalization.addTo(new Email(toEmail));

        dynamicData.forEach(personalization::addDynamicTemplateData);

        mail.addPersonalization(personalization);

        Request request = new Request();
        request.setMethod(Method.POST);
        request.setEndpoint("mail/send");
        request.setBody(mail.build());

        Response response = sendGrid.api(request);
        log.info("Email sent | status={}", response.getStatusCode());
    }


}

