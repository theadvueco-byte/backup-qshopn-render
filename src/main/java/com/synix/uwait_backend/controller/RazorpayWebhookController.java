package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.model.RazorpayWebhookEvent;
import com.synix.uwait_backend.model.WebhookEventStatus;
import com.synix.uwait_backend.service.SubscriptionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Receives Razorpay webhook events so subscriptions activate or record failure
 * even if the owner closes the browser before the callback redirect completes.
 */
@Slf4j
@RestController
@RequestMapping("/api/webhooks")
@RequiredArgsConstructor
public class RazorpayWebhookController {

    private final SubscriptionService subscriptionService;

    @PostMapping("/razorpay")
    public ResponseEntity<?> handleRazorpayWebhook(
            @RequestBody String rawPayload,
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature,
            @RequestHeader(value = "X-Razorpay-Event-Id", required = false) String eventIdHeader
    ) {
        if (!subscriptionService.verifyWebhookSignature(rawPayload, signature)) {
            log.warn("Rejected Razorpay webhook: invalid or missing X-Razorpay-Signature");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("message", "Invalid webhook signature"));
        }

        RazorpayWebhookEvent event = subscriptionService.recordOrGetWebhookEvent(eventIdHeader, rawPayload);
        if (event.getStatus() == WebhookEventStatus.PROCESSED) {
            return ResponseEntity.ok(Map.of("status", "already_processed"));
        }

        try {
            subscriptionService.processRecordedWebhookEvent(event.getId());
            return ResponseEntity.ok(Map.of("status", "ok"));
        } catch (Exception e) {
            log.error("Failed processing Razorpay webhook eventId={}: {}", event.getEventId(), e.getMessage(), e);
            subscriptionService.markWebhookEventFailed(event.getId(), e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("status", "retry", "message", "Webhook processing failed"));
        }
    }
}
