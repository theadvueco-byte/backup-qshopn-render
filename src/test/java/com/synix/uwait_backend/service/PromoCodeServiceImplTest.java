package com.synix.uwait_backend.service;

import com.synix.uwait_backend.dto.PromoCodeRequest;
import com.synix.uwait_backend.dto.PromoCodeResponse;
import com.synix.uwait_backend.dto.PromoValidateResponse;
import com.synix.uwait_backend.model.*;
import com.synix.uwait_backend.repository.PromoCodeHistoryRepository;
import com.synix.uwait_backend.repository.PromoCodeRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PromoCodeServiceImplTest {

    @Mock
    private PromoCodeRepository promoRepo;

    @Mock
    private PromoCodeHistoryRepository historyRepo;

    @InjectMocks
    private PromoCodeServiceImpl service;

    private Shop createShop() {
        Shop shop = new Shop();
        shop.setId(UUID.randomUUID());
        shop.setPublicCode("GNW1J8");
        shop.setShopName("Test Shop");
        return shop;
    }

    @Test
    void createOwnerCouponLogsCreatedAndActivatedHistory() {
        Shop shop = createShop();
        PromoCodeRequest req = new PromoCodeRequest();
        req.setCode("SAVE20");
        req.setKind(PromoKind.COUPON);
        req.setDiscountType(PromoDiscountType.PERCENTAGE);
        req.setDiscountValue(BigDecimal.valueOf(20));
        req.setMaxDiscountAmount(BigDecimal.valueOf(150));
        req.setActive(true);

        when(promoRepo.existsByCodeIgnoreCaseAndScopeAndShop("SAVE20", PromoScope.SHOP_STOREFRONT, shop))
                .thenReturn(false);
        when(promoRepo.save(any(PromoCode.class))).thenAnswer(inv -> {
            PromoCode p = inv.getArgument(0);
            p.setId(1L);
            return p;
        });
        when(historyRepo.save(any(PromoCodeHistory.class))).thenAnswer(inv -> inv.getArgument(0));

        PromoCodeResponse res = service.createOwnerPromo(shop, req, "owner@test.com");

        assertEquals("SAVE20", res.getCode());
        assertTrue(res.getActive());
        verify(historyRepo, times(2)).save(any(PromoCodeHistory.class));
    }

    @Test
    void validatePercentageCouponRespectsMaxCap() {
        Shop shop = createShop();
        PromoCode promo = PromoCode.builder()
                .id(2L)
                .code("SAVE20")
                .kind(PromoKind.COUPON)
                .scope(PromoScope.SHOP_STOREFRONT)
                .shop(shop)
                .discountType(PromoDiscountType.PERCENTAGE)
                .discountValue(BigDecimal.valueOf(20))
                .maxDiscountAmount(BigDecimal.valueOf(150))
                .usedCount(0)
                .active(true)
                .build();

        when(promoRepo.findByCodeIgnoreCaseAndScopeAndShop("SAVE20", PromoScope.SHOP_STOREFRONT, shop))
                .thenReturn(Optional.of(promo));

        PromoValidateResponse res = service.validateForShopCheckout(
                shop, "save20", BigDecimal.valueOf(1000), "cust@test.com"
        );

        assertTrue(res.isValid());
        assertEquals(0, BigDecimal.valueOf(150).compareTo(res.getDiscountAmount()));
        assertEquals(0, BigDecimal.valueOf(850).compareTo(res.getFinalPayable()));
    }

    @Test
    void redeemGiftCardDeductsBalanceAndDeactivatesWhenEmpty() {
        Shop shop = createShop();
        PromoCode gift = PromoCode.builder()
                .id(3L)
                .code("GIFT-1234-ABCD")
                .kind(PromoKind.GIFT_CARD)
                .scope(PromoScope.SHOP_STOREFRONT)
                .shop(shop)
                .discountType(PromoDiscountType.GIFT_BALANCE)
                .initialBalance(BigDecimal.valueOf(500))
                .remainingBalance(BigDecimal.valueOf(500))
                .usedCount(0)
                .active(true)
                .build();

        when(promoRepo.findByCodeIgnoreCaseAndScopeAndShop("GIFT-1234-ABCD", PromoScope.SHOP_STOREFRONT, shop))
                .thenReturn(Optional.of(gift));
        when(promoRepo.save(any(PromoCode.class))).thenAnswer(inv -> inv.getArgument(0));
        when(historyRepo.save(any(PromoCodeHistory.class))).thenAnswer(inv -> {
            PromoCodeHistory h = inv.getArgument(0);
            h.setId(99L);
            return h;
        });

        PromoCodeService.PromoRedemptionResult result = service.redeemForShopOrder(
                shop, "GIFT-1234-ABCD", PromoKind.GIFT_CARD, BigDecimal.valueOf(600), "cust@test.com"
        );

        assertEquals(0, BigDecimal.valueOf(500).compareTo(result.appliedAmount()));
        assertEquals(0, BigDecimal.ZERO.compareTo(gift.getRemainingBalance()));
        assertFalse(gift.getActive());

        ArgumentCaptor<PromoCodeHistory> captor = ArgumentCaptor.forClass(PromoCodeHistory.class);
        verify(historyRepo).save(captor.capture());
        assertEquals(PromoHistoryAction.REDEEMED, captor.getValue().getAction());
    }
}

