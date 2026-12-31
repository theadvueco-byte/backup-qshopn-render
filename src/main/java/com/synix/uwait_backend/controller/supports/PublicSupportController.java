package com.synix.uwait_backend.controller.supports;

import com.synix.uwait_backend.dto.ContactRequest;
import com.synix.uwait_backend.dto.SupportTicketRequest;
import com.synix.uwait_backend.model.NotificationSourceType;
import com.synix.uwait_backend.model.supports.ContactQuery;
import com.synix.uwait_backend.model.supports.SupportTicket;
import com.synix.uwait_backend.repository.ContactQueryRepository;
import com.synix.uwait_backend.service.AdminNotificationService;
import com.synix.uwait_backend.service.EmailNotificationService;
import com.synix.uwait_backend.service.SupportTicketService;
import com.synix.uwait_backend.service.emailsend.EmailService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.Map;

@RestController
@RequestMapping("/api/public/support")
@RequiredArgsConstructor
public class PublicSupportController {

    private final SupportTicketService service;
   // private final EmailService emailService;

    //smtp email service
    private final EmailNotificationService emailNotificationService;
    private final AdminNotificationService adminNotificationService;

    @Autowired(required = false)
    private ContactQueryRepository contactQueryRepo;

    @Value("${app.admin.email:theadvue@qshopn.com}")
    private String adminEmail = "theadvue@qshopn.com";

    @PostMapping
    public ResponseEntity<?> raise(@Valid @RequestBody SupportTicketRequest req,
                                   jakarta.servlet.http.HttpServletRequest http) throws IOException {
        limit(http, "ticket-raise");
        SupportTicket ticket = service.raiseTicket(req);
        return ResponseEntity.ok(Map.of(
                "ticketId", ticket.getId(),
                "message", "Request submitted successfully"
        ));
    }

    /** At most 20 calls a minute from one address (stops many tickets at once and guessing of ticket numbers). */
    private static void limit(jakarta.servlet.http.HttpServletRequest request, String name) {
        String forwarded = request.getHeader("X-Forwarded-For");
        String ip = forwarded != null && !forwarded.isBlank() ? forwarded.split(",")[0].trim() : request.getRemoteAddr();
        if (!com.synix.uwait_backend.util.RateLimiter.tryAcquire(name + ":" + ip, 20, 60_000L)) {
            throw new com.synix.uwait_backend.exception.TooManyRequestsException("Too many requests. Please wait a minute and try again");
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> track(
            @PathVariable Long id,
            @RequestParam String email,
            jakarta.servlet.http.HttpServletRequest http
    ) {
        limit(http, "ticket-track");
        return ResponseEntity.ok(service.getTicketForCustomer(id, email));
    }

    @PostMapping("/contact")
    public ResponseEntity<?> contact(@Valid @RequestBody ContactRequest request,
                                     jakarta.servlet.http.HttpServletRequest http) {

        // at most 5 requests a minute from one address, so the inbox cannot be flooded
        String forwarded = http.getHeader("X-Forwarded-For");
        String ip = forwarded != null && !forwarded.isBlank() ? forwarded.split(",")[0].trim() : http.getRemoteAddr();
        if (!com.synix.uwait_backend.util.RateLimiter.tryAcquire("contact:" + ip, 5, 60_000L)) {
            throw new com.synix.uwait_backend.exception.TooManyRequestsException("Too many requests. Please wait a minute and try again");
        }

        try {
            String msg = request.getMessage() == null || request.getMessage().isBlank()
                    ? "(no message)"
                    : request.getMessage().trim();

            if (contactQueryRepo != null) {
                contactQueryRepo.save(ContactQuery.builder()
                        .phone(request.getPhone())
                        .message(msg)
                        .status("NEW")
                        .createdAt(java.time.LocalDateTime.now(java.time.ZoneId.of("Asia/Kolkata")))
                        .build());
            }

            emailNotificationService.sendMail(
                    adminEmail,
                    "Contact Request from " + request.getPhone(),
                    msg
            );

            if (adminNotificationService != null) {
                adminNotificationService.notifyAllAdmins(
                        "New Landing Page Contact Request",
                        "WhatsApp: " + request.getPhone() + " — " + msg,
                        NotificationSourceType.SYSTEM
                );
            }

            return ResponseEntity.ok("Sent successfully");

        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Failed to send");
        }
    }

}

