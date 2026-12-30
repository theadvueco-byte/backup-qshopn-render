package com.synix.uwait_backend.scheduler;

import com.synix.uwait_backend.model.Order;
import com.synix.uwait_backend.model.OrderStatus;
import com.synix.uwait_backend.model.PaymentMode;
import com.synix.uwait_backend.repository.OrderRepository;
import com.synix.uwait_backend.service.EmailNotificationService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

@Component
@RequiredArgsConstructor
public class PayLaterReminderScheduler {

    private static final Logger log = LoggerFactory.getLogger(PayLaterReminderScheduler.class);
    static final int MAX_ATTEMPTS = 3;
    private static final int BATCH_SIZE = 20;

    private final OrderRepository orderRepo;
    private final EmailNotificationService emailNotificationService;
    private final ZoneId appZoneId;

    @Value("${app.frontend-url:http://localhost:5173}")
    private String frontendBaseUrl = "http://localhost:5173";

    private ZoneId zone() {
        return appZoneId != null ? appZoneId : ZoneId.of("Asia/Kolkata");
    }

    @Scheduled(cron = "0 */5 * * * ?")
    public void processDuePaymentReminders() {
        LocalDateTime now = LocalDateTime.now(zone());
        List<Long> dueOrderIds = orderRepo.findDuePayLaterReminderOrderIds(
                now,
                MAX_ATTEMPTS,
                PageRequest.of(0, BATCH_SIZE)
        );
        for (Long orderId : dueOrderIds) {
            try {
                sendReminderForOrder(orderId);
            } catch (Exception ex) {
                log.error("Unexpected error processing 3-hour payment reminder for orderId={}: {}",
                        orderId, ex.getMessage(), ex);
            }
        }
    }

    @Transactional
    public boolean sendReminderForOrder(Long orderId) {
        Order order = orderRepo.findByIdForUpdate(orderId).orElse(null);
        if (order == null) return false;

        if (!Boolean.TRUE.equals(order.getPayLater())
                || order.getPaymentMode() != PaymentMode.UPI
                || order.getStatus() != OrderStatus.NEW
                || order.getPaymentReminderSentAt() != null
                || order.getCustomerEmail() == null
                || order.getCustomerEmail().isBlank()) {
            return false;
        }

        LocalDateTime now = LocalDateTime.now(zone());
        if (order.getPaymentReminderDueAt() != null && order.getPaymentReminderDueAt().isAfter(now)) {
            return false;
        }
        int attempts = order.getPaymentReminderAttempts() != null ? order.getPaymentReminderAttempts() : 0;
        if (attempts >= MAX_ATTEMPTS) {
            return false;
        }

        String base = (frontendBaseUrl != null && !frontendBaseUrl.isBlank())
                ? frontendBaseUrl.replaceAll("/+$", "")
                : "http://localhost:5173";
        String shopCode = order.getShop() != null && order.getShop().getPublicCode() != null
                ? order.getShop().getPublicCode()
                : "";
        String shopName = order.getShop() != null && order.getShop().getShopName() != null
                ? order.getShop().getShopName()
                : "QShopn Store";
        String orderRef = order.getFormattedOrderNumber();
        String trackUrl = base + "/" + shopCode + "/order-track";

        try {
            String body = "Hello " + order.getCustomerName() + ",\n\n"
                    + "This is a friendly reminder that payment is still pending for your order with " + shopName + ".\n\n"
                    + "Order ID: " + orderRef + "\n"
                    + "Pending Amount: ₹" + order.getTotalAmount() + "\n\n"
                    + "Complete your UPI payment here:\n" + trackUrl + "\n\n"
                    + "If you have already paid, please upload your payment screenshot on the Track Order page.";

            emailNotificationService.sendMail(
                    order.getCustomerEmail(),
                    "Payment Reminder - Order #" + orderRef,
                    body
            );

            order.setPaymentReminderSentAt(now);
            order.setPaymentReminderLastError(null);
            orderRepo.save(order);
            return true;
        } catch (Exception ex) {
            String errMsg = ex.getMessage() != null ? ex.getMessage() : "Email delivery failed";
            if (errMsg.length() > 480) errMsg = errMsg.substring(0, 480);
            order.setPaymentReminderAttempts(attempts + 1);
            order.setPaymentReminderLastError(errMsg);
            order.setPaymentReminderDueAt(now.plusMinutes(15));
            orderRepo.save(order);
            log.error("Failed 3-hour payment reminder email for orderId={} (attempt {}): {}",
                    orderId, attempts + 1, errMsg, ex);
            return false;
        }
    }
}

