package com.synix.uwait_backend.controller.testmaildomain;

import com.synix.uwait_backend.model.Order;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.service.EmailNotificationService;
import com.synix.uwait_backend.service.emailsend.EmailService;
import com.synix.uwait_backend.service.emailsend.EmailTemplateRenderer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@Profile("dev")
@PreAuthorize("hasRole('ADMIN')")
@RequestMapping("/mail")
public class MailController {

    @Autowired
    private MailServiceDomain mailService;

    @Autowired
    private EmailService emailService;

    @Autowired
    private EmailTemplateRenderer templateRenderer;

    @Autowired
    private EmailNotificationService emailNotificationService;

    @PostMapping("/send")
    public String sendMail(@RequestParam String to) {
        return mailService.sendMail(to);
    }

    @GetMapping(value = "/preview", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> previewTemplate(
            @RequestParam(defaultValue = "otp") String template
    ) {
        String html = switch (template.toLowerCase()) {
            case "otp" -> templateRenderer.render("otp.html", Map.of("otp", "482910"));
            case "owner-welcome" -> templateRenderer.render("owner-welcome.html", Map.of("shopName", "Test Shop Working"));
            case "subscription-alert" -> templateRenderer.render("subscription-alert.html", Map.of(
                    "ownerName", "Raghaw",
                    "shopName", "Test Shop Working",
                    "daysLeft", 3
            ));
            case "order-info" -> templateRenderer.render("order-info.html", Map.of(
                    "title", "Order Confirmed",
                    "recipientName", "Raghaw Vijey",
                    "mainMessage", "Your order has been confirmed and is being prepared.",
                    "orderNumber", "2026-12-00003",
                    "shopName", "Test Shop Working",
                    "amountLine", "Amount: ₹339.00",
                    "extraMessage", "Coupon SAVE10 applied (-₹10.00)"
            ));
            case "support-ticket" -> templateRenderer.renderWithRawBlock(
                    "support-ticket.html",
                    Map.of(
                            "recipientRole", "Shop Owner",
                            "shopName", "Test Shop Working",
                            "issueType", "ORDER_ISSUE",
                            "message", "Customer requested delivery update for order #2026-12-00003."
                    ),
                    Map.of("responseBlock",
                            "<div style='padding:12px 16px;background:#ecfdf5;border:1px solid #a7f3d0;border-radius:8px;font-size:13px;color:#065f46;'>"
                                    + "<strong>Response:</strong><br/>Your order is out for delivery today.</div>")
            );
            case "attachment" -> templateRenderer.render("attachment.html", Map.of(
                    "title", "Order Invoice",
                    "recipientName", "Raghaw Vijey",
                    "mainMessage", "Thank you for shopping with Test Shop Working."
            ));
            case "contact-request" -> templateRenderer.render("contact-request.html", Map.of(
                    "phone", "+91 9514548097",
                    "message", "Interested in onboarding my store on Qshopn.",
                    "formattedTime", "23 Dec 2026, 02:40 PM",
                    "whatsappLink", "https://wa.me/919514548097"
            ));
            default -> "<p>Unknown template. Try: otp, owner-welcome, subscription-alert, order-info, support-ticket, attachment, contact-request</p>";
        };
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(html.replace("cid:qshopn-logo", "/qshopn.png"));
    }

    @PostMapping("/test-all")
    public ResponseEntity<Map<String, Object>> sendAllTestTemplates(
            @RequestParam(defaultValue = "dharanpostmail@gmail.com") String to
    ) {
        Map<String, String> results = new LinkedHashMap<>();

        Shop mockShop = new Shop();
        mockShop.setShopName("Test Shop Working");

        Order mockOrder = new Order();
        mockOrder.setId(42L);
        mockOrder.setOrderNumber("2026-12-00003");
        mockOrder.setTotalAmount(BigDecimal.valueOf(339));
        mockOrder.setShop(mockShop);

        try {
            emailService.sendOtp(to, "482910");
            results.put("otp.html", "SENT");
        } catch (Exception e) {
            results.put("otp.html", "FAILED: " + e.getMessage());
        }

        try {
            emailService.sendOwnerWelcome(to, "Test Shop Working");
            results.put("owner-welcome.html", "SENT");
        } catch (Exception e) {
            results.put("owner-welcome.html", "FAILED: " + e.getMessage());
        }

        try {
            emailService.sendSubscriptionAlert(to, "Raghaw", "Test Shop Working", 3);
            results.put("subscription-alert.html", "SENT");
        } catch (Exception e) {
            results.put("subscription-alert.html", "FAILED: " + e.getMessage());
        }

        try {
            emailService.sendOrderInfoMail(
                    to,
                    "Test Order Update #2026-12-00003",
                    "Order Confirmed",
                    "Raghaw Vijey",
                    mockOrder,
                    "Your order has been confirmed and is being prepared.",
                    "Coupon SAVE10 applied (-₹10.00)"
            );
            results.put("order-info.html", "SENT");
        } catch (Exception e) {
            results.put("order-info.html", "FAILED: " + e.getMessage());
        }

        try {
            emailService.sendSupportTicketEmail(
                    to,
                    "Shop Owner",
                    "Test Shop Working",
                    "ORDER_ISSUE",
                    "Customer requested delivery update for order #2026-12-00003.",
                    "Your order is out for delivery today."
            );
            results.put("support-ticket.html", "SENT");
        } catch (Exception e) {
            results.put("support-ticket.html", "FAILED: " + e.getMessage());
        }

        try {
            byte[] samplePdf = "Qshopn Sample Attachment".getBytes(StandardCharsets.UTF_8);
            emailService.sendTemplateMailWithAttachment(
                    to,
                    "Test Invoice Attachment",
                    "Order Invoice",
                    "Raghaw Vijey",
                    "Thank you for shopping with Test Shop Working.",
                    samplePdf,
                    "sample-invoice.txt"
            );
            results.put("attachment.html", "SENT");
        } catch (Exception e) {
            results.put("attachment.html", "FAILED: " + e.getMessage());
        }

        try {
            String html = templateRenderer.render("contact-request.html", Map.of(
                    "phone", "+91 9514548097",
                    "message", "Interested in onboarding my store on Qshopn.",
                    "formattedTime", "23 Dec 2026, 02:40 PM",
                    "whatsappLink", "https://wa.me/919514548097"
            ));
            emailNotificationService.sendHtmlMail(to, "Test Contact Request", html);
            results.put("contact-request.html", "SENT");
        } catch (Exception e) {
            results.put("contact-request.html", "FAILED: " + e.getMessage());
        }

        return ResponseEntity.ok(Map.of("recipient", to, "templates", results));
    }
}
