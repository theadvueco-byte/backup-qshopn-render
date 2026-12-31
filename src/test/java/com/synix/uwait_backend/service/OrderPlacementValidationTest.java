package com.synix.uwait_backend.service;

import com.synix.uwait_backend.dto.CreateOrderItemRequest;
import com.synix.uwait_backend.dto.CreateOrderRequest;
import com.synix.uwait_backend.model.*;
import com.synix.uwait_backend.model.subscription.Subscription;
import com.synix.uwait_backend.repository.*;
import com.synix.uwait_backend.service.emailsend.EmailService;
import com.synix.uwait_backend.util.PaymentImageValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderPlacementValidationTest {

    @Mock private OrderRepository orderRepo;
    @Mock private ShopRepository shopRepo;
    @Mock private ProductRepository productRepo;
    @Mock private FileStorageService fileStorage;
    @Mock private EmailService emailService;
    @Mock private OrderRequestRepository orderRequestRepo;
    @Mock private SubscriptionGuardService subscriptionGuard;
    @Mock private NotificationService notificationService;
    @Mock private StockHistoryRepository stockHistoryRepo;
    @Mock private PaymentImageValidator paymentImageValidator;
    @Mock private PaymentProofAuditRepository paymentProofAuditRepo;
    @Mock private EmailNotificationService emailNotificationService;
    @Mock private OrderTimelineEventRepository timelineRepo;

    @InjectMocks
    private OrderServiceImpl orderService;

    private Shop shop;
    private Subscription subscription;
    private Product product;
    private CreateOrderRequest request;

    @BeforeEach
    void setUp() {
        shop = new Shop();
        shop.setId(java.util.UUID.randomUUID());
        shop.setPublicCode("SHOP1");
        shop.setShopName("Demo Shop");
        shop.setActive(true);

        subscription = new Subscription();
        subscription.setId(2L);
        subscription.setShop(shop);

        product = new Product();
        product.setId(10L);
        product.setName("Ceramic Mug");
        product.setShop(shop);
        product.setActive(true);
        product.setStock(5);
        product.setSellingPrice(new BigDecimal("200"));
        product.setDeliveryCharge(new BigDecimal("40"));

        CreateOrderItemRequest itemReq = new CreateOrderItemRequest();
        itemReq.setProductId(product.getId());
        itemReq.setQuantity(1);

        request = new CreateOrderRequest();
        request.setCustomerName("Asha K");
        request.setCustomerPhone("9876543210");
        request.setDeliveryAddress("12 Main Street, Chennai, 600001");
        request.setPincode("600001");
        request.setItems(List.of(itemReq));

        when(shopRepo.findByPublicCode("SHOP1")).thenReturn(Optional.of(shop));
        when(subscriptionGuard.validateWritable(shop)).thenReturn(subscription);
        when(orderRepo.countCurrentMonthOrders(shop.getId())).thenReturn(0L);
    }

    @Test
    void placeOrder_rejectsCodWhenProductDisallowsCod() {
        when(productRepo.findByIdForUpdate(product.getId())).thenReturn(Optional.of(product));
        product.setAllowCod(false);
        product.setAllowUpi(true);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> orderService.placeOrder("SHOP1", request, PaymentMode.COD));

        assertTrue(ex.getMessage().contains("Cash on Delivery is not available"));
    }

    @Test
    void placeOrder_rejectsUpiWhenProductDisallowsUpi() {
        when(productRepo.findByIdForUpdate(product.getId())).thenReturn(Optional.of(product));
        product.setAllowCod(true);
        product.setAllowUpi(false);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> orderService.placeOrder("SHOP1", request, PaymentMode.UPI));

        assertTrue(ex.getMessage().contains("UPI payment is not available"));
    }

    @Test
    void placeOrder_rejectsNumericOnlyCustomerName() {
        request.setCustomerName("12345");

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> orderService.placeOrder("SHOP1", request, PaymentMode.COD));

        assertTrue(ex.getMessage().contains("valid customer name"));
    }

    @Test
    void placeOrder_rejectsAllZeroPhoneNumber() {
        request.setCustomerPhone("0000000000");

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> orderService.placeOrder("SHOP1", request, PaymentMode.COD));

        assertTrue(ex.getMessage().contains("valid 10-digit mobile number"));
    }

    @Test
    void placeOrder_rejectsPhoneNumbersThatAreTooShortTooLongOrDoNotStartWith6To9() {
        for (String bad : new String[] {"987654321", "98765432101", "1234567890", "5876543210", "abcdefghij", "+91 12345 67890"}) {
            request.setCustomerPhone(bad);
            RuntimeException ex = assertThrows(RuntimeException.class,
                    () -> orderService.placeOrder("SHOP1", request, PaymentMode.COD), bad);
            assertTrue(ex.getMessage().contains("valid 10-digit mobile number"), bad);
        }
    }

    @Test
    void placeOrder_acceptsPhoneNumbersWithSpacesPlus91OrALeadingZero() {
        when(productRepo.findByIdForUpdate(product.getId())).thenReturn(Optional.of(product));
        product.setAllowCod(false); // stops right after the customer checks, with a payment message
        product.setAllowUpi(true);
        for (String good : new String[] {"9876543210", "+91 98765 43210", "919876543210", "09876543210", " 98765-43210 "}) {
            request.setCustomerPhone(good);
            RuntimeException ex = assertThrows(RuntimeException.class,
                    () -> orderService.placeOrder("SHOP1", request, PaymentMode.COD), good);
            assertTrue(ex.getMessage().contains("Cash on Delivery is not available"), good + " -> " + ex.getMessage());
        }
    }

    @Test
    void placeOrder_rejectsAPincodeThatIsNotSixDigits() {
        for (String bad : new String[] {"60001", "6000012", "012345", "60 0001", "abcdef"}) {
            request.setPincode(bad);
            RuntimeException ex = assertThrows(RuntimeException.class,
                    () -> orderService.placeOrder("SHOP1", request, PaymentMode.COD), bad);
            assertTrue(ex.getMessage().contains("valid 6-digit pincode"), bad);
        }
    }
}

