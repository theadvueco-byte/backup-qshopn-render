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

    @Value("${app.upi.qr-expiry-seconds:300}")
    private int upiQrExpirySeconds = 300;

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
            @RequestParam PaymentMode paymentMode
    ) throws IOException {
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
            @RequestParam("screenshot") MultipartFile screenshot
    ) throws IOException {
        requireOrderInShop(id, code);
        orderService.confirmPayment(id, screenshot);
        return ResponseEntity.ok(Map.of("message", "Payment confirmed"));
    }


    @PatchMapping("/{code}/{id}/cancel")
    public ResponseEntity<?> cancelOrder(
            @PathVariable String code,
            @PathVariable Long id,
            @RequestBody CancelOrderRequest request
    ) throws IOException {
        requireOrderInShop(id, code);
        orderService.cancelOrderByCustomer(
                id,
                request.getEmail(),
                request.getReason()
        );

        return ResponseEntity.ok(Map.of(
                "message", "Order cancelled successfully"
        ));
    }


    @PostMapping("/{code}/{id}/return")
    public ResponseEntity<?> requestReturn(
            @PathVariable String code,
            @PathVariable Long id,
            @RequestBody CancelOrderRequest request
    ) {
        requireOrderInShop(id, code);
        orderService.requestReturnByCustomer(
                id,
                request.getEmail(),
                request.getReason()
        );

        return ResponseEntity.ok(Map.of(
                "message", "Return request submitted successfully"
        ));
    }

    @PostMapping("/{code}/order-track/request-otp")
    public ResponseEntity<?> requestOrderTrackOtp(@PathVariable String code, @RequestBody Map<String, String> body) {
        Long orderId = orderService.resolveOrderId(body.get("orderId"));
        requireOrderInShop(orderId, code);
        String email = body.get("email");
        orderService.sendOrderTrackOtp(orderId, email);
        return ResponseEntity.ok(Map.of("message", "OTP sent to your registered email"));
    }

    @PostMapping("/{code}/order-track/verify-otp")
    public ResponseEntity<?> verifyOrderTrackOtp(@PathVariable String code, @RequestBody Map<String, String> body) {
        Long orderId = orderService.resolveOrderId(body.get("orderId"));
        requireOrderInShop(orderId, code);
        String email = body.get("email");
        String otp = body.get("otp");
        return ResponseEntity.ok(orderService.verifyOrderTrackOtp(orderId, email, otp));
    }

    @GetMapping("/{code}/order-status")
    public ResponseEntity<?> getOrderStatus(
            @PathVariable String code,
            @RequestParam String orderId,
            @RequestParam String email
    ) {
        Long resolvedId = orderService.resolveOrderId(orderId);
        requireOrderInShop(resolvedId, code);
        return ResponseEntity.ok(orderService.getPublicOrderStatus(resolvedId, email));
    }


}
