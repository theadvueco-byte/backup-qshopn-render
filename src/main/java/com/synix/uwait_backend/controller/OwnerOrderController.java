package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.dto.ownerorder.OwnerOrderDetailsResponse;
import com.synix.uwait_backend.dto.ownerorder.OwnerOrderSummaryResponse;
import com.synix.uwait_backend.dto.ownerorder.PaymentVerificationResponse;
import com.synix.uwait_backend.model.*;
import com.synix.uwait_backend.repository.*;
import com.synix.uwait_backend.service.AdminNotificationService;
import com.synix.uwait_backend.service.BillingService;
import com.synix.uwait_backend.service.OrderService;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;


@RestController
@RequestMapping("/owner/orders")
@RequiredArgsConstructor
public class OwnerOrderController {

    private final OrderService orderService;
    private final OrderRepository orderRepo;
    private final ShopRepository shopRepo;
    private final ProductRepository productRepo;
    private final StockHistoryRepository stockHistoryRepo;
    private final BillingService billingService;

    private final AdminNotificationService adminNotificationService;
    private final AdminRepository adminRepo;


    /**
     * Every change to an order must be made by the owner of the shop the order belongs to.
     * Another shop's order looks exactly like an order that does not exist.
     */
    private void requireOwnOrder(Long orderId, Authentication auth) {
        if (auth == null || !auth.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        Shop shop = shopRepo.findByOwner_Email(auth.getName())
                .orElseThrow(() -> new RuntimeException("Order not found"));
        Order order = orderRepo.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));
        if (order.getShop() == null || !order.getShop().getId().equals(shop.getId())) {
            throw new RuntimeException("Order not found");
        }
    }

    @GetMapping
    public List<OwnerOrderSummaryResponse> list(Authentication auth) {
        if (auth == null || !auth.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }

        Shop shop = shopRepo.findByOwner_Email(auth.getName())
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        return orderRepo.findOwnerOrders(shop.getId());
    }

    @GetMapping("/{orderId}")
    public OwnerOrderDetailsResponse getOrderDetails(
            @PathVariable String orderId,
            Authentication auth
    ) {
        if (auth == null || !auth.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        Long resolvedId = orderService.resolveOrderId(orderId);
        return orderService.getOwnerOrderDetails(resolvedId, auth.getName());
    }

    @GetMapping("/{id}/verify-payment")
    public ResponseEntity<PaymentVerificationResponse> getPaymentDetails(
            @PathVariable Long id,
            Authentication auth
    ) {
        return ResponseEntity.ok(
                orderService.getPaymentVerificationDetails(id, auth.getName())
        );
    }


    @PatchMapping("/{id}/verify-payment")
    public ResponseEntity<?> verifyPayment(@PathVariable Long id, Authentication auth) throws IOException {
        requireOwnOrder(id, auth);
        orderService.verifyPaymentByOwner(id);
        return ResponseEntity.ok(Map.of(
                "message", "Payment verified and order confirmed"
        ));
    }

    @PatchMapping("/{id}/reject-payment")
    public ResponseEntity<?> rejectPayment(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body,
            Authentication auth
    ) {
        requireOwnOrder(id, auth);
        String reason = body != null ? body.get("reason") : null;
        orderService.rejectPaymentByOwner(id, reason);
        return ResponseEntity.ok(Map.of(
                "message", "Payment screenshot rejected"
        ));
    }

    @PatchMapping("/{id}/return/approve")
    public ResponseEntity<?> approveReturn(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body,
            Authentication auth
    ) {
        requireOwnOrder(id, auth);
        String responseMessage = body != null && body.get("responseMessage") != null
                ? String.valueOf(body.get("responseMessage"))
                : null;
        boolean restoreStock = body == null || body.get("restoreStock") == null
                || Boolean.parseBoolean(String.valueOf(body.get("restoreStock")));
        boolean markResolved = body != null && body.get("markResolved") != null
                && Boolean.parseBoolean(String.valueOf(body.get("markResolved")));

        orderService.approveReturnByOwner(id, responseMessage, restoreStock, markResolved);
        return ResponseEntity.ok(Map.of(
                "message", markResolved
                        ? "Return approved and paid amount marked resolved"
                        : "Return approved and stock restored"
        ));
    }

    @PatchMapping("/{id}/return/reject")
    public ResponseEntity<?> rejectReturn(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body,
            Authentication auth
    ) {
        requireOwnOrder(id, auth);
        String responseMessage = body != null ? body.get("responseMessage") : null;
        orderService.rejectReturnByOwner(id, responseMessage);
        return ResponseEntity.ok(Map.of(
                "message", "Return request rejected"
        ));
    }

    @PatchMapping("/{id}/cancel-request/approve")
    public ResponseEntity<?> approveCancellation(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body,
            Authentication auth
    ) {
        requireOwnOrder(id, auth);
        orderService.approveCancellationByOwner(id, body != null ? body.get("responseMessage") : null);
        return ResponseEntity.ok(Map.of("message", "Cancellation approved and the order is cancelled"));
    }

    @PatchMapping("/{id}/cancel-request/reject")
    public ResponseEntity<?> rejectCancellation(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body,
            Authentication auth
    ) {
        requireOwnOrder(id, auth);
        orderService.rejectCancellationByOwner(id, body != null ? body.get("responseMessage") : null);
        return ResponseEntity.ok(Map.of("message", "Cancellation request rejected"));
    }

    @PatchMapping("/{id}/return/resolve")
    public ResponseEntity<?> resolveReturnRefund(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body,
            Authentication auth
    ) {
        requireOwnOrder(id, auth);
        String refundRef = body != null ? body.get("refundRef") : null;
        String responseMessage = body != null ? body.get("responseMessage") : null;
        java.math.BigDecimal refundAmount = null;
        String rawAmount = body != null ? body.get("refundAmount") : null;
        if (rawAmount != null && !rawAmount.isBlank()) {
            try {
                refundAmount = new java.math.BigDecimal(rawAmount.trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Enter a valid refund amount");
            }
        }
        orderService.resolveReturnRefundByOwner(id, refundRef, responseMessage, refundAmount);
        return ResponseEntity.ok(Map.of(
                "message", "Paid amount returned and return marked resolved"
        ));
    }

    @PutMapping("/{id}/complete")
    @Transactional
    public ResponseEntity<?> complete(@PathVariable Long id, Authentication auth) {

        requireOwnOrder(id, auth);
        Order order = orderRepo.findById(id)
                .orElseThrow(() -> new RuntimeException("Order not found"));

        if (order.getStatus() == OrderStatus.COMPLETED) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Order already completed"));
        }

//        // 1️⃣ Reduce stock
//        for (OrderItem item : order.getItems()) {
//
//            Product product = item.getProduct();
//
//            if (product.getStock() < item.getQuantity()) {
//                throw new RuntimeException(
//                        "Insufficient stock for " + product.getName()
//                );
//            }
//
//            product.setStock(product.getStock() - item.getQuantity());
//            productRepo.save(product);
//        }

        // 2️⃣ Mark order completed
        order.setStatus(OrderStatus.COMPLETED);
        if (order.getCompletedAt() == null) {
            order.setCompletedAt(java.time.LocalDateTime.now());
        }

        orderRepo.save(order);

        // 3️⃣ Save stock snapshot
        updateStockHistory(order.getShop());

        List<Admin> admins = adminRepo.findAll();

        for (Admin admin : admins) {
            adminNotificationService.createNotification(
                    admin,
                    "Order Completed",
                    "Order #" + order.getId() + " from shop '" + order.getShop().getPublicCode() + "' has been completed.",

                    NotificationSourceType.SHOP_OWNER
            );
        }

        return ResponseEntity.ok(
                Map.of(
                        "message", "Order completed successfully",
                        "orderId", order.getId()
                )
        );
    }
    private void updateStockHistory(Shop shop) {
        LocalDate today = LocalDate.now();

        Long totalStock = productRepo.findTotalStock(shop);

        StockHistory history = stockHistoryRepo
                .findByShopAndDate(shop, today)
                .orElseGet(() -> {
                    StockHistory h = new StockHistory();
                    h.setShop(shop);
                    h.setDate(today);
                    return h;
                });

        history.setStock(totalStock);
        stockHistoryRepo.save(history);
    }


    @PatchMapping("/{id}/cancel")
    public ResponseEntity<?> cancelOrder(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body,
            Authentication auth
    ) throws IOException {
        requireOwnOrder(id, auth);
        String reason = body != null ? body.get("reason") : null;
        orderService.cancelOrderByOwner(id, reason);

        return ResponseEntity.ok(Map.of(
                "message", "Order cancelled successfully"
        ));
    }

    @PatchMapping("/{id}/out-for-delivery")
    public ResponseEntity<?> markOutForDelivery(@PathVariable Long id, Authentication auth) throws IOException {
        requireOwnOrder(id, auth);
        Order order = orderRepo.findById(id)
                .orElseThrow(() -> new RuntimeException("Order not found"));

        orderService.markOutForDelivery(id);

        billingService.sendInvoiceToCustomer(order);


        return ResponseEntity.ok(Map.of(
                "message", "Order marked as Out for Delivery"
        ));
    }
}

