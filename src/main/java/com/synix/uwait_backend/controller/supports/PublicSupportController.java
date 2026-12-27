package com.synix.uwait_backend.controller.supports;

import com.synix.uwait_backend.dto.ContactRequest;
import com.synix.uwait_backend.dto.SupportTicketRequest;
import com.synix.uwait_backend.model.supports.SupportTicket;
import com.synix.uwait_backend.service.EmailNotificationService;
import com.synix.uwait_backend.service.SupportTicketService;
import com.synix.uwait_backend.service.emailsend.EmailService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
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
//            emailService.sendSimpleContactEmail(
//                    request.getPhone(),
//                    request.getMessage()
//            );
//
            emailNotificationService.sendMail(
                    "theadvue@qshopn.com",
                    " Contact Request from " + request.getPhone(),
                    request.getMessage() == null || request.getMessage().isBlank() ? "(no message)" : request.getMessage()
            );

            return ResponseEntity.ok("Sent successfully");

        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Failed to send");
        }
    }

}

