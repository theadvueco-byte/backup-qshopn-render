package com.synix.uwait_backend.service;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Stateless monetary calculations using consistent HALF_UP rounding.
 */
@Service
public class MoneyCalculationService {

    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);

    public BigDecimal resolveSellingPrice(BigDecimal mrpPrice, BigDecimal sellingPrice, Integer offerPercent) {
        return resolveSellingPriceStatic(mrpPrice, sellingPrice, offerPercent);
    }

    public static BigDecimal resolveSellingPriceStatic(BigDecimal mrpPrice, BigDecimal sellingPrice, Integer offerPercent) {
        if (mrpPrice == null) {
            return sellingPrice;
        }
        if (offerPercent != null) {
            BigDecimal discount = mrpPrice.multiply(BigDecimal.valueOf(offerPercent))
                    .divide(ONE_HUNDRED, 2, RoundingMode.HALF_UP);
            BigDecimal result = mrpPrice.subtract(discount);
            return result.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP) : result;
        }
        return sellingPrice != null ? sellingPrice : mrpPrice;
    }

    public BigDecimal calculateSellingPrice(BigDecimal mrpPrice, Integer offerPercent) {
        if (mrpPrice == null) {
            return null;
        }
        if (offerPercent == null || offerPercent <= 0) {
            return mrpPrice.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal discount = calculatePercentageAmount(mrpPrice, BigDecimal.valueOf(offerPercent));
        BigDecimal result = mrpPrice.subtract(discount);
        return result.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP) : result;
    }

    public BigDecimal calculatePercentageAmount(BigDecimal baseAmount, BigDecimal percent) {
        if (baseAmount == null || percent == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return baseAmount.multiply(percent).divide(ONE_HUNDRED, 2, RoundingMode.HALF_UP);
    }
}
