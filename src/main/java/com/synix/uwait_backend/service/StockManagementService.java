package com.synix.uwait_backend.service;

import com.synix.uwait_backend.config.DateTimeProvider;
import com.synix.uwait_backend.model.Order;
import com.synix.uwait_backend.model.OrderItem;
import com.synix.uwait_backend.model.Product;
import com.synix.uwait_backend.model.ProductVariant;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.model.StockHistory;
import com.synix.uwait_backend.repository.ProductRepository;
import com.synix.uwait_backend.repository.StockHistoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * Centralizes order stock restoration and daily shop stock snapshot tracking.
 */
@Service
@RequiredArgsConstructor
public class StockManagementService {

    private final ProductRepository productRepo;
    private final StockHistoryRepository stockHistoryRepo;
    private final DateTimeProvider dateTimeProvider;

    @Transactional
    public void restoreOrderStock(Order order) {
        if (order == null || order.getItems() == null) {
            return;
        }
        for (OrderItem item : order.getItems()) {
            if (item.getProduct() == null || item.getProduct().getId() == null) {
                continue;
            }
            Product product = productRepo.findById(item.getProduct().getId())
                    .orElseThrow(() -> new RuntimeException("Product not found during stock restore"));
            putBack(product, item.getVariantId(), item.getQuantity());
            productRepo.save(product);
        }
        if (order.getShop() != null) {
            recordDailyStockSnapshot(order.getShop());
        }
    }

    /** Puts back only some of the items of an order (a part return). */
    @Transactional
    public void restoreItemStock(Shop shop, java.util.Map<OrderItem, Integer> lines) {
        if (lines == null) {
            return;
        }
        for (java.util.Map.Entry<OrderItem, Integer> line : lines.entrySet()) {
            OrderItem item = line.getKey();
            if (item.getProduct() == null || item.getProduct().getId() == null || line.getValue() == null || line.getValue() < 1) {
                continue;
            }
            Product product = productRepo.findById(item.getProduct().getId())
                    .orElseThrow(() -> new RuntimeException("Product not found during stock restore"));
            putBack(product, item.getVariantId(), line.getValue());
            productRepo.save(product);
        }
        if (shop != null) {
            recordDailyStockSnapshot(shop);
        }
    }

    /**
     * Puts a quantity back: on the variant that was sold when there is one (then the product total is worked out
     * again from its variants), otherwise on the product itself.
     */
    private void putBack(Product product, Long variantId, Integer quantity) {
        int qty = quantity == null ? 0 : quantity;
        if (variantId != null && product.getVariants() != null) {
            for (ProductVariant v : product.getVariants()) {
                if (variantId.equals(v.getId())) {
                    v.setStock((v.getStock() == null ? 0 : v.getStock()) + qty);
                    product.recalculateStockFromVariants();
                    return;
                }
            }
        }
        product.setStock(product.getStock() + qty);
    }

    @Transactional
    public void recordDailyStockSnapshot(Shop shop) {
        if (shop == null || shop.getId() == null) {
            return;
        }
        LocalDate today = dateTimeProvider.today();
        Long totalStock = productRepo.findTotalStock(shop);

        StockHistory history = stockHistoryRepo
                .findByShopAndDate(shop, today)
                .orElseGet(() -> {
                    StockHistory h = new StockHistory();
                    h.setShop(shop);
                    h.setDate(today);
                    return h;
                });

        history.setStock(totalStock != null ? totalStock : 0L);
        stockHistoryRepo.save(history);
    }
}
