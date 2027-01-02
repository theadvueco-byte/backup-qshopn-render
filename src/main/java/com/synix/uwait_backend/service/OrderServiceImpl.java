package com.synix.uwait_backend.service;

import com.synix.uwait_backend.dto.CreateOrderItemRequest;
import com.synix.uwait_backend.dto.CreateOrderRequest;
import com.synix.uwait_backend.dto.ProductResponse;
import com.synix.uwait_backend.dto.ReturnItemSelection;
import com.synix.uwait_backend.dto.ownerorder.OrderItemResponse;
import com.synix.uwait_backend.dto.ownerorder.OrderTimelineEventResponse;
import com.synix.uwait_backend.dto.ownerorder.OwnerOrderDetailsResponse;
import com.synix.uwait_backend.dto.ownerorder.PaymentVerificationResponse;
import com.synix.uwait_backend.model.*;
import com.synix.uwait_backend.model.subscription.Subscription;
import com.synix.uwait_backend.repository.*;
import com.synix.uwait_backend.service.emailsend.EmailService;
import com.synix.uwait_backend.util.PaymentImageValidator;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
public class OrderServiceImpl implements OrderService{

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(OrderServiceImpl.class);

    private final OrderRepository orderRepo;
    private final ShopRepository shopRepo;
    private final ProductRepository productRepo;
    private final FileStorageService fileStorage;
    private final EmailService emailService;
    private final OrderRequestRepository orderRequestRepo;
    private final  SubscriptionGuardService subscriptionGuard;
    private final NotificationService notificationService;
    private final StockHistoryRepository stockHistoryRepo;
    private final PromoCodeService promoCodeService;
    private final PaymentImageValidator paymentImageValidator;
    private final PaymentProofAuditRepository paymentProofAuditRepo;
    private final OrderTimelineEventRepository timelineRepo;
    private final StockManagementService stockManagementService;
    private final MoneyCalculationService moneyCalculationService;
    private final ShopAuthorizationService shopAuthorizationService;

    //smtp email service
    private final EmailNotificationService emailNotificationService;
    private final ZoneId appZoneId;

    private static final java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.locks.ReentrantLock>
            ORDER_NUMBER_LOCKS = new java.util.concurrent.ConcurrentHashMap<>();

    @Value("${app.frontend-url:http://localhost:5173}")
    private String frontendBaseUrl = "http://localhost:5173";

    private ZoneId zone() {
        return appZoneId != null ? appZoneId : ZoneId.of("Asia/Kolkata");
    }

    private String buildTrackOrderUrl(Order order) {
        String base = (frontendBaseUrl != null && !frontendBaseUrl.isBlank())
                ? frontendBaseUrl.replaceAll("/+$", "")
                : "http://localhost:5173";
        String code = order != null && order.getShop() != null && order.getShop().getPublicCode() != null
                ? order.getShop().getPublicCode()
                : "";
        return base + "/" + code + "/order-track";
    }

    private void sendPayLaterConfirmationEmail(Order order) {
        if (order == null || order.getCustomerEmail() == null || order.getCustomerEmail().isBlank()) return;
        try {
            String orderRef = order.getFormattedOrderNumber();
            String shopName = order.getShop() != null ? order.getShop().getShopName() : "QShopn Store";
            StringBuilder body = new StringBuilder();
            body.append("Hello ").append(order.getCustomerName()).append(",\n\n");
            body.append("Your Pay Later order has been placed with ").append(shopName).append(".\n\n");
            body.append("Order ID: ").append(orderRef).append("\n");
            body.append("Shop: ").append(shopName).append("\n");
            body.append("Amount Payable: ₹").append(order.getTotalAmount()).append("\n");
            body.append("Payment Status: Pending (UPI Pay Later)\n\n");
            if (order.getItems() != null && !order.getItems().isEmpty()) {
                body.append("Order Summary:\n");
                for (OrderItem item : order.getItems()) {
                    body.append("- ").append(item.getProductName())
                        .append(" x ").append(item.getQuantity())
                        .append(" = ₹").append(item.getTotalPrice()).append("\n");
                }
                body.append("\n");
            }
            body.append("To complete your UPI payment later, open Track Order:\n");
            body.append(buildTrackOrderUrl(order)).append("\n");
            body.append("Enter your email and Order ID (").append(orderRef).append("), verify the OTP, and click 'Get UPI Payment Link' to pay and upload your screenshot.\n");

            emailNotificationService.sendMail(
                    order.getCustomerEmail(),
                    "Order Confirmed (Payment Pending) - " + orderRef,
                    body.toString()
            );
        } catch (Exception ex) {
            log.error("Failed to send Pay Later confirmation email for order={}: {}", order.getId(), ex.getMessage(), ex);
        }
    }

    private void recordTimeline(Order order, String eventType, String title, String description, String actor) {
        if (order == null || order.getId() == null) return;
        OrderTimelineEvent ev = new OrderTimelineEvent();
        ev.setOrder(order);
        ev.setEventType(eventType);
        ev.setTitle(title);
        ev.setDescription(description);
        ev.setActor(actor != null ? actor : "System");
        timelineRepo.save(ev);

        if (order.getShop() != null && !"ORDER_PLACED".equals(eventType)) {
            String orderNo = order.getFormattedOrderNumber();
            String msg = "Order #" + orderNo
                    + (description != null && !description.isBlank() ? " — " + description : "");
            notificationService.createNotification(order.getShop(), title, msg, orderNo);
        }
    }

    private List<OrderTimelineEventResponse> buildOrderTimeline(Order order) {
        List<OrderTimelineEvent> events = timelineRepo.findByOrderIdOrderByCreatedAtAscIdAsc(order.getId());
        if (!events.isEmpty()) {
            return events.stream()
                    .map(e -> new OrderTimelineEventResponse(
                            e.getEventType(),
                            e.getTitle(),
                            e.getDescription(),
                            e.getActor(),
                            e.getCreatedAt()
                    ))
                    .toList();
        }

        List<OrderTimelineEventResponse> fallback = new ArrayList<>();
        if (order.getCreatedAt() != null) {
            fallback.add(new OrderTimelineEventResponse(
                    "ORDER_PLACED",
                    "Order Placed",
                    "Payment Mode: " + order.getPaymentMode(),
                    "Customer",
                    order.getCreatedAt()
            ));
        }
        if (order.getCompletedAt() != null) {
            fallback.add(new OrderTimelineEventResponse(
                    "COMPLETED",
                    "Order Completed",
                    "Order delivered and completed",
                    "Shop Owner",
                    order.getCompletedAt()
            ));
        }
        if (order.getReturnRequestedAt() != null) {
            fallback.add(new OrderTimelineEventResponse(
                    "RETURN_REQUESTED",
                    "Return Requested",
                    order.getReturnReason(),
                    "Customer",
                    order.getReturnRequestedAt()
            ));
        }
        if (order.getReturnedAt() != null) {
            fallback.add(new OrderTimelineEventResponse(
                    "RETURN_APPROVED",
                    "Return Approved",
                    "Order marked as returned",
                    "Shop Owner",
                    order.getReturnedAt()
            ));
        }
        if (order.getReturnResolvedAt() != null) {
            fallback.add(new OrderTimelineEventResponse(
                    "REFUND_RESOLVED",
                    "Refund Resolved",
                    order.getReturnRefundRef() != null ? "Ref: " + order.getReturnRefundRef() : "Paid amount returned",
                    "Shop Owner",
                    order.getReturnResolvedAt()
            ));
        }
        return fallback;
    }

    @Value("${order.return.window-days:7}")
    private int returnWindowDays;

    private record TrackOtpEntry(String otp, LocalDateTime expiresAt, int wrongAttempts, LocalDateTime lockedUntil) {}

    private final OrderTrackAccess orderTrackAccess;
    private final Map<String, TrackOtpEntry> trackOtpStore = new ConcurrentHashMap<>();
    private final SecureRandom otpRandom = new SecureRandom();

    private String buildTrackOtpKey(Long orderId, String email) {
        return orderId + ":" + email.trim().toLowerCase();
    }

    /** The same words for a wrong order number, a wrong email and an order of another shop. */
    static final String TRACK_NOT_FOUND = "Order not found or email does not match.";
    static final int TRACK_MAX_WRONG = 5;
    static final long TRACK_LOCK_MINUTES = 10;
    static final long TRACK_RESEND_SECONDS = 30;

    @Override
    public void sendOrderTrackOtp(Long orderId, String email, String shopCode) {
        if (orderId == null || email == null || email.isBlank()) {
            throw new RuntimeException("Order ID and email are required");
        }

        Order order = orderRepo.findById(orderId).orElse(null);

        if (order == null
                || order.getCustomerEmail() == null
                || !order.getCustomerEmail().equalsIgnoreCase(email.trim())
                || order.getShop() == null
                || shopCode == null
                || !shopCode.equalsIgnoreCase(order.getShop().getPublicCode())) {
            throw new RuntimeException(TRACK_NOT_FOUND);
        }

        String key = buildTrackOtpKey(orderId, email);
        TrackOtpEntry previous = trackOtpStore.get(key);
        LocalDateTime now = LocalDateTime.now(zone());
        if (previous != null && previous.lockedUntil() != null && previous.lockedUntil().isAfter(now)) {
            throw new RuntimeException("Too many wrong attempts. Please try again after " + TRACK_LOCK_MINUTES + " minutes");
        }
        if (previous != null && previous.lockedUntil() == null
                && previous.expiresAt().minusMinutes(5).plusSeconds(TRACK_RESEND_SECONDS).isAfter(now)) {
            throw new RuntimeException("Please wait a few seconds before asking for a new OTP");
        }

        String otp = String.format("%06d", otpRandom.nextInt(1_000_000));
        trackOtpStore.put(key, new TrackOtpEntry(otp, now.plusMinutes(5), 0, null));

        String shopName = order.getShop() != null ? order.getShop().getShopName() : "Qshopn";
        String displayOrderNo = order.getFormattedOrderNumber();
        emailNotificationService.sendMail(
                order.getCustomerEmail(),
                shopName + " - Order Tracking OTP (#" + displayOrderNo + ")",
                "Your OTP to track Order #" + displayOrderNo + " is: " + otp + "\n\nThis OTP is valid for 5 minutes."
        );
    }

    @Override
    public Long resolveOrderId(String orderIdentifier) {
        if (orderIdentifier == null || orderIdentifier.isBlank()) {
            throw new RuntimeException("Order ID is required");
        }
        String trimmed = orderIdentifier.trim();
        if (trimmed.matches("\\d+")) {
            return Long.parseLong(trimmed);
        }
        return orderRepo.findByOrderNumber(trimmed)
                .map(Order::getId)
                .orElseGet(() -> {
                    // Fallback for legacy orders formatted as YYYY-MM-NNNNN
                    if (trimmed.matches("\\d{4}-\\d{2}-\\d+")) {
                        String tail = trimmed.substring(trimmed.lastIndexOf('-') + 1);
                        return Long.parseLong(tail);
                    }
                    throw new RuntimeException("Order not found");
                });
    }

    @Override
    public Map<String, Object> verifyOrderTrackOtp(Long orderId, String email, String otp) {
        if (orderId == null || email == null || email.isBlank() || otp == null || otp.isBlank()) {
            throw new RuntimeException("Order ID, email, and OTP are required");
        }

        String key = buildTrackOtpKey(orderId, email);
        TrackOtpEntry entry = trackOtpStore.get(key);
        LocalDateTime now = LocalDateTime.now(zone());
        if (entry == null) {
            throw new RuntimeException("OTP not requested or expired. Please request a new OTP.");
        }

        if (entry.lockedUntil() != null && entry.lockedUntil().isAfter(now)) {
            throw new RuntimeException("Too many wrong attempts. Please try again after " + TRACK_LOCK_MINUTES + " minutes");
        }

        if (now.isAfter(entry.expiresAt())) {
            trackOtpStore.remove(key);
            throw new RuntimeException("OTP expired. Please request a new OTP.");
        }

        if (!entry.otp().equals(otp.trim())) {
            int wrong = entry.wrongAttempts() + 1;
            if (wrong >= TRACK_MAX_WRONG) {
                trackOtpStore.put(key, new TrackOtpEntry(entry.otp(), entry.expiresAt(), wrong, now.plusMinutes(TRACK_LOCK_MINUTES)));
                throw new RuntimeException("Too many wrong attempts. Please try again after " + TRACK_LOCK_MINUTES + " minutes");
            }
            trackOtpStore.put(key, new TrackOtpEntry(entry.otp(), entry.expiresAt(), wrong, null));
            int left = TRACK_MAX_WRONG - wrong;
            throw new RuntimeException("Invalid OTP. " + left + (left == 1 ? " attempt" : " attempts") + " left");
        }

        // the code works once; the page then gets a token to look at (and change) this order for a while
        trackOtpStore.remove(key);
        Map<String, Object> result = new HashMap<>(getPublicOrderStatus(orderId, email.trim()));
        result.put("trackToken", orderTrackAccess.grant(orderId, email));
        return result;
    }

    /* ================= PUBLIC PRODUCTS ================= */
    @Override
    public List<ProductResponse> getPublicProducts(String code, Long categoryId) {

        Shop shop = shopRepo.findByPublicCode(code)
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        if (!shop.isActive()) {
            throw new RuntimeException("Shop is temporarily unavailable");
        }

        List<Product> products;

        if (categoryId != null) {
            products = productRepo
                    .findByShopAndCategoryIdAndActiveTrue(
                            shop, categoryId
                    );
        } else {
            products = productRepo
                    .findByShopAndActiveTrue(shop);
        }

        return products.stream()
                .map(p -> ProductResponse.from(p, shop))
                .toList();
    }



    @Override
    public Map<String, Object> getPublicOrderStatus(Long orderId, String email) {

        Order order = orderRepo.findById(orderId).orElse(null);

        if (order == null || order.getCustomerEmail() == null || email == null
                || !order.getCustomerEmail().equalsIgnoreCase(email.trim())) {
            throw new RuntimeException(TRACK_NOT_FOUND);
        }

        Map<String, Object> result = new HashMap<>();
        result.put("orderId", order.getId());
        result.put("orderNumber", order.getFormattedOrderNumber());
        result.put("status", order.getStatus());
        result.put("paymentMode", order.getPaymentMode());
        result.put("shopName", order.getShop().getShopName());
        result.put("totalAmount", order.getTotalAmount());
        result.put("createdAt", order.getCreatedAt());
        result.put("completedAt", order.getCompletedAt());
        result.put("lastUpdated", order.getReturnedAt() != null
                ? order.getReturnedAt()
                : order.getCompletedAt() != null ? order.getCompletedAt() : order.getCreatedAt());
        result.put("returnWindowDays", returnWindowDays);
        result.put("returnReason", order.getReturnReason());
        result.put("returnRequestedAt", order.getReturnRequestedAt());
        result.put("returnedAt", order.getReturnedAt());
        result.put("returnRefundStatus", order.getReturnRefundStatus() != null ? order.getReturnRefundStatus().name() : null);
        result.put("returnRefundAmount", order.getReturnRefundAmount());
        result.put("returnRefundRef", order.getReturnRefundRef());
        result.put("returnResolvedAt", order.getReturnResolvedAt());
        result.put("verificationStatus", order.getVerificationStatus() != null ? order.getVerificationStatus().name() : null);
        result.put("verificationNotes", order.getVerificationNotes());

        orderRequestRepo.findTopByOrderIdAndTypeOrderByCreatedAtDesc(order.getId(), RequestType.RETURN)
                .ifPresent(req -> {
                    result.put("returnRequestStatus", req.getStatus().name());
                    result.put("returnOwnerResponse", req.getOwnerResponse());
                });

        result.put("items", itemViews(order));
        orderRequestRepo.findTopByOrderIdAndTypeOrderByCreatedAtDesc(order.getId(), RequestType.CANCEL_REQUEST)
                .ifPresent(req -> {
                    result.put("cancelRequestStatus", req.getStatus().name());
                    result.put("cancelRequestReason", req.getMessage());
                    result.put("cancelOwnerResponse", req.getOwnerResponse());
                });
        orderRequestRepo.findTopByOrderIdAndTypeOrderByCreatedAtDesc(order.getId(), RequestType.RETURN)
                .ifPresent(req -> result.put("returnItems", returnSelectionView(order, req)));

        result.put("timeline", buildOrderTimeline(order));

        return result;
    }


    /* ================= PLACE ORDER ================= */
    @Transactional
    @Override
    public Order placeOrder(String publicCode, CreateOrderRequest request, PaymentMode paymentMode) throws IOException {

        Shop shop = shopRepo.findByPublicCode(publicCode)
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        if (!shop.isActive()) {
            throw new RuntimeException("Shop is temporarily unavailable");
        }

        // 1. Subscription checks
        Subscription sub = subscriptionGuard.validateWritable(shop);
        long monthlyOrders = orderRepo.countCurrentMonthOrders(shop.getId());
        subscriptionGuard.checkOrderLimit(sub, monthlyOrders);
//        subscriptionGuard.checkPaymentAllowed(sub, paymentMode);

        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new RuntimeException("Order must contain at least one item");
        }

        String trimmedName = request.getCustomerName() != null ? request.getCustomerName().trim() : "";
        if (trimmedName.isEmpty() || trimmedName.codePoints().noneMatch(Character::isLetter)) {
            throw new RuntimeException("Please enter a valid customer name");
        }
        String trimmedPhone = request.getCustomerPhone() != null ? request.getCustomerPhone().trim() : "";
        String phoneDigits = trimmedPhone.replaceAll("\\D", "");
        if (phoneDigits.length() == 12 && phoneDigits.startsWith("91")) {
            phoneDigits = phoneDigits.substring(2);
        } else if (phoneDigits.length() == 11 && phoneDigits.startsWith("0")) {
            phoneDigits = phoneDigits.substring(1);
        }
        // an Indian mobile number: 10 digits, the first one 6 to 9
        if (!phoneDigits.matches("^[6-9]\\d{9}$")) {
            throw new RuntimeException("Please enter a valid 10-digit mobile number");
        }
        String trimmedPincode = request.getPincode() != null ? request.getPincode().trim() : "";
        if (!trimmedPincode.isEmpty() && !trimmedPincode.matches("^[1-9]\\d{5}$")) {
            throw new RuntimeException("Please enter a valid 6-digit pincode");
        }

        boolean isPayLater = Boolean.TRUE.equals(request.getPayLater()) && paymentMode == PaymentMode.UPI;

        Order order = new Order();
        order.setCustomerName(trimmedName);
        order.setCustomerPhone(trimmedPhone);
        order.setCustomerEmail(request.getCustomerEmail() != null && !request.getCustomerEmail().isBlank()
                ? request.getCustomerEmail().trim() : null);
        order.setDeliveryAddress(request.getDeliveryAddress() != null ? request.getDeliveryAddress().trim() : null);
        order.setShop(shop);
        order.setPaymentMode(paymentMode);
        order.setPayLater(isPayLater);
        order.setStatus(OrderStatus.NEW);

        BigDecimal subTotal = BigDecimal.ZERO;
        BigDecimal orderDeliveryCharge = BigDecimal.ZERO;

        List<OrderItem> orderItems = new ArrayList<>();

        // the same product in two sizes is two lines: lines are joined by product AND variant
        record OrderLineKey(Long productId, Long variantId) {}
        Map<OrderLineKey, Integer> mergedQuantities = new java.util.LinkedHashMap<>();
        for (CreateOrderItemRequest dto : request.getItems()) {
            if (dto.getProductId() == null || dto.getQuantity() <= 0) {
                throw new RuntimeException("Invalid order item quantity");
            }
            mergedQuantities.merge(new OrderLineKey(dto.getProductId(), dto.getVariantId()), dto.getQuantity(), Integer::sum);
        }

        for (Map.Entry<OrderLineKey, Integer> entry : mergedQuantities.entrySet()) {
            Long productId = entry.getKey().productId();
            Long variantId = entry.getKey().variantId();
            int qty = entry.getValue();

            Product product = productRepo.findByIdForUpdate(productId)
                    .orElseThrow(() -> new RuntimeException("Product not found: " + productId));

            if (product.getShop() == null || !product.getShop().getId().equals(shop.getId())) {
                throw new RuntimeException("Product does not belong to this shop");
            }

            if (!product.isActive()) {
                throw new RuntimeException(product.getName() + " is not available");
            }

            if (paymentMode == PaymentMode.COD && !product.isAllowCod()) {
                throw new RuntimeException("Cash on Delivery is not available for " + product.getName());
            }
            if (paymentMode == PaymentMode.UPI && !product.isAllowUpi()) {
                throw new RuntimeException("UPI payment is not available for " + product.getName());
            }



            // a product with variants (sizes, colours...) is bought by variant, with that variant's own stock and price
            ProductVariant variant = null;
            if (product.hasVariants()) {
                if (variantId == null) {
                    throw new RuntimeException("Please choose " + optionNamesOf(product) + " for " + product.getName());
                }
                variant = product.activeVariants().stream()
                        .filter(v -> variantId.equals(v.getId()))
                        .findFirst()
                        .orElseThrow(() -> new RuntimeException("This option is no longer available for " + product.getName()));
                int variantStock = variant.getStock() == null ? 0 : variant.getStock();
                if (variantStock < qty) {
                    throw new RuntimeException("Insufficient stock for " + product.getName() + " (" + variant.getLabel() + ")");
                }
                variant.setStock(variantStock - qty);
                product.recalculateStockFromVariants();
            } else {
                if (product.getStock() < qty) {
                    throw new RuntimeException("Insufficient stock for " + product.getName());
                }
                // Deduct stock
                product.setStock(product.getStock() - qty);
            }
            productRepo.save(product);

            // ✅ Unit price
            BigDecimal unitPrice = variant != null && variant.getSellingPrice() != null
                    ? variant.getSellingPrice()
                    : product.getSellingPrice();

            if (unitPrice == null) {
                throw new RuntimeException(
                        "Selling price missing for product: " + product.getName()
                );
            }


            // ✅ Shop-wide offer
            if (Boolean.TRUE.equals(shop.getOfferActive())
                    && shop.getShopOfferPercent() != null
                    && shop.getShopOfferPercent().compareTo(BigDecimal.ZERO) > 0) {

                BigDecimal shopDiscount = moneyCalculationService.calculatePercentageAmount(
                        unitPrice, shop.getShopOfferPercent()
                );

                unitPrice = unitPrice.subtract(shopDiscount);
            }

            BigDecimal quantity = BigDecimal.valueOf(qty);

            // ✅ Product total ONLY (no delivery here)
            BigDecimal productTotal = unitPrice.multiply(quantity);
            subTotal = subTotal.add(productTotal);

            // ✅ Delivery charge logic (MAX per order)
            BigDecimal productDelivery = product.getDeliveryCharge() != null
                    ? product.getDeliveryCharge()
                    : BigDecimal.ZERO;

            orderDeliveryCharge = orderDeliveryCharge.max(productDelivery);

            // Save order item
            OrderItem item = new OrderItem();
            item.setUnitPrice(unitPrice);
            item.setProduct(product);
            if (variant != null) {
                item.setVariantId(variant.getId());
                item.setVariantLabel(variant.getLabel());
            }
            item.setQuantity(qty);
            item.setTotalPrice(productTotal); // product-only total
            item.setOrder(order);

            orderItems.add(item);

        }

        BigDecimal orderDiscount = BigDecimal.ZERO;
        BigDecimal giftCardAmount = BigDecimal.ZERO;
        Long couponHistoryId = null;
        Long giftCardHistoryId = null;

// Free delivery above ₹500
        if (subTotal.compareTo(BigDecimal.valueOf(500)) >= 0) {
            orderDeliveryCharge = BigDecimal.ZERO;
        }

        if (request.getCouponCode() != null && !request.getCouponCode().isBlank()) {
            PromoCodeService.PromoRedemptionResult couponRes = promoCodeService.redeemForShopOrder(
                    shop,
                    request.getCouponCode(),
                    PromoKind.COUPON,
                    subTotal,
                    request.getCustomerEmail()
            );
            orderDiscount = couponRes.appliedAmount();
            order.setCouponCode(couponRes.promoCode().getCode());
            couponHistoryId = couponRes.historyId();
        }

        BigDecimal payableAfterCoupon = subTotal
                .add(orderDeliveryCharge)
                .subtract(orderDiscount)
                .max(BigDecimal.ZERO);

        if (request.getGiftCardCode() != null && !request.getGiftCardCode().isBlank()) {
            PromoCodeService.PromoRedemptionResult giftRes = promoCodeService.redeemForShopOrder(
                    shop,
                    request.getGiftCardCode(),
                    PromoKind.GIFT_CARD,
                    payableAfterCoupon,
                    request.getCustomerEmail()
            );
            giftCardAmount = giftRes.appliedAmount();
            order.setGiftCardCode(giftRes.promoCode().getCode());
            giftCardHistoryId = giftRes.historyId();
        }

        BigDecimal finalTotal = payableAfterCoupon.subtract(giftCardAmount).max(BigDecimal.ZERO);

        // Set totals in order
        order.setSubTotal(subTotal);
        order.setOrderDiscount(orderDiscount);
        order.setGiftCardAmount(giftCardAmount);
        order.setDeliveryCharge(orderDeliveryCharge);
        order.setTotalAmount(finalTotal);
        order.setItems(orderItems);

        LocalDateTime now = LocalDateTime.now(zone());
        String prefix = String.format("%04d-%02d-", now.getYear(), now.getMonthValue());
        java.util.concurrent.locks.ReentrantLock prefixLock =
                ORDER_NUMBER_LOCKS.computeIfAbsent(prefix, k -> new java.util.concurrent.locks.ReentrantLock());
        prefixLock.lock();
        Order savedOrder;
        try {
            long nextSeq = orderRepo.findTopByOrderNumberStartingWithOrderByIdDesc(prefix)
                    .map(last -> {
                        String num = last.getOrderNumber();
                        try {
                            return Long.parseLong(num.substring(prefix.length())) + 1;
                        } catch (Exception e) {
                            return orderRepo.countByOrderNumberStartingWith(prefix);
                        }
                    })
                    .orElse(0L);
            order.setOrderNumber(String.format("%s%05d", prefix, nextSeq));
            if (Boolean.TRUE.equals(order.getPayLater())) {
                order.setPaymentReminderDueAt(now.plusHours(3));
                order.setPaymentReminderAttempts(0);
            }

            savedOrder = orderRepo.save(order);
        } finally {
            prefixLock.unlock();
        }

        if (couponHistoryId != null) {
            promoCodeService.attachOrderToHistory(couponHistoryId, savedOrder.getId(), savedOrder.getFormattedOrderNumber());
        }
        if (giftCardHistoryId != null) {
            promoCodeService.attachOrderToHistory(giftCardHistoryId, savedOrder.getId(), savedOrder.getFormattedOrderNumber());
        }

        recordTimeline(
                savedOrder,
                "ORDER_PLACED",
                "Order Placed",
                "Order #" + savedOrder.getFormattedOrderNumber() + " placed via " + paymentMode,
                "Customer"
        );

        if (savedOrder.getCouponCode() != null && savedOrder.getOrderDiscount() != null
                && savedOrder.getOrderDiscount().compareTo(BigDecimal.ZERO) > 0) {
            recordTimeline(
                    savedOrder,
                    "COUPON_APPLIED",
                    "Coupon Applied",
                    "Coupon " + savedOrder.getCouponCode() + " applied (-₹" + savedOrder.getOrderDiscount() + ")",
                    "Customer"
            );
        }

        if (savedOrder.getGiftCardCode() != null && savedOrder.getGiftCardAmount() != null
                && savedOrder.getGiftCardAmount().compareTo(BigDecimal.ZERO) > 0) {
            recordTimeline(
                    savedOrder,
                    "GIFT_CARD_APPLIED",
                    "Gift Card Applied",
                    "Gift card " + savedOrder.getGiftCardCode() + " applied (-₹" + savedOrder.getGiftCardAmount() + ")",
                    "Customer"
            );
        }

        if (Boolean.TRUE.equals(savedOrder.getPayLater())) {
            notificationService.createNotificationIdempotent(
                    shop,
                    "New Pay Later Order (Payment Pending)",
                    "Order #" + savedOrder.getFormattedOrderNumber() + " | Amount: ₹" + savedOrder.getTotalAmount() + " | Payment Pending",
                    savedOrder.getFormattedOrderNumber()
            );
            sendPayLaterConfirmationEmail(savedOrder);
        } else {
            notificationService.createNotificationIdempotent(
                    shop,
                    "New Order Received",
                    "Order #" + savedOrder.getFormattedOrderNumber() + " | Amount: ₹" + savedOrder.getTotalAmount(),
                    savedOrder.getFormattedOrderNumber()
            );
        }

        notifyOwnerNewOrder(savedOrder);

        return savedOrder;
    }

    /* ================= UPI LINK ================= */
    @Override
    public String generateUpiLink(Long orderId) {
        Order order = orderRepo.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));

        if (order.getStatus() == OrderStatus.PAID) {
            throw new IllegalStateException("Payment already submitted for this order");
        }
        if (order.getStatus() != OrderStatus.NEW) {
            throw new IllegalStateException("UPI payment is not available for order in status: " + order.getStatus());
        }
        if (order.getPaymentMode() != PaymentMode.UPI) {
            throw new IllegalStateException("Order is not configured for UPI payment");
        }
        if (order.getShop() == null || order.getShop().getUpiId() == null || order.getShop().getUpiId().isBlank()) {
            throw new IllegalStateException("Shop UPI ID is not configured");
        }

        String formattedAmount = order.getTotalAmount() != null
                ? order.getTotalAmount().setScale(2, RoundingMode.HALF_UP).toPlainString()
                : "0.00";
        String rawShopName = order.getShop().getShopName() != null ? order.getShop().getShopName().trim() : "Shop";
        String encodedShopName = java.net.URLEncoder.encode(rawShopName, java.nio.charset.StandardCharsets.UTF_8)
                .replace("+", "%20");
        String orderRef = order.getFormattedOrderNumber() != null
                ? order.getFormattedOrderNumber()
                : String.valueOf(order.getId());

        return "upi://pay?pa=" + order.getShop().getUpiId().trim() +
                "&pn=" + encodedShopName +
                "&am=" + formattedAmount +
                "&cu=INR&tn=ORDER_" + orderRef;
    }

    /* ================= CONFIRM PAYMENT ================= */
    @Override
    @Transactional
    public void confirmPayment(Long orderId, MultipartFile screenshot) throws IOException {

        if (screenshot == null || screenshot.isEmpty()) {
            throw new IllegalArgumentException("Payment screenshot is required");
        }

        Order order = orderRepo.findByIdForUpdate(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));

        if (order.getStatus() == OrderStatus.PAID) {
            throw new RuntimeException("Payment already confirmed");
        }
        if (order.getStatus() != OrderStatus.NEW) {
            throw new RuntimeException("Order cannot accept payment in status: " + order.getStatus());
        }

        PaymentImageValidator.ValidationResult validation = paymentImageValidator.validate(
                screenshot,
                order.getShop() != null ? order.getShop().getUpiId() : null,
                order.getShop() != null ? order.getShop().getShopName() : null,
                order.getTotalAmount()
        );

        if (!validation.isValid()) {
            recordOrderProofAudit(order, VerificationStatus.REJECTED, validation.getSha256Hash(), 0, validation.getErrorMessage());
            throw new IllegalArgumentException(validation.getErrorMessage());
        }

        if (validation.getSha256Hash() != null
                && orderRepo.existsByPaymentScreenshotHashAndIdNot(validation.getSha256Hash(), orderId)) {
            String dupReason = "Duplicate payment screenshot already used on another order";
            recordOrderProofAudit(order, VerificationStatus.REJECTED, validation.getSha256Hash(), 0, dupReason);
            throw new IllegalArgumentException(dupReason);
        }

        // 1️⃣ Store file and get URL
        String screenshotUrl = fileStorage
                .storePaymentScreenshot(screenshot, orderId);

        // 2️⃣ Update order
        order.setPaymentMode(PaymentMode.UPI);
        order.setPaymentScreenshot(screenshotUrl);
        order.setPaymentScreenshotHash(validation.getSha256Hash());
        order.setVerificationStatus(validation.getStatus());
        order.setVerificationScore(validation.getScore());
        order.setVerificationNotes(validation.getNotes());
        order.setStatus(OrderStatus.PAID);
        order.setPaymentReminderDueAt(null);

        orderRepo.save(order);

        recordTimeline(
                order,
                "UPI_PAID",
                "UPI Payment Submitted",
                "Customer uploaded payment screenshot",
                "Customer"
        );

        recordOrderProofAudit(
                order,
                validation.getStatus(),
                validation.getSha256Hash(),
                validation.getScore(),
                validation.getNotes()
        );

        // 3️⃣ Notifications (idempotent, shop-scoped)
        notificationService.createNotificationIdempotent(
                order.getShop(),
                "UPI Payment Completed",
                "Customer submitted UPI payment for Order #" + order.getFormattedOrderNumber() + " | Amount: ₹" + order.getTotalAmount(),
                order.getFormattedOrderNumber()
        );

        if (order.getShop() != null && order.getShop().getOwnerEmail() != null && !order.getShop().getOwnerEmail().isBlank()) {
            try {
                emailNotificationService.sendMail(
                        order.getShop().getOwnerEmail(),
                        "UPI Payment Completed - Order #" + order.getFormattedOrderNumber(),
                        "Customer submitted UPI payment for Order #" + order.getFormattedOrderNumber()
                                + " | Amount: ₹" + order.getTotalAmount()
                );
            } catch (Exception ex) {
                log.error("Failed to send owner UPI payment email for order={}: {}", order.getId(), ex.getMessage());
            }
        }

        if (order.getCustomerEmail() != null && !order.getCustomerEmail().isBlank()) {
            try {
                String txRef = "ORDER_" + order.getId()
                        + (order.getPaymentScreenshotHash() != null && order.getPaymentScreenshotHash().length() >= 8
                        ? "-" + order.getPaymentScreenshotHash().substring(0, 8).toUpperCase()
                        : "");
                emailNotificationService.sendMail(
                        order.getCustomerEmail(),
                        "Payment Successful - Order #" + order.getFormattedOrderNumber(),
                        "Your UPI payment proof has been received for Order #" + order.getFormattedOrderNumber()
                                + ".\nTransaction Reference: " + txRef
                                + "\nPaid Amount: ₹" + order.getTotalAmount()
                                + "\n\nTrack your order: " + buildTrackOrderUrl(order)
                );
            } catch (Exception ex) {
                log.error("Failed to send customer payment email for order={}: {}", order.getId(), ex.getMessage());
            }
        }

    }

    public PaymentVerificationResponse getPaymentVerificationDetails(
            Long orderId,
            String ownerEmail
    ) {
        Order order = getOwnerOrder(orderId, ownerEmail);

        if (order.getPaymentMode() == PaymentMode.COD) {
            throw new RuntimeException("COD orders do not need payment verification");
        }

        if (order.getPaymentScreenshot() == null) {
            throw new RuntimeException("Payment screenshot not uploaded yet");
        }

        return new PaymentVerificationResponse(
                order.getId(),
                order.getPaymentMode().name(),
                order.getPaymentScreenshot(), // URL only
                order.getStatus(),
                order.getTotalAmount(),
                order.getVerificationStatus(),
                order.getVerificationScore(),
                order.getVerificationNotes()
        );
    }

    @Override
    @Transactional
    public OwnerOrderDetailsResponse getOwnerOrderDetails(Long orderId, String ownerEmail) {

        Shop shop = shopAuthorizationService.requireOwnedShop(ownerEmail);

        Order order = orderRepo.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));

        if (!order.getShop().getId().equals(shop.getId())) {
            throw new RuntimeException("Unauthorized access");
        }

        List<OrderItemResponse> items = order.getItems().stream().map(i -> { OrderItemResponse r = new OrderItemResponse(
                i.getProduct().getId(),
                i.getProductName(),
                i.getUnitPrice(),
                i.getQuantity(),
                i.getTotalPrice()
        ); r.setItemId(i.getId()); return r; }).toList();

        OwnerOrderDetailsResponse response = new OwnerOrderDetailsResponse(
                order.getId(),
                order.getCustomerName(),
                order.getCustomerPhone(),
                order.getCustomerEmail(),
                order.getDeliveryAddress(),
                order.getPaymentMode(),
                order.getStatus(),
                order.getSubTotal(),
                order.getOrderDiscount(),
                order.getDeliveryCharge(),
                order.getTotalAmount(),
                order.getPaymentScreenshot(),
                order.getCancelledBy() != null ? String.valueOf(order.getCancelledBy()) : null,
                order.getCancelReason(),
                order.getCreatedAt(),
                items
        );
        response.setOrderNumber(order.getFormattedOrderNumber());
        response.setCouponCode(order.getCouponCode());
        response.setGiftCardCode(order.getGiftCardCode());
        response.setGiftCardAmount(order.getGiftCardAmount());
        response.setCompletedAt(order.getCompletedAt());
        response.setReturnReason(order.getReturnReason());
        response.setReturnRequestedAt(order.getReturnRequestedAt());
        response.setReturnedAt(order.getReturnedAt());
        response.setReturnRefundStatus(order.getReturnRefundStatus() != null ? order.getReturnRefundStatus().name() : null);
        response.setReturnRefundAmount(order.getReturnRefundAmount());
        response.setReturnRefundRef(order.getReturnRefundRef());
        response.setReturnResolvedAt(order.getReturnResolvedAt());
        orderRequestRepo.findTopByOrderIdAndTypeOrderByCreatedAtDesc(order.getId(), RequestType.RETURN)
                .ifPresent(req -> {
                    response.setReturnRequestStatus(req.getStatus().name());
                    response.setReturnOwnerResponse(req.getOwnerResponse());
                });
        orderRequestRepo.findTopByOrderIdAndTypeOrderByCreatedAtDesc(orderId, RequestType.CANCEL_REQUEST)
                .ifPresent(req -> {
                    response.setCancelRequestStatus(req.getStatus().name());
                    response.setCancelRequestMessage(req.getMessage());
                    response.setCancelOwnerResponse(req.getOwnerResponse());
                });
        orderRequestRepo.findTopByOrderIdAndTypeOrderByCreatedAtDesc(orderId, RequestType.RETURN)
                .ifPresent(req -> response.setReturnItems(returnSelectionView(order, req)));

        response.setTimeline(buildOrderTimeline(order));
        return response;

    }


    private Order getOwnerOrder(Long orderId, String ownerEmail) {

        Shop shop = shopAuthorizationService.requireOwnedShop(ownerEmail);

        Order order = orderRepo.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));

        if (!order.getShop().getId().equals(shop.getId())) {
            throw new RuntimeException("Unauthorized access");
        }

        return order;
    }


    @Transactional
    @Override
    public void verifyPaymentByOwner(Long orderId) throws IOException {
        Order order = orderRepo.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));

        if (order.getStatus() != OrderStatus.PAID) {
            throw new RuntimeException("Payment not received yet");
        }

        if (order.getCustomerEmail() == null || order.getCustomerEmail().isBlank()) {
            throw new RuntimeException("Customer email is required");
        }


        order.setStatus(OrderStatus.CONFIRMED);
        if (order.getVerificationStatus() == null || order.getVerificationStatus() == VerificationStatus.PENDING_REVIEW) {
            order.setVerificationStatus(VerificationStatus.MANUALLY_APPROVED);
        }
        orderRepo.save(order);

        recordTimeline(
                order,
                "PAYMENT_VERIFIED",
                "Payment Verified & Confirmed",
                "Shop owner verified payment and confirmed the order",
                "Shop Owner"
        );

        paymentProofAuditRepo.findTopByOrderIdOrderByCreatedAtDesc(order.getId())
                .ifPresent(audit -> {
                    if (audit.getStatus() == VerificationStatus.PENDING_REVIEW) {
                        audit.setStatus(VerificationStatus.MANUALLY_APPROVED);
                        audit.setNotes((audit.getNotes() != null ? audit.getNotes() + " • " : "") + "Approved by shop owner");
                        paymentProofAuditRepo.save(audit);
                    }
                });

        // Generate bill structure
        String bill = generateBill(order);

        // Send email to customer
//        emailService.sendOrderInfoMail(
//                order.getCustomerEmail(),
//                "Order Confirmed - #" + order.getFormattedOrderNumber(),
//                "Order Confirmed",
//                order.getCustomerName(),
//                order,
//                "Your order has been successfully confirmed.",
//                null
//        );

        //smtp email service
        emailNotificationService.sendMail(
                order.getCustomerEmail(),
                "Order Confirmed - #" + order.getFormattedOrderNumber(),
                "Your payment has been verified for Order #" + order.getFormattedOrderNumber() + ". Thank you for your order!"
        );

    }

    private String generateBill(Order order) {
        StringBuilder sb = new StringBuilder();
        sb.append("Order ID: ").append(order.getId()).append("\n");
        sb.append("Shop: ").append(order.getShop().getShopName()).append("\n");
        sb.append("Customer: ").append(order.getCustomerName()).append("\n");
        sb.append("Delivery Address: ").append(order.getDeliveryAddress()).append("\n\n");

        sb.append("Items:\n");
        for (OrderItem item : order.getItems()) {
            sb.append("- ").append(item.getProductName()).append("\n");
            sb.append("  Unit Price: ₹").append(item.getUnitPrice()).append("\n");
            sb.append("  Quantity: ").append(item.getQuantity()).append("\n");
            sb.append("  Item Total: ₹").append(item.getTotalPrice()).append("\n\n");
        }

// Order-level summary
        sb.append("Subtotal: ₹").append(order.getSubTotal()).append("\n");

        if (order.getDeliveryCharge().compareTo(BigDecimal.ZERO) > 0) {
            sb.append("Delivery: ₹").append(order.getDeliveryCharge()).append("\n");
        } else {
            sb.append("Delivery: FREE\n");
        }

        if (order.getOrderDiscount().compareTo(BigDecimal.ZERO) > 0) {
            sb.append("Discount: -₹").append(order.getOrderDiscount()).append("\n");
        }
        sb.append("Payment Mode: ").append(order.getPaymentMode());
        sb.append("TOTAL: ₹").append(order.getTotalAmount());


        return sb.toString();
    }


    /* ================= COMPLETE ORDER ================= */
    @Transactional
    @Override
    public void markOutForDelivery(Long orderId) throws IOException {

        Order order = orderRepo.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));

        // COD orders can be sent if order is NEW or CONFIRMED
        if (order.getPaymentMode() == PaymentMode.COD) {
            if (order.getStatus() != OrderStatus.NEW && order.getStatus() != OrderStatus.CONFIRMED) {
                throw new RuntimeException("Only new or confirmed COD orders can be sent for delivery");
            }
        } else {
            // Prepaid orders must be CONFIRMED (payment verified)
            if (order.getStatus() != OrderStatus.CONFIRMED) {
                throw new RuntimeException("Only confirmed prepaid orders can be sent for delivery");
            }
        }

        order.setStatus(OrderStatus.OUT_FOR_DELIVERY);
        orderRepo.save(order);

        recordTimeline(
                order,
                "OUT_FOR_DELIVERY",
                "Out for Delivery",
                "Order dispatched for delivery",
                "Shop Owner"
        );

        // Notify customer
//        emailService.sendOrderInfoMail(
//                order.getCustomerEmail(),
//                "Out for Delivery - Order #" + order.getFormattedOrderNumber(),
//                "Out for Delivery ",
//                order.getCustomerName(),
//                order,
//                "Your order is on the way and will reach you soon.",
//                null
//        );
//
        //smtp email service
        emailNotificationService.sendMail(
                order.getCustomerEmail(),
                "Out for Delivery - Order #" + order.getFormattedOrderNumber(),
                "Your order is on the way and will reach you soon."
        );

    }

    public void completeOrder(Long orderId) throws IOException {

        Order order = orderRepo.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));

        if (order.getStatus() != OrderStatus.OUT_FOR_DELIVERY) {
            throw new RuntimeException("Order must be Out for Delivery before completing");
        }

        order.setStatus(OrderStatus.COMPLETED);
        if (order.getCompletedAt() == null) {
            order.setCompletedAt(LocalDateTime.now(zone()));
        }
        orderRepo.save(order);

        recordTimeline(
                order,
                "COMPLETED",
                "Order Completed",
                "Order delivered and marked completed",
                "Shop Owner"
        );

        // Notify customer
//        emailService.sendOrderInfoMail(
//                order.getCustomerEmail(),
//                "Order Completed - #" + order.getFormattedOrderNumber(),
//                "Order Completed ",
//                order.getCustomerName(),
//                order,
//                "Your order has been successfully completed.",
//                "Thank you for shopping with us!"
//        );

        //smtp email service
        emailNotificationService.sendMail(
                order.getCustomerEmail(),
                "Order Completed - #" + order.getFormattedOrderNumber(),
                "Your order has been completed. Thank you for shopping with us!"
        );

    }

    /* ================= ORDER CANCEL ================= */
    @Transactional
    @Override
    public void cancelOrderByOwner(Long orderId, String reason) throws IOException {

        // 🔐 Get logged-in owner
        String ownerEmail = SecurityContextHolder
                .getContext()
                .getAuthentication()
                .getName();

        // Fetch shop of owner
        Shop shop = shopAuthorizationService.requireOwnedShop(ownerEmail);

        // Fetch order only if it belongs to this shop
        Order order = orderRepo.findByIdAndShop(orderId, shop)
                .orElseThrow(() -> new RuntimeException("Order not found for your shop"));

        // Cannot cancel completed order
        if (order.getStatus() == OrderStatus.COMPLETED) {
            throw new RuntimeException("Completed orders cannot be cancelled");
        }

        // Already cancelled
        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new RuntimeException("Order already cancelled");
        }

        // Returned or refunded orders already got their stock back; cancelling again would add it twice
        if (order.getStatus() == OrderStatus.RETURNED || order.getStatus() == OrderStatus.REFUNDED) {
            throw new RuntimeException("This order is already " + order.getStatus().name().toLowerCase() + " and cannot be cancelled");
        }

        reason = (reason == null || reason.isBlank()) ? "No reason given" : reason.trim();
        if (reason.length() > 300) {
            throw new IllegalArgumentException("Reason must be 300 characters or less");
        }

        // Restore stock
        stockManagementService.restoreOrderStock(order);

        order.setStatus(OrderStatus.CANCELLED);
        order.setCancelledBy(CancelledBy.OWNER);
        order.setCancelReason(reason);

        orderRepo.save(order);
        promoCodeService.reverseShopOrderPromos(order.getShop(), order.getId(), order.getOrderNumber(), order.getShop().getOwnerEmail());

        recordTimeline(
                order,
                "CANCELLED",
                "Order Cancelled",
                reason,
                "Shop Owner"
        );

        // Notify customer
//        emailService.sendOrderInfoMail(
//                order.getCustomerEmail(),
//                "Order Cancelled - #" + order.getFormattedOrderNumber(),
//                "Order Cancelled",
//                order.getCustomerName(),
//                order,
//                "Your order was cancelled by the shop owner.",
//                "Reason: " + reason
//        );
        //smtp email service
        emailNotificationService.sendMail(
                order.getCustomerEmail(),
                "Order Cancelled - #" + order.getFormattedOrderNumber(),
                "Your order was cancelled by the shop owner. Reason: " + reason
        );


        // Notify owner
//        emailService.sendOrderInfoMail(
//                order.getShop().getOwnerEmail(),
//                "Order Cancelled by Customer - #" + order.getFormattedOrderNumber(),
//                "Order Cancelled",
//                order.getShop().getShopName(),
//                order,
//                "The customer has cancelled the order.",
//                "Reason: " + reason
//        );
        //smtp email service
        emailNotificationService.sendMail(
                order.getShop().getOwnerEmail(),
                "Order Cancelled - #" + order.getFormattedOrderNumber(),
                "You cancelled this order. Reason: " + reason
        );

    }


    /* ================= CUSTOMER CANCELS AT ONCE (UPI payment page: nothing was paid yet) ================= */
    @Transactional
    @Override
    public void cancelOrderByCustomer(
            Long orderId,
            String email,
            String reason
    ) throws IOException {

        Order order = orderRepo.findByIdForUpdate(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));

        // Email mismatch → BLOCK (only when order has a saved email)
        if (order.getCustomerEmail() != null && !order.getCustomerEmail().isBlank()) {
            String candidate = email != null ? email.trim() : "";
            if (!order.getCustomerEmail().equalsIgnoreCase(candidate)) {
                throw new RuntimeException("Email does not match order details");
            }
        }

        // Already cancelled
        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new RuntimeException("Order already cancelled");
        }

        // Too late to cancel
        if (order.getStatus() == OrderStatus.COMPLETED) {
            throw new RuntimeException("Order cannot be cancelled now. Order is Completed now");
        }

        if (order.getStatus() == OrderStatus.PAID) {
            throw new RuntimeException("Order is under verification. Please raise a refund request.");
        }

        if (order.getStatus() != OrderStatus.NEW) {
            throw new RuntimeException("Order cannot be cancelled in status: " + order.getStatus());
        }


        // Restore stock
        stockManagementService.restoreOrderStock(order);

        order.setStatus(OrderStatus.CANCELLED);
        order.setCancelledBy(CancelledBy.CUSTOMER);
        order.setCancelReason(reason);
        order.setPaymentReminderDueAt(null);

        orderRepo.save(order);
        promoCodeService.reverseShopOrderPromos(order.getShop(), order.getId(), order.getOrderNumber(), order.getCustomerEmail());

        notificationService.createNotificationIdempotent(
                order.getShop(),
                "Order Cancelled",
                "Order #" + order.getFormattedOrderNumber() + " was cancelled by customer. Reason: " + reason,
                order.getFormattedOrderNumber()
        );

        recordTimeline(
                order,
                "CANCELLED",
                "Order Cancelled",
                reason,
                "Customer"
        );

        // OWNER EMAIL
//        emailService.sendOrderInfoMail(
//                order.getShop().getOwnerEmail(),
//                "Order Cancelled by Customer - #" + order.getFormattedOrderNumber(),
//                "Order Cancelled",
//                order.getShop().getShopName(),
//                order,
//                "The customer has cancelled the order.",
//                "Reason: " + reason
//        );
        //smtp email service
        emailNotificationService.sendMail(
                order.getShop().getOwnerEmail(),
                "Order Cancelled by Customer - #" + order.getFormattedOrderNumber(),
                "Customer cancelled the order. Reason: " + reason
        );



        // CUSTOMER EMAIL

//        emailService.sendOrderInfoMail(
//                order.getCustomerEmail(),
//                "Order Cancelled by Customer - #" + order.getFormattedOrderNumber(),
//                "Order Cancelled",
//                order.getShop().getShopName(),
//                order,
//                "Order Cancelled Successfully",
//                null
//        );
        //smtp email service
        emailNotificationService.sendMail(
                order.getCustomerEmail(),
                "Order Cancelled Successfully - #" + order.getFormattedOrderNumber(),
                "Your order has been cancelled successfully."
        );
    }

    /* ================= CUSTOMER CANCELLATION REQUEST (the owner decides) ================= */
    @Transactional
    @Override
    public void requestCancellationByCustomer(Long orderId, String email, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Please enter a reason for cancelling");
        }
        reason = reason.trim();
        if (reason.length() > 300) {
            throw new IllegalArgumentException("Reason must be 300 characters or less");
        }

        Order order = orderRepo.findByIdForUpdate(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));

        if (order.getCustomerEmail() == null || !order.getCustomerEmail().equalsIgnoreCase(email)) {
            throw new RuntimeException("Email does not match order details");
        }

        OrderStatus status = order.getStatus();
        if (status == OrderStatus.CANCELLED) {
            throw new RuntimeException("Order already cancelled");
        }
        if (status == OrderStatus.COMPLETED) {
            throw new RuntimeException("Order cannot be cancelled now. Order is Completed now");
        }
        if (status == OrderStatus.OUT_FOR_DELIVERY) {
            throw new RuntimeException("Order is out for delivery and cannot be cancelled now. Please contact the shop.");
        }
        if (status == OrderStatus.RETURNED || status == OrderStatus.REFUNDED) {
            throw new RuntimeException("Order is already " + status.name().toLowerCase() + " and cannot be cancelled");
        }

        if (orderRequestRepo.existsByOrderIdAndTypeAndStatusIn(orderId, RequestType.CANCEL_REQUEST, List.of(RequestStatus.PENDING))) {
            throw new RuntimeException("A cancellation request has already been sent for this order");
        }

        OrderRequest req = new OrderRequest();
        req.setOrder(order);
        req.setCustomerEmail(order.getCustomerEmail());
        req.setType(RequestType.CANCEL_REQUEST);
        req.setMessage(reason);
        req.setStatus(RequestStatus.PENDING);
        orderRequestRepo.save(req);

        recordTimeline(order, "CANCEL_REQUESTED", "Cancellation Requested", reason, "Customer");

        if (order.getShop() != null) {
            notificationService.createNotification(
                    order.getShop(),
                    "Cancellation Requested",
                    "Customer asked to cancel Order #" + order.getFormattedOrderNumber() + ": " + reason
            );
            if (order.getShop().getOwnerEmail() != null) {
                emailNotificationService.sendMail(
                        order.getShop().getOwnerEmail(),
                        "Cancellation Request - Order #" + order.getFormattedOrderNumber(),
                        "A customer asked to cancel Order #" + order.getFormattedOrderNumber()
                                + " (Amount: \u20B9" + order.getTotalAmount() + ").\nReason: " + reason
                                + "\nPlease approve or reject the request in your Orders page."
                );
            }
        }
    }

    private OrderRequest pendingCancellation(Long orderId) {
        return orderRequestRepo.findTopByOrderIdAndTypeOrderByCreatedAtDesc(orderId, RequestType.CANCEL_REQUEST)
                .filter(r -> r.getStatus() == RequestStatus.PENDING)
                .orElseThrow(() -> new RuntimeException("There is no pending cancellation request for this order"));
    }

    private static String cleanNote(String text, String fallback) {
        String v = text == null ? "" : text.trim();
        if (v.isEmpty()) {
            return fallback;
        }
        if (v.length() > 300) {
            throw new IllegalArgumentException("Message must be 300 characters or less");
        }
        return v;
    }

    @Transactional
    @Override
    public void approveCancellationByOwner(Long orderId, String responseMessage) {
        Order order = orderRepo.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));
        OrderRequest req = pendingCancellation(orderId);
        String note = cleanNote(responseMessage, "Cancellation approved");

        OrderStatus status = order.getStatus();
        if (status != OrderStatus.NEW && status != OrderStatus.PAID && status != OrderStatus.CONFIRMED) {
            throw new RuntimeException("This order is already " + status.name().toLowerCase().replace('_', ' ')
                    + " and can no longer be cancelled");
        }

        // money was paid by UPI: the owner still has to pay it back
        boolean refundDue = order.getPaymentMode() == PaymentMode.UPI && status != OrderStatus.NEW;

        stockManagementService.restoreOrderStock(order);
        order.setStatus(OrderStatus.CANCELLED);
        order.setCancelledBy(CancelledBy.CUSTOMER);
        order.setCancelReason(req.getMessage());
        if (refundDue) {
            order.setReturnRefundAmount(order.getTotalAmount());
            order.setReturnRefundStatus(ReturnRefundStatus.PENDING_REFUND);
        }
        orderRepo.save(order);
        promoCodeService.reverseShopOrderPromos(order.getShop(), order.getId(), order.getOrderNumber(), order.getCustomerEmail());


        req.setStatus(RequestStatus.APPROVED);
        req.setOwnerResponse(note);
        orderRequestRepo.save(req);

        recordTimeline(order, "CANCELLED", "Order Cancelled", req.getMessage(), "Customer (approved by shop)");

        if (order.getCustomerEmail() != null && !order.getCustomerEmail().isBlank()) {
            emailNotificationService.sendMail(
                    order.getCustomerEmail(),
                    "Cancellation Approved - Order #" + order.getFormattedOrderNumber(),
                    "Your request to cancel Order #" + order.getFormattedOrderNumber() + " was approved.\n" + note
                            + (refundDue ? "\nThe shop will pay back \u20B9" + order.getTotalAmount() + " you paid." : "")
            );
        }
    }

    @Transactional
    @Override
    public void rejectCancellationByOwner(Long orderId, String responseMessage) {
        Order order = orderRepo.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));
        OrderRequest req = pendingCancellation(orderId);
        String note = cleanNote(responseMessage, "Cancellation request rejected by the shop owner");

        req.setStatus(RequestStatus.REJECTED);
        req.setOwnerResponse(note);
        orderRequestRepo.save(req);

        recordTimeline(order, "CANCEL_REJECTED", "Cancellation Request Rejected", note, "Shop Owner");

        if (order.getCustomerEmail() != null && !order.getCustomerEmail().isBlank()) {
            emailNotificationService.sendMail(
                    order.getCustomerEmail(),
                    "Cancellation Request Update - Order #" + order.getFormattedOrderNumber(),
                    "Your request to cancel Order #" + order.getFormattedOrderNumber() + " was not approved.\nReason: " + note
            );
        }
    }

    /* ================= RETURN SELECTION (part returns) ================= */
    /** @return null when the whole order is returned, else "itemId:qty,itemId:qty" */
    private String encodeReturnSelection(Order order, List<ReturnItemSelection> items) {
        if (items == null || items.isEmpty()) {
            return null;
        }
        Map<Long, Integer> chosen = new LinkedHashMap<>();
        for (ReturnItemSelection s : items) {
            if (s == null || s.getItemId() == null) {
                throw new IllegalArgumentException("Please choose the items to return");
            }
            if (chosen.containsKey(s.getItemId())) {
                throw new IllegalArgumentException("An item is chosen twice");
            }
            OrderItem line = order.getItems().stream()
                    .filter(i -> s.getItemId().equals(i.getId()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("That item is not in this order"));
            int qty = s.getQuantity() == null ? 0 : s.getQuantity();
            if (qty < 1 || qty > line.getQuantity()) {
                throw new IllegalArgumentException("Quantity for " + line.getProductName() + " must be between 1 and " + line.getQuantity());
            }
            chosen.put(line.getId(), qty);
        }
        boolean everything = order.getItems().stream()
                .allMatch(i -> Integer.valueOf(chosen.getOrDefault(i.getId(), 0)).equals(i.getQuantity()));
        if (everything) {
            return null;
        }
        return chosen.entrySet().stream().map(en -> en.getKey() + ":" + en.getValue()).collect(Collectors.joining(","));
    }

    private static Map<Long, Integer> decodeReturnSelection(String raw) {
        Map<Long, Integer> out = new LinkedHashMap<>();
        if (raw == null || raw.isBlank()) {
            return out;
        }
        for (String part : raw.split(",")) {
            String[] kv = part.split(":");
            if (kv.length == 2) {
                try {
                    out.put(Long.valueOf(kv[0].trim()), Integer.valueOf(kv[1].trim()));
                } catch (NumberFormatException ignored) {
                    // a damaged value is skipped
                }
            }
        }
        return out;
    }

    /** The items and quantities of this return: everything when no selection was made. */
    private Map<OrderItem, Integer> returnLines(Order order, OrderRequest request) {
        Map<OrderItem, Integer> lines = new LinkedHashMap<>();
        Map<Long, Integer> chosen = decodeReturnSelection(request == null ? null : request.getReturnItems());
        if (order.getItems() == null) {
            return lines;
        }
        for (OrderItem item : order.getItems()) {
            if (chosen.isEmpty()) {
                lines.put(item, item.getQuantity());
            } else if (chosen.containsKey(item.getId())) {
                lines.put(item, Math.min(chosen.get(item.getId()), item.getQuantity()));
            }
        }
        return lines;
    }

    private List<ReturnItemSelection> returnSelectionView(Order order, OrderRequest request) {
        return returnLines(order, request).entrySet().stream()
                .map(en -> new ReturnItemSelection(en.getKey().getId(), en.getValue()))
                .collect(Collectors.toList());
    }

    /** "a Colour and Size" style text for the message asking the customer to pick a variant. */
    private static String optionNamesOf(Product product) {
        String first = product.getOption1Name() == null || product.getOption1Name().isBlank() ? "an option" : product.getOption1Name();
        String second = product.getOption2Name();
        return second == null || second.isBlank() ? first : first + " and " + second;
    }

    private List<Map<String, Object>> itemViews(Order order) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (order.getItems() != null) {
            for (OrderItem i : order.getItems()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("itemId", i.getId());
                m.put("productName", i.getProductName());
                m.put("variantLabel", i.getVariantLabel());
                m.put("unitPrice", i.getUnitPrice());
                m.put("quantity", i.getQuantity());
                out.add(m);
            }
        }
        return out;
    }


    public void updateStockAfterRestock(Shop shop) {
        stockManagementService.recordDailyStockSnapshot(shop);
    }


    /* ================= REQUEST ORDER ================= */
    @Transactional
    @Override
    public void raiseOrderRequest(
            Long orderId,
            String email,
            RequestType type,
            String message
    ) {
        Order order = orderRepo.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));

        // Email verification
        if (order.getCustomerEmail() == null ||
                !order.getCustomerEmail().equalsIgnoreCase(email)) {
            throw new RuntimeException("Email does not match order");
        }

        // Business rules per request type
        switch (type) {

            case REFUND -> {
                if (order.getPaymentMode() != PaymentMode.UPI) {
                    throw new RuntimeException("Refund allowed only for prepaid orders");
                }
                if (order.getStatus() != OrderStatus.PAID) {
                    throw new RuntimeException("Refund can be requested only after payment");
                }
            }

            case CANCEL_REQUEST -> {
                if (order.getStatus() == OrderStatus.COMPLETED) {
                    throw new RuntimeException("Order cannot be cancelled now");
                }
            }

            case QUERY -> {
                // No restriction
            }
        }

        // Save request
        OrderRequest request = OrderRequest.builder()
                .order(order)
                .customerEmail(email)
                .type(type)
                .message(message)
                .status(RequestStatus.PENDING)
                .build();

        orderRequestRepo.save(request);

        // Notify owner
//        emailService.sendMail(
//                order.getShop().getOwnerEmail(),
//                "New Order Request - Order #" + order.getFormattedOrderNumber(),
//                "Type: " + type + "\nMessage: " + message
//        );
    }

    @Transactional
    @Override
    public void approveRefund(Long requestId, String ownerResponse) throws IOException {

        OrderRequest request = orderRequestRepo.findById(requestId)
                .orElseThrow(() -> new RuntimeException("Request not found"));

        if (request.getStatus() != RequestStatus.PENDING) {
            throw new RuntimeException("Request already processed");
        }

        if (request.getType() != RequestType.REFUND) {
            throw new RuntimeException("Invalid request type");
        }

        Order order = request.getOrder();

        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new RuntimeException("Order already cancelled");
        }

        if (order.getStatus() != OrderStatus.PAID &&
                order.getStatus() != OrderStatus.CONFIRMED &&
                order.getStatus() != OrderStatus.COMPLETED) {
            throw new RuntimeException("Refund allowed only for paid/completed orders");
        }

        // 1️⃣ Restore stock & update stock history
        stockManagementService.restoreOrderStock(order);

        // 3️⃣ Cancel order
        order.setStatus(OrderStatus.CANCELLED);
        order.setCancelledBy(CancelledBy.OWNER);
        order.setCancelReason("Refund approved by owner");
        orderRepo.save(order);
        promoCodeService.reverseShopOrderPromos(order.getShop(), order.getId(), order.getOrderNumber(), order.getShop().getOwnerEmail());

        recordTimeline(
                order,
                "REFUNDED",
                "Order Refunded",
                ownerResponse != null && !ownerResponse.isBlank() ? ownerResponse : "Refund approved by owner",
                "Shop Owner"
        );

        // 4️⃣ Update request
        request.setStatus(RequestStatus.SUCCESS);
        request.setOwnerResponse(ownerResponse);
        orderRequestRepo.save(request);

        // 5️⃣ Notify customer

//        emailService.sendOrderInfoMail(
//                order.getCustomerEmail(),
//                "Refund Approved - Order #" + order.getFormattedOrderNumber(),
//                "Refund Approved",
//                order.getCustomerName(),
//                order,
//                "Your refund request has been approved.",
//                ownerResponse
//        );
        //smtp email service
        emailNotificationService.sendMail(
                order.getCustomerEmail(),
                "Refund Approved - Order #" + order.getFormattedOrderNumber(),
                "Your refund request has been approved for Order #" + order.getFormattedOrderNumber() + "."
        );


        // 6️⃣ Notify owner (optional)

//        emailService.sendOrderInfoMail(
//                order.getShop().getOwnerEmail(),
//                "Refund Approved - Order #" + order.getFormattedOrderNumber(),
//                "Refund Approved",
//                order.getShop().getShopName(),
//                order,
//                "Refund has been processed successfully.",
//                null
//        );
        //smtp email service
        emailNotificationService.sendMail(
                order.getShop().getOwnerEmail(),
                "Refund Approved - Order #" + order.getFormattedOrderNumber(),
                "Refund has been processed successfully for Order #" + order.getFormattedOrderNumber() + "."
        );

    }


    @Transactional
    @Override
    public void processRequest(Long requestId, boolean approve, String responseMessage) throws IOException {

        OrderRequest request = orderRequestRepo.findById(requestId)
                .orElseThrow(() -> new RuntimeException("Request not found"));

        if (request.getStatus() != RequestStatus.PENDING) {
            throw new RuntimeException("Request already processed");
        }

        // Update request status
        request.setStatus(approve ? RequestStatus.APPROVED : RequestStatus.REJECTED);
        orderRequestRepo.save(request);

        Order order = request.getOrder();

        // If approved and type is REFUND → cancel order & restore stock
        if (approve && request.getType() == RequestType.REFUND) {
            cancelOrderByOwner(order.getId(), "Refund approved by owner");
        }

        // Send email to customer

//        emailService.sendOrderInfoMail(
//                order.getCustomerEmail(),
//                "Order Request " + (approve ? "Approved" : "Rejected") + " - #" + order.getFormattedOrderNumber(),
//                approve ? "Order Approved" : "Order Rejected",
//                order.getCustomerName(),
//                order,
//                "Your order request has been " + (approve ? "approved" : "rejected") + ".",
//                responseMessage
//        );
        //smtp email service
        String emailMessage = String.format(
                "Hello,\n\n" +
                        "Your order request has been %s.\n\n" +
                        "Order ID: #%d\n" +
                        "Response: %s\n\n" +
                        "Regards,\nTeam",
                approve ? "approved" : "rejected",
                order.getId(),
                responseMessage
        );

        emailNotificationService.sendMail(
                order.getCustomerEmail(),
                "Order Request " + (approve ? "Approved" : "Rejected") + " - #" + order.getFormattedOrderNumber(),
                emailMessage
        );

    }

    /* ================= EMAIL ================= */
    private void notifyOwnerNewOrder(Order order) throws IOException {

//        emailService.sendOrderInfoMail(
//                order.getShop().getOwnerEmail(),
//                "New Order Request - #" + order.getFormattedOrderNumber(),
//                "New Customer Request",
//                order.getShop().getShopName(),
//                order,
//                "A new request has been submitted by the customer.",
//                null
//        );
        //smtp email service
        emailNotificationService.sendMail(
                order.getShop().getOwnerEmail(),
                "New Order Received - #" + order.getFormattedOrderNumber(),
                "New order received from " + order.getCustomerName() + " | Amount: ₹" + order.getTotalAmount()
        );

//        emailService.sendOrderInfoMail(
//                order.getCustomerEmail(),
//                "Order Confirmed - #" + order.getFormattedOrderNumber(),
//                "Thank You for Your Order",
//                order.getCustomerName(),
//                order,
//                "Your order has been placed successfully with "
//                        + order.getShop().getShopName()
//                        + ". Our team will start processing it shortly.",
//                "For any queries, contact to raise a ticket"
//        );
        //smtp email service
        emailNotificationService.sendMail(
                order.getCustomerEmail(),
                "Order Confirmed - #" + order.getFormattedOrderNumber(),
                "Your order has been placed successfully with " + order.getShop().getShopName() + ". Our team will start processing it shortly."
        );


    }

    private String buildRefundApprovedMail(Order order, String response) {

        return """
        Your refund request has been approved 

        Order ID: %d
        Shop: %s
        Amount: ₹%.2f
        Payment Mode: %s

        Owner Message:
        %s

        Refund will be processed shortly.
        Thank you for your patience.
        """.formatted(
                order.getId(),
                order.getShop().getShopName(),
                order.getTotalAmount(),
                order.getPaymentMode(),
                response != null ? response : "No additional message"
        );
    }

    private String buildCancelMail(Order order, String reason) {

        return """
            Your order has been cancelled.

            Order ID: %d
            Shop: %s
            Amount: ₹%.2f

            Reason: %s

            If payment was completed, refund will be initiated shortly.
            """.formatted(
                order.getId(),
                order.getShop().getShopName(),
                order.getTotalAmount(),
                reason != null ? reason : "Not specified"
        );
    }

    @Override
    @Transactional
    public void rejectPaymentByOwner(Long orderId, String reason) {
        Order order = orderRepo.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));

        String note = (reason != null && !reason.isBlank())
                ? reason.trim()
                : "Payment screenshot rejected by shop owner";

        order.setVerificationStatus(VerificationStatus.REJECTED);
        order.setVerificationNotes(note);
        order.setStatus(OrderStatus.NEW);
        orderRepo.save(order);

        recordTimeline(
                order,
                "PAYMENT_REJECTED",
                "Payment Rejected",
                note,
                "Shop Owner"
        );

        recordOrderProofAudit(
                order,
                VerificationStatus.REJECTED,
                order.getPaymentScreenshotHash(),
                0,
                note
        );
    }

    private void recordOrderProofAudit(
            Order order,
            VerificationStatus status,
            String imageHash,
            int score,
            String notes
    ) {
        PaymentProofAudit audit = new PaymentProofAudit();
        audit.setFlow(PaymentProofFlow.ORDER);
        audit.setStatus(status);
        audit.setOrderId(order.getId());
        if (order.getShop() != null) {
            audit.setShopId(order.getShop().getId());
            audit.setShopName(order.getShop().getShopName());
        }
        audit.setExpectedAmount(order.getTotalAmount());
        audit.setImageHash(imageHash);
        audit.setScore(score);
        audit.setNotes(notes);
        paymentProofAuditRepo.save(audit);
    }

    @Override
    @Transactional
    public void requestReturnByCustomer(Long orderId, String email, String reason) {
        requestReturnByCustomer(orderId, email, reason, null);
    }

    @Override
    @Transactional
    public void requestReturnByCustomer(Long orderId, String email, String reason, List<ReturnItemSelection> items) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Return reason is required");
        }
        if (reason.trim().length() > 500) {
            throw new IllegalArgumentException("Reason must be 500 characters or less");
        }

        Order order = orderRepo.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));

        if (order.getCustomerEmail() == null || !order.getCustomerEmail().equalsIgnoreCase(email)) {
            throw new RuntimeException("Email does not match order");
        }

        if (order.getStatus() != OrderStatus.COMPLETED) {
            throw new RuntimeException("Returns can only be requested for delivered orders");
        }

        LocalDateTime referenceTime = order.getCompletedAt() != null
                ? order.getCompletedAt()
                : order.getCreatedAt();
        if (referenceTime != null
                && referenceTime.plusDays(returnWindowDays).isBefore(LocalDateTime.now(zone()))) {
            throw new RuntimeException(
                    "Return window of " + returnWindowDays + " days has expired for this order"
            );
        }

        boolean alreadyRequested = orderRequestRepo.existsByOrderIdAndTypeAndStatusIn(
                orderId,
                RequestType.RETURN,
                List.of(RequestStatus.PENDING, RequestStatus.APPROVED)
        );
        if (alreadyRequested) {
            throw new RuntimeException("A return request has already been submitted for this order");
        }

        String selection = encodeReturnSelection(order, items);
        String itemsText = selection == null ? "" : " (part return: "
                + returnLines(order, null).keySet().stream()
                .filter(it -> decodeReturnSelection(selection).containsKey(it.getId()))
                .map(it -> it.getProductName() + " x" + decodeReturnSelection(selection).get(it.getId()))
                .collect(Collectors.joining(", ")) + ")";

        OrderRequest req = new OrderRequest();
        req.setOrder(order);
        req.setCustomerEmail(order.getCustomerEmail());
        req.setType(RequestType.RETURN);
        req.setMessage(reason.trim());
        req.setStatus(RequestStatus.PENDING);
        req.setReturnItems(selection);
        orderRequestRepo.save(req);

        order.setReturnReason(reason.trim());
        order.setReturnRequestedAt(LocalDateTime.now(zone()));
        orderRepo.save(order);

        recordTimeline(
                order,
                "RETURN_REQUESTED",
                "Return Requested",
                reason.trim() + itemsText,
                "Customer"
        );

        if (order.getShop() != null) {
            notificationService.createNotification(
                    order.getShop(),
                    "Return Requested",
                    "Customer requested return for Order #" + order.getFormattedOrderNumber() + ": " + reason.trim()
            );
            if (order.getShop().getOwnerEmail() != null) {
                emailNotificationService.sendMail(
                        order.getShop().getOwnerEmail(),
                        "Return Request – Order #" + order.getFormattedOrderNumber(),
                        "A customer requested a product return for Order #" + order.getFormattedOrderNumber()
                                + " (Amount: ₹" + order.getTotalAmount() + ").\nReason: " + reason.trim()
                );
            }
        }
    }

    @Override
    @Transactional
    public void approveReturnByOwner(
            Long orderId,
            String responseMessage,
            boolean restoreStock,
            boolean markResolved
    ) {
        Order order = orderRepo.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));

        if (order.getStatus() != OrderStatus.COMPLETED && order.getStatus() != OrderStatus.RETURNED) {
            throw new RuntimeException("Only delivered orders can be marked as returned");
        }

        OrderRequest returnReq = orderRequestRepo
                .findTopByOrderIdAndTypeOrderByCreatedAtDesc(orderId, RequestType.RETURN)
                .orElse(null);
        if (returnReq != null && returnReq.getStatus() == RequestStatus.PENDING) {
            returnReq.setStatus(RequestStatus.APPROVED);
            returnReq.setOwnerResponse(
                    responseMessage != null && !responseMessage.isBlank()
                            ? responseMessage.trim()
                            : "Return approved"
            );
            orderRequestRepo.save(returnReq);
        }

        Map<OrderItem, Integer> lines = returnLines(order, returnReq);
        boolean wholeOrder = returnReq == null || returnReq.getReturnItems() == null || returnReq.getReturnItems().isBlank();
        boolean firstApproval = order.getStatus() != OrderStatus.RETURNED;

        if (restoreStock && order.getStatus() != OrderStatus.RETURNED && order.getItems() != null) {
            if (wholeOrder) {
                stockManagementService.restoreOrderStock(order);
            } else {
                stockManagementService.restoreItemStock(order.getShop(), lines);
            }
        }

        order.setStatus(OrderStatus.RETURNED);
        if (order.getReturnedAt() == null) {
            order.setReturnedAt(LocalDateTime.now(zone()));
        }
        if (order.getReturnRefundAmount() == null || order.getReturnRefundStatus() == null) {
            // what the shop owes back: the whole order, or only the price of the chosen items
            order.setReturnRefundAmount(wholeOrder
                    ? order.getTotalAmount()
                    : lines.entrySet().stream()
                    .map(en -> en.getKey().getUnitPrice().multiply(BigDecimal.valueOf(en.getValue())))
                    .reduce(BigDecimal.ZERO, BigDecimal::add)
                    .setScale(2, RoundingMode.HALF_UP));
        }
        if (markResolved) {
            order.setReturnRefundStatus(ReturnRefundStatus.RESOLVED);
            order.setReturnResolvedAt(LocalDateTime.now(zone()));
        } else if (order.getReturnRefundStatus() == null) {
            order.setReturnRefundStatus(ReturnRefundStatus.PENDING_REFUND);
        }
        orderRepo.save(order);
        if (wholeOrder && firstApproval) {
            // the whole order came back: the coupon and the gift card used on it are given back too
            promoCodeService.reverseShopOrderPromos(order.getShop(), order.getId(), order.getOrderNumber(), order.getCustomerEmail());
        }

        recordTimeline(
                order,
                "RETURN_APPROVED",
                markResolved ? "Return Approved & Refund Resolved" : "Return Approved",
                restoreStock ? "Stock restored" : "Return approved without stock restore",
                "Shop Owner"
        );

        if (order.getCustomerEmail() != null && !order.getCustomerEmail().isBlank()) {
            String statusText = markResolved
                    ? "Your return has been approved and your paid amount of ₹" + order.getReturnRefundAmount() + " has been returned and marked resolved."
                    : "Your return request for Order #" + order.getFormattedOrderNumber() + " has been approved. Refund of ₹" + order.getReturnRefundAmount() + " is being processed.";
            emailNotificationService.sendMail(
                    order.getCustomerEmail(),
                    "Return Approved – Order #" + order.getFormattedOrderNumber(),
                    "Dear " + order.getCustomerName() + ",\n\n" + statusText + "\n\nRegards,\n"
                            + (order.getShop() != null ? order.getShop().getShopName() : "Qshopn")
            );
        }
    }

    @Override
    @Transactional
    public void rejectReturnByOwner(Long orderId, String responseMessage) {
        Order order = orderRepo.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));

        String note = (responseMessage != null && !responseMessage.isBlank())
                ? responseMessage.trim()
                : "Return request rejected by shop owner";

        OrderRequest returnReq = orderRequestRepo
                .findTopByOrderIdAndTypeOrderByCreatedAtDesc(orderId, RequestType.RETURN)
                .orElseThrow(() -> new RuntimeException("Return request not found"));

        returnReq.setStatus(RequestStatus.REJECTED);
        returnReq.setOwnerResponse(note);
        orderRequestRepo.save(returnReq);

        recordTimeline(
                order,
                "RETURN_REJECTED",
                "Return Request Rejected",
                note,
                "Shop Owner"
        );

        if (order.getCustomerEmail() != null && !order.getCustomerEmail().isBlank()) {
            emailNotificationService.sendMail(
                    order.getCustomerEmail(),
                    "Return Request Update – Order #" + order.getFormattedOrderNumber(),
                    "Dear " + order.getCustomerName() + ",\n\nYour return request for Order #" + order.getFormattedOrderNumber()
                            + " was not approved.\nReason: " + note + "\n\nRegards,\n"
                            + (order.getShop() != null ? order.getShop().getShopName() : "Qshopn")
            );
        }
    }

    @Override
    @Transactional
    public void resolveReturnRefundByOwner(Long orderId, String refundRef, String responseMessage) {
        resolveReturnRefundByOwner(orderId, refundRef, responseMessage, null);
    }

    @Override
    @Transactional
    public void resolveReturnRefundByOwner(Long orderId, String refundRef, String responseMessage, BigDecimal amount) {
        Order order = orderRepo.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));

        boolean cancelledRefund = order.getStatus() == OrderStatus.CANCELLED
                && order.getReturnRefundStatus() == ReturnRefundStatus.PENDING_REFUND;
        if (order.getStatus() != OrderStatus.RETURNED && !cancelledRefund) {
            throw new RuntimeException("Order must be in RETURNED status before resolving refund");
        }
        if (order.getReturnRefundStatus() == ReturnRefundStatus.RESOLVED) {
            throw new RuntimeException("Refund has already been resolved for this order");
        }

        BigDecimal due = order.getReturnRefundAmount() != null ? order.getReturnRefundAmount() : order.getTotalAmount();
        BigDecimal refund = due;
        if (amount != null) {
            if (amount.signum() <= 0) {
                throw new IllegalArgumentException("Refund amount must be more than 0");
            }
            if (amount.stripTrailingZeros().scale() > 2) {
                throw new IllegalArgumentException("Refund amount can have at most 2 decimals");
            }
            refund = amount.setScale(2, RoundingMode.HALF_UP);
            if (refund.compareTo(due) > 0) {
                throw new IllegalArgumentException("Refund cannot be more than " + due);
            }
        }
        order.setReturnRefundAmount(refund);
        order.setReturnRefundStatus(ReturnRefundStatus.RESOLVED);
        if (refundRef != null && !refundRef.isBlank()) {
            order.setReturnRefundRef(refundRef.trim());
        }
        order.setReturnResolvedAt(LocalDateTime.now(zone()));
        orderRepo.save(order);

        recordTimeline(
                order,
                "REFUND_RESOLVED",
                "Paid Amount Returned & Resolved",
                refundRef != null && !refundRef.isBlank() ? "Refund Ref: " + refundRef.trim() : "Refund marked resolved",
                "Shop Owner"
        );

        orderRequestRepo.findTopByOrderIdAndTypeOrderByCreatedAtDesc(orderId, RequestType.RETURN)
                .ifPresent(req -> {
                    req.setStatus(RequestStatus.APPROVED);
                    if (responseMessage != null && !responseMessage.isBlank()) {
                        req.setOwnerResponse(responseMessage.trim());
                    }
                    orderRequestRepo.save(req);
                });

        if (order.getCustomerEmail() != null && !order.getCustomerEmail().isBlank()) {
            String refLine = (order.getReturnRefundRef() != null && !order.getReturnRefundRef().isBlank())
                    ? "\nRefund Reference: " + order.getReturnRefundRef()
                    : "";
            emailNotificationService.sendMail(
                    order.getCustomerEmail(),
                    "Refund Returned & Resolved – Order #" + order.getFormattedOrderNumber(),
                    "Dear " + order.getCustomerName() + ",\n\nYour refund of ₹" + order.getReturnRefundAmount()
                            + (order.getReturnRefundAmount() != null && order.getTotalAmount() != null
                            && order.getReturnRefundAmount().compareTo(order.getTotalAmount()) < 0
                            ? " (part of the order total ₹" + order.getTotalAmount() + ")" : "")
                            + " for returned Order #" + order.getFormattedOrderNumber() + " has been returned and marked as resolved."
                            + refLine + "\n\nRegards,\n"
                            + (order.getShop() != null ? order.getShop().getShopName() : "Qshopn")
            );
        }
    }

}
