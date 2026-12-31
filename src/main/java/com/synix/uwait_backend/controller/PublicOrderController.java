package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.dto.CancelOrderRequest;
import com.synix.uwait_backend.dto.CreateOrderRequest;
import com.synix.uwait_backend.dto.PublicShopResponse;
import com.synix.uwait_backend.model.*;
import com.synix.uwait_backend.repository.CategoryRepository;
import com.synix.uwait_backend.repository.OrderRepository;
import com.synix.uwait_backend.repository.ShopRepository;
import com.synix.uwait_backend.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import jakarta.validation.Valid;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/public")
@RequiredArgsConstructor
public class PublicOrderController {

    private final OrderService orderService;
    private final ShopRepository shopRepo;
    private final CategoryRepository categoryRepo;
    private final OrderRepository orderRepo;
    private final com.synix.uwait_backend.service.OrderTrackAccess orderTrackAccess;

    @Value("${app.upi.qr-expiry-seconds:300}")
    private int upiQrExpirySeconds = 300;

    /** At most 20 calls a minute from one address for these customer actions (also stops order-number guessing). */
    private static void limit(jakarta.servlet.http.HttpServletRequest request, String name) {
        String forwarded = request.getHeader("X-Forwarded-For");
        String ip = forwarded != null && !forwarded.isBlank() ? forwarded.split(",")[0].trim() : request.getRemoteAddr();
        if (!com.synix.uwait_backend.util.RateLimiter.tryAcquire(name + ":" + ip, 20, 60_000L)) {
            throw new com.synix.uwait_backend.exception.TooManyRequestsException("Too many requests. Please wait a minute and try again");
        }
    }

    private void requireOrderInShop(Long orderId, String shopCode) {
        Order order = orderRepo.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (order.getShop() == null || order.getShop().getPublicCode() == null
                || !order.getShop().getPublicCode().equalsIgnoreCase(shopCode)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found for this shop");
        }
    }


    /* -------- GET PRODUCTS (PUBLIC) -------- */
    @GetMapping("/{code}/products")
    public ResponseEntity<?> getProducts(
            @PathVariable String code,
            @RequestParam(required = false) Long categoryId
    ) {
        return ResponseEntity.ok(
                orderService.getPublicProducts(code, categoryId)
        );
    }

    @GetMapping("/{code}/categories")
    public List<Category> listPublic(@PathVariable String code) {
        Shop shop = shopRepo.findByPublicCode(code)
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        return categoryRepo.findByShopId(shop.getId());
    }


    @GetMapping("/{publicCode}/offer")
    public ResponseEntity<?> getShopOffer(@PathVariable String publicCode) {

        Shop shop = shopRepo.findByPublicCode(publicCode)
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        // Optional: return only offer-related data
        Map<String, Object> response = new HashMap<>();
        response.put("offerName", shop.getShopOfferName());
        response.put("offerPercent", shop.getShopOfferPercent());
        response.put("active", shop.getOfferActive());

        return ResponseEntity.ok(response);
    }


    @GetMapping("/{code}/qr")
    public ResponseEntity<byte[]> downloadQr(@PathVariable String code) throws IOException {

        Shop shop = shopRepo.findByPublicCode(code)
                .orElseThrow(() -> new RuntimeException("Shop not found"));


        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=shop-qr.png"
                )
                .contentType(MediaType.IMAGE_PNG)
                .body(shop.getQrCode());
    }


    @GetMapping("{code}")
    public ResponseEntity<?> getShopPublic(@PathVariable String code) {
        Shop shop = shopRepo.findByPublicCode(code)
                .orElseThrow(() -> new RuntimeException("Shop not found"));
        return ResponseEntity.ok(PublicShopResponse.from(shop));
    }

//    @GetMapping("{id}/image")
//    public ResponseEntity<byte[]> getProductImage(@PathVariable Long id) {
//
//        Product product = productRepository.findById(id).orElseThrow();
//
//        return ResponseEntity.ok()
//                .contentType(MediaType.parseMediaType(product.getImageType()))
//                .cacheControl(CacheControl.maxAge(30, TimeUnit.DAYS))
//                .body(product.getImageData());
//    }

    /* -------- PLACE ORDER -------- */
    @PostMapping("/{code}/order")
    public ResponseEntity<?> placeOrder(
            @PathVariable String code,
            @Valid @RequestBody CreateOrderRequest request,
            @RequestParam PaymentMode paymentMode,
            jakarta.servlet.http.HttpServletRequest http
    ) throws IOException {
        limit(http, "place-order");
        Order savedOrder = orderService.placeOrder(code, request, paymentMode);

        return ResponseEntity.ok(Map.of(
                "orderId", savedOrder.getId(),
                "orderNumber", savedOrder.getFormattedOrderNumber(),
                "message", "Order placed successfully"
        ));
    }
    /* -------- GET UPI LINK -------- */
    @GetMapping("/{code}/order/{id}/pay-upi")
    public ResponseEntity<?> payViaUpi(@PathVariable String code, @PathVariable Long id) {
        requireOrderInShop(id, code);
        String upiLink = orderService.generateUpiLink(id);
        int ttlSeconds = Math.max(upiQrExpirySeconds, 60);
        String expiresAt = java.time.Instant.now().plusSeconds(ttlSeconds).toString();
        return ResponseEntity.ok(Map.of(
                "upiLink", upiLink,
                "expiresInSeconds", ttlSeconds,
                "expiresAt", expiresAt
        ));
    }

    /* -------- CONFIRM PAYMENT -------- */
    @PostMapping("/{code}/order/{id}/confirm-payment")
    public ResponseEntity<?> confirmPayment(
            @PathVariable String code,
            @PathVariable Long id,
            @RequestParam("screenshot") MultipartFile screenshot,
            jakarta.servlet.http.HttpServletRequest http
    ) throws IOException {
        limit(http, "order-confirm-payment");
        requireOrderInShop(id, code);
        orderService.confirmPayment(id, screenshot);
        return ResponseEntity.ok(Map.of("message", "Payment confirmed"));
    }


    @PatchMapping("/{code}/{id}/cancel")
    public ResponseEntity<?> cancelOrder(
            @PathVariable String code,
            @PathVariable Long id,
            @RequestBody CancelOrderRequest request,
            @RequestHeader(value = "X-Order-Token", required = false) String token,
            jakarta.servlet.http.HttpServletRequest http
    ) throws IOException {
        limit(http, "order-cancel");
        requireOrderInShop(id, code);
        requireUnpaidUpiOrder(id);
        orderService.cancelOrderByCustomer(
                id,
                request.getEmail(),
                request.getReason()
        );

        return ResponseEntity.ok(Map.of(
                "message", "Order cancelled successfully"
        ));
    }

    /** The payment page may cancel an order at once, but only while it still waits for the UPI payment. */
    private void requireUnpaidUpiOrder(Long orderId) {
        Order order = orderRepo.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (order.getStatus() != com.synix.uwait_backend.model.OrderStatus.NEW
                || order.getPaymentMode() != com.synix.uwait_backend.model.PaymentMode.UPI) {
            throw new IllegalArgumentException("Please send a cancellation request from the order tracking page");
        }
    }

    /** From the order tracking page: the shop owner decides on the request. */
    @PatchMapping("/{code}/{id}/cancel-request")
    public ResponseEntity<?> requestCancellation(
            @PathVariable String code,
            @PathVariable Long id,
            @RequestBody CancelOrderRequest request,
            @RequestHeader(value = "X-Order-Token", required = false) String token,
            jakarta.servlet.http.HttpServletRequest http
    ) {
        limit(http, "order-cancel-request");
        requireOrderInShop(id, code);
        // asking to cancel needs the OTP check, like looking at the order
        orderTrackAccess.require(id, request.getEmail(), token);
        orderService.requestCancellationByCustomer(id, request.getEmail(), request.getReason());
        return ResponseEntity.ok(Map.of("message", "Cancellation request sent to the shop"));
    }


    @PostMapping("/{code}/{id}/return")
    public ResponseEntity<?> requestReturn(
            @PathVariable String code,
            @PathVariable Long id,
            @RequestBody CancelOrderRequest request,
            @RequestHeader(value = "X-Order-Token", required = false) String token,
            jakarta.servlet.http.HttpServletRequest http
    ) {
        limit(http, "order-return");
        requireOrderInShop(id, code);
        orderTrackAccess.require(id, request.getEmail(), token);
        orderService.requestReturnByCustomer(
                id,
                request.getEmail(),
                request.getReason(),
                request.getItems()
        );

        return ResponseEntity.ok(Map.of(
                "message", "Return request submitted successfully"
        ));
    }

    @PostMapping("/{code}/order-track/request-otp")
    public ResponseEntity<?> requestOrderTrackOtp(@PathVariable String code, @RequestBody Map<String, String> body,
                                                  jakarta.servlet.http.HttpServletRequest http) {
        limit(http, "track-otp");
        Long orderId = resolveForTracking(body.get("orderId"));
        String email = body.get("email");
        orderService.sendOrderTrackOtp(orderId, email, code);
        return ResponseEntity.ok(Map.of("message", "OTP sent to your registered email"));
    }

    @PostMapping("/{code}/order-track/verify-otp")
    public ResponseEntity<?> verifyOrderTrackOtp(@RequestBody Map<String, String> body,
                                                 jakarta.servlet.http.HttpServletRequest http) {
        limit(http, "track-verify");
        Long orderId = resolveForTracking(body.get("orderId"));
        String email = body.get("email");
        String otp = body.get("otp");
        return ResponseEntity.ok(orderService.verifyOrderTrackOtp(orderId, email, otp));
    }

    @GetMapping("/{code}/order-status")
    public ResponseEntity<?> getOrderStatus(
            @PathVariable String code,
            @RequestParam String orderId,
            @RequestParam String email,
            @RequestHeader(value = "X-Order-Token", required = false) String token,
            jakarta.servlet.http.HttpServletRequest http
    ) {
        limit(http, "track-status");
        Long resolvedId = resolveForTracking(orderId);
        // an order number and an email address alone show nothing: the OTP check must have been done
        orderTrackAccess.require(resolvedId, email, token);
        return ResponseEntity.ok(orderService.getPublicOrderStatus(resolvedId, email));
    }

    /** An unknown order number gets the same answer as a wrong email. */
    private Long resolveForTracking(String orderIdentifier) {
        try {
            return orderService.resolveOrderId(orderIdentifier);
        } catch (RuntimeException e) {
            throw new RuntimeException("Order not found or email does not match.");
        }
    }


}
