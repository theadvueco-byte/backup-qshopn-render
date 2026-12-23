package com.synix.uwait_backend.service;

public interface EmailNotificationService {

    void sendMail(String to, String subject, String body);
    void sendHtmlMail(String to, String subject, String htmlBody);
    void sendMailWithAttachment(
            String to,
            String subject,
            String body,
            byte[] attachment,
            String fileName
    );
    void sendHtmlMailWithAttachment(
            String to,
            String subject,
            String htmlBody,
            byte[] attachment,
            String fileName
    );
}
