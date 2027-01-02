package com.synix.uwait_backend.service;

import com.synix.uwait_backend.config.DateTimeProvider;
import com.synix.uwait_backend.dto.CreateOrderItemRequest;
import com.synix.uwait_backend.dto.CreateOrderRequest;
import com.synix.uwait_backend.model.*;
import com.synix.uwait_backend.repository.*;
import com.synix.uwait_backend.service.emailsend.EmailService;
import com.synix.uwait_backend.util.PaymentImageValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Orders and stock for products that come in variants (for example a shirt in colours and sizes). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class VariantOrderAndStockTest {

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
    @Mock private PromoCodeService promoCodeService;

    @InjectMocks
    private OrderServiceImpl orderService;

    private Shop shop;
    private Product shirt;
    private ProductVariant oliveM;
    private ProductVariant oliveL;

    @BeforeEach
    void setUp() throws Exception {
        shop = new Shop();
        shop.setId(UUID.randomUUID());
        shop.setPublicCode("SHOP01");
        shop.setActive(true);

        shirt = new Product();
        shirt.setId(100L);
        shirt.setName("Linen Shirt");
        shirt.setShop(shop);
        shirt.setActive(true);
        shirt.setAllowCod(true);
        shirt.setAllowUpi(true);
        shirt.setSellingPrice(new BigDecimal("799.00"));
        shirt.setOption1Name("Colour");
        shirt.setOption2Name("Size");

        oliveM = variant(1L, "Olive", "M", 3, null);
        oliveL = variant(2L, "Olive", "L", 10, new BigDecimal("849.00"));
        shirt.getVariants().add(oliveM);
        shirt.getVariants().add(oliveL);
        shirt.recalculateStockFromVariants();

        when(shopRepo.findByPublicCode("SHOP01")).thenReturn(Optional.of(shop));
        when(subscriptionGuard.validateWritable(shop)).thenReturn(new com.synix.uwait_backend.model.subscription.Subscription());
        when(orderRepo.countCurrentMonthOrders(any())).thenReturn(0L);
        when(productRepo.findByIdForUpdate(100L)).thenReturn(Optional.of(shirt));
        when(orderRepo.save(any(Order.class))).thenAnswer(inv -> {
            Order o = inv.getArgument(0);
            o.setId(77L);
            return o;
        });
    }

    private ProductVariant variant(Long id, String colour, String size, int stock, BigDecimal price) {
        ProductVariant v = new ProductVariant();
        v.setId(id);
        v.setProduct(shirt);
        v.setOption1Value(colour);
        v.setOption2Value(size);
        v.setStock(stock);
        v.setSellingPrice(price);
        v.setActive(true);
        return v;
    }

    private CreateOrderRequest request(Long variantId, int qty) {
        return request(new Long[]{variantId}, new int[]{qty});
    }

    private CreateOrderRequest request(Long[] variantIds, int[] qtys) {
        CreateOrderRequest req = new CreateOrderRequest();
        req.setCustomerName("Bob");
        req.setCustomerPhone("9876543210");
        req.setCustomerEmail("bob@example.com");
        req.setDeliveryAddress("123 Main St");
        List<CreateOrderItemRequest> items = new java.util.ArrayList<>();
        for (int i = 0; i < variantIds.length; i++) {
            CreateOrderItemRequest item = new CreateOrderItemRequest();
            item.setProductId(100L);
            item.setVariantId(variantIds[i]);
            item.setQuantity(qtys[i]);
            items.add(item);
        }
        req.setItems(items);
        return req;
    }

    @Test
    void theProductStockIsTheSumOfItsVariants() throws Exception {
        assertEquals(13, shirt.getStock());
        assertTrue(shirt.hasVariants());
    }

    @Test
    void aProductWithVariantsCannotBeOrderedWithoutChoosingOne() throws Exception {
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> orderService.placeOrder("SHOP01", request((Long) null, 1), PaymentMode.COD));
        assertEquals("Please choose Colour and Size for Linen Shirt", ex.getMessage());
        assertEquals(13, shirt.getStock());
    }

    @Test
    void aVariantThatIsSwitchedOffOrUnknownCannotBeOrdered() throws Exception {
        oliveM.setActive(false);
        RuntimeException off = assertThrows(RuntimeException.class,
                () -> orderService.placeOrder("SHOP01", request(1L, 1), PaymentMode.COD));
        assertTrue(off.getMessage().contains("no longer available"));

        RuntimeException unknown = assertThrows(RuntimeException.class,
                () -> orderService.placeOrder("SHOP01", request(999L, 1), PaymentMode.COD));
        assertTrue(unknown.getMessage().contains("no longer available"));
    }

    @Test
    void orderingMoreThanTheVariantHasIsRefusedAndNothingIsTaken() throws Exception {
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> orderService.placeOrder("SHOP01", request(1L, 4), PaymentMode.COD));
        assertEquals("Insufficient stock for Linen Shirt (Olive / M)", ex.getMessage());
        assertEquals(3, oliveM.getStock());
        assertEquals(13, shirt.getStock());
    }

    @Test
    void theVariantStockIsTakenAndTheVariantIsSavedOnTheOrderItem() throws Exception {
        Order saved = orderService.placeOrder("SHOP01", request(1L, 2), PaymentMode.COD);

        assertEquals(1, oliveM.getStock());
        assertEquals(10, oliveL.getStock());
        assertEquals(11, shirt.getStock());
        OrderItem item = saved.getItems().get(0);
        assertEquals(1L, item.getVariantId());
        assertEquals("Olive / M", item.getVariantLabel());
        assertEquals("Linen Shirt (Olive / M)", item.getProductName());
        assertEquals(new BigDecimal("799.00"), item.getUnitPrice());
        assertEquals(new BigDecimal("1598.00"), saved.getSubTotal());
    }

    @Test
    void aVariantWithItsOwnPriceChargesThatPrice() throws Exception {
        Order saved = orderService.placeOrder("SHOP01", request(2L, 1), PaymentMode.COD);
        assertEquals(new BigDecimal("849.00"), saved.getItems().get(0).getUnitPrice());
    }

    @Test
    void theSameProductInTwoSizesIsTwoOrderLinesAndTheSameSizeTwiceIsOne() throws Exception {
        Order saved = orderService.placeOrder("SHOP01",
                request(new Long[]{1L, 2L, 2L}, new int[]{1, 1, 2}), PaymentMode.COD);

        assertEquals(2, saved.getItems().size());
        OrderItem m = saved.getItems().stream().filter(i -> i.getVariantId() == 1L).findFirst().orElseThrow();
        OrderItem l = saved.getItems().stream().filter(i -> i.getVariantId() == 2L).findFirst().orElseThrow();
        assertEquals(1, m.getQuantity());
        assertEquals(3, l.getQuantity());
        assertEquals(2, oliveM.getStock());
        assertEquals(7, oliveL.getStock());
        assertEquals(9, shirt.getStock());
    }

    @Test
    void aProductWithoutVariantsStillWorksTheOldWay() throws Exception {
        Product mug = new Product();
        mug.setId(200L);
        mug.setName("Mug");
        mug.setShop(shop);
        mug.setActive(true);
        mug.setAllowCod(true);
        mug.setStock(5);
        mug.setSellingPrice(new BigDecimal("150.00"));
        when(productRepo.findByIdForUpdate(200L)).thenReturn(Optional.of(mug));

        CreateOrderItemRequest item = new CreateOrderItemRequest();
        item.setProductId(200L);
        item.setQuantity(2);
        CreateOrderRequest req = request(1L, 1);
        req.setItems(List.of(item));

        Order saved = orderService.placeOrder("SHOP01", req, PaymentMode.COD);

        assertEquals(3, mug.getStock());
        assertNull(saved.getItems().get(0).getVariantId());
        assertEquals("Mug", saved.getItems().get(0).getProductName());
    }

    @Test
    void cancellingOrReturningPutsTheStockBackOnTheSameVariant() throws Exception {
        StockManagementService stock = new StockManagementService(productRepo, stockHistoryRepo,
                new DateTimeProvider(ZoneId.of("Asia/Kolkata")));
        when(productRepo.findById(100L)).thenReturn(Optional.of(shirt));
        when(stockHistoryRepo.findByShopAndDate(any(), any())).thenReturn(Optional.empty());

        OrderItem item = new OrderItem();
        item.setProduct(shirt);
        item.setVariantId(1L);
        item.setVariantLabel("Olive / M");
        item.setQuantity(2);
        Order order = new Order();
        order.setShop(shop);
        order.setItems(List.of(item));

        stock.restoreOrderStock(order);

        assertEquals(5, oliveM.getStock());
        assertEquals(10, oliveL.getStock());
        assertEquals(15, shirt.getStock());
    }

    @Test
    void aPartReturnPutsBackOnlyTheChosenQuantityOnTheVariant() throws Exception {
        StockManagementService stock = new StockManagementService(productRepo, stockHistoryRepo,
                new DateTimeProvider(ZoneId.of("Asia/Kolkata")));
        when(productRepo.findById(100L)).thenReturn(Optional.of(shirt));
        when(stockHistoryRepo.findByShopAndDate(any(), any())).thenReturn(Optional.empty());

        OrderItem item = new OrderItem();
        item.setProduct(shirt);
        item.setVariantId(2L);
        item.setQuantity(3);

        stock.restoreItemStock(shop, java.util.Map.of(item, 1));

        assertEquals(11, oliveL.getStock());
        assertEquals(14, shirt.getStock());
    }

    @Test
    void ifTheVariantNoLongerExistsTheStockGoesBackOnTheProduct() throws Exception {
        StockManagementService stock = new StockManagementService(productRepo, stockHistoryRepo,
                new DateTimeProvider(ZoneId.of("Asia/Kolkata")));
        Product plain = new Product();
        plain.setId(300L);
        plain.setStock(4);
        when(productRepo.findById(300L)).thenReturn(Optional.of(plain));
        when(stockHistoryRepo.findByShopAndDate(any(), any())).thenReturn(Optional.empty());

        OrderItem item = new OrderItem();
        item.setProduct(plain);
        item.setVariantId(55L);
        item.setQuantity(2);
        Order order = new Order();
        order.setShop(shop);
        order.setItems(List.of(item));

        stock.restoreOrderStock(order);

        assertEquals(6, plain.getStock());
    }
}
