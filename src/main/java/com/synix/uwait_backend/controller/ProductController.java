package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.config.PlanConfig;
import com.synix.uwait_backend.dto.ProductResponse;
import com.synix.uwait_backend.model.Category;
import com.synix.uwait_backend.model.Product;
import com.synix.uwait_backend.model.ProductImage;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.model.subscription.Subscription;
import com.synix.uwait_backend.model.subscription.SubscriptionFeature;
import com.synix.uwait_backend.model.subscription.SubscriptionPlan;
import com.synix.uwait_backend.repository.*;
import com.synix.uwait_backend.service.FeatureGuardService;
import com.synix.uwait_backend.service.ProductDetailsService;
import com.synix.uwait_backend.service.FileStorageService;
import com.synix.uwait_backend.service.MoneyCalculationService;
import com.synix.uwait_backend.service.SubscriptionGuardService;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;


@RestController
@RequestMapping("/owner/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductRepository productRepo;
    private final CategoryRepository categoryRepo;
    private final ShopRepository shopRepo;
    private final SubscriptionGuardService guard;
    private final SubscriptionRepository subscriptionRepository;
    private final PlanConfig planConfig;
    private final OrderItemRepository orderItemRepository;
    private final FileStorageService fileStorageService;
    private final FeatureGuardService featureGuard;
    private final ProductDetailsService productDetails = new ProductDetailsService();


    private static final BigDecimal MAX_PRODUCT_PRICE = new BigDecimal("99999999");

    private String validateAndNormalizeProduct(
            String name,
            BigDecimal mrpPrice,
            BigDecimal sellingPrice,
            BigDecimal deliveryCharge,
            Integer stock
    ) {
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty()) {
            throw new IllegalArgumentException("Product name is required");
        }
        if (cleanName.length() > 100) {
            throw new IllegalArgumentException("Product name must be 100 characters or fewer");
        }
        if (mrpPrice == null || mrpPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("MRP must be greater than 0");
        }
        if (mrpPrice.compareTo(MAX_PRODUCT_PRICE) > 0) {
            throw new IllegalArgumentException("MRP must not exceed 99,999,999");
        }
        if (sellingPrice != null && (sellingPrice.compareTo(BigDecimal.ZERO) < 0 || sellingPrice.compareTo(mrpPrice) > 0)) {
            throw new IllegalArgumentException("Selling price must be between 0 and MRP");
        }
        if (deliveryCharge != null && deliveryCharge.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Delivery charge cannot be negative");
        }
        if (stock == null || stock < 0) {
            throw new IllegalArgumentException("Stock cannot be negative");
        }
        return cleanName;
    }

    /* ---------- CREATE ---------- */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> addProduct(
            @RequestParam String name,
            @RequestParam(required = false, defaultValue = "") String description,
            @RequestParam BigDecimal mrpPrice,
            @RequestParam(required = false) Integer offerPercent,
            @RequestParam(required = false) BigDecimal sellingPrice,
            @RequestParam(required = false) BigDecimal deliveryCharge,
            @RequestParam Integer stock,
            @RequestParam Long categoryId,
            @RequestParam(required = false) Boolean bestSeller,
            @RequestParam(required = false) String deliveryDetails,
            @RequestParam(required = false) String highlights,
            @RequestParam(required = false) String warrantyInfo,
            @RequestParam(required = false) String brand,
            @RequestParam(required = false) String countryOfOrigin,
            @RequestParam(required = false) String manufacturer,
            @RequestParam(required = false) String option1Name,
            @RequestParam(required = false) String option2Name,
            @RequestParam(required = false) String variantsJson,
            @RequestParam(required = false) String specsJson,
            @RequestParam(required = false) MultipartFile[] images,
            Authentication auth
    ) throws IOException {
        String cleanName = validateAndNormalizeProduct(name, mrpPrice, sellingPrice, deliveryCharge, stock);
        // Get shop
        Shop shop = shopRepo.findByOwner_Email(auth.getName())
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        // PLAN CHECK: ensure shop can add a product
        guard.checkProductLimit(shop);

        // Category (must belong to the same shop)
        Category category = categoryRepo.findById(categoryId)
                .orElseThrow(() -> new RuntimeException("Category not found"));
        if (category.getShop() == null || !category.getShop().getId().equals(shop.getId())) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN,
                    "Category does not belong to your shop"
            );
        }

        // 🔐 PRODUCT OFFER CHECK
        if (offerPercent != null) {
            featureGuard.checkFeature(shop, SubscriptionFeature.PRODUCT_OFFERS);
        }

        // 2️⃣ 🔥 OFFER → SELLING PRICE CALCULATION
        BigDecimal finalSellingPrice = MoneyCalculationService.resolveSellingPriceStatic(
                mrpPrice, sellingPrice, offerPercent
        );

        // Create product
        Product p = new Product();
        p.setName(cleanName);
        p.setDescription(description);
        p.setMrpPrice(mrpPrice);
        p.setOfferPercent(offerPercent);
        p.setSellingPrice(finalSellingPrice);
        p.setDeliveryCharge(deliveryCharge);
        p.setStock(stock);
        p.setCategory(category);
        p.setShop(shop);
        p.setBestSeller(bestSeller);
        p.setDeliveryDetails(deliveryDetails);
        p.setHighlights(highlights);
        p.setWarrantyInfo(warrantyInfo);
        p.setActive(true);
        productDetails.applyBasics(p, brand, countryOfOrigin, manufacturer);
        productDetails.applySpecifications(p, specsJson);
        productDetails.applyVariants(p, option1Name, option2Name, variantsJson, images == null ? 0 : images.length);


        // 5️⃣ PLAN RULES: Enable payment methods based on plan
        subscriptionRepository
                .findFirstByShopOrderByExpiryDateDesc(shop)
                .ifPresent(sub -> {
                    planConfig.applyPlanConfig(sub, sub.getPlan());

                    p.setAllowUpi(sub.getAllowUpi());
                    p.setAllowCod(sub.getAllowCod());
                });

        // 🔐 IMAGE LIMIT CHECK
        int maxImages = 1;

        if (featureGuard.hasFeature(shop, SubscriptionFeature.MULTI_IMAGE_5)) {
            maxImages = 5;
        } else if (featureGuard.hasFeature(shop, SubscriptionFeature.MULTI_IMAGE_3)) {
            maxImages = 3;
        }

        if (images != null && images.length > maxImages) {
            throw new RuntimeException(
                    "Your plan allows only " + maxImages + " images per product"
            );
        }

        // 6️⃣ Save product
        productRepo.save(p);



        if (images != null && images.length > 0) {
            int index = 0;
            for (MultipartFile file : images) {
                String url = fileStorageService.storeProductImage(file, shop.getPublicCode(), p.getId(), index);
                ProductImage img = new ProductImage();
                img.setProduct(p);
                img.setImageUrl(url);
                img.setOrderIndex(index);
                p.getImages().add(img);
                index++;
            }
        }


// Save again with image URL
        productRepo.save(p);

        return ResponseEntity.ok(ProductResponse.from(p, shop));

    }

    /* ---------- LIST ---------- */
    @GetMapping
    public ResponseEntity<?> list(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String search,
            Authentication auth
    ) {
        if (auth == null || !auth.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }

        // 1️⃣ Get the shop of the logged-in owner
        Shop shop = shopRepo.findByOwner_Email(auth.getName())
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        if (page != null || size != null) {
            int safePage = Math.max(0, page != null ? page : 0);
            int safeSize = Math.min(Math.max(1, size != null ? size : 10), 100);
            Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "id"));
            String cleanSearch = (search != null && !search.isBlank()) ? search.trim() : null;

            return ResponseEntity.ok(
                    productRepo.findOwnerProductsPaged(shop.getId(), categoryId, cleanSearch, pageable)
                            .map(product -> ProductResponse.from(product, shop))
            );
        }

        // 2️⃣ Fetch all products for this shop
        List<Product> products = productRepo.findByShopIdAndActiveTrue(shop.getId());

        // 3️⃣ Convert to ProductResponse DTOs (includes category info)
        return ResponseEntity.ok(
                products.stream()
                        .map(product -> ProductResponse.from(product, shop))
                        .toList()
        );
    }


    /* ---------- UPDATE ---------- */
    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> updateProduct(
            @PathVariable Long id,
            @RequestParam String name,
            @RequestParam(required = false, defaultValue = "") String description,
            @RequestParam BigDecimal mrpPrice,
            @RequestParam(required = false) Integer offerPercent,
            @RequestParam(required = false) BigDecimal sellingPrice,
            @RequestParam(required = false) BigDecimal deliveryCharge,
            @RequestParam Integer stock,
            @RequestParam Long categoryId,
            @RequestParam(required = false) Boolean bestSeller,
            @RequestParam(required = false) String deliveryDetails,
            @RequestParam(required = false) String highlights,
            @RequestParam(required = false) String warrantyInfo,
            @RequestParam(required = false) Boolean allowUpi,
            @RequestParam(required = false) Boolean allowCod,
            @RequestParam(required = false) String brand,
            @RequestParam(required = false) String countryOfOrigin,
            @RequestParam(required = false) String manufacturer,
            @RequestParam(required = false) String option1Name,
            @RequestParam(required = false) String option2Name,
            @RequestParam(required = false) String variantsJson,
            @RequestParam(required = false) String specsJson,

            // 🔥 Option 2 fields
            @RequestParam(required = false) Integer replaceIndex,
            @RequestParam(required = false) MultipartFile image,

            Authentication auth
    ) throws IOException {
        String cleanName = validateAndNormalizeProduct(name, mrpPrice, sellingPrice, deliveryCharge, stock);

        Shop shop = shopRepo.findByOwner_Email(auth.getName())
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        Subscription sub = subscriptionRepository
                .findFirstByShopOrderByExpiryDateDesc(shop)
                .orElseThrow(() -> new RuntimeException("No active subscription"));


        Product p = productRepo.findByIdAndShopId(id, shop.getId());
        if (p == null) {
            throw new RuntimeException("Product not found");
        }

        // ---- normal updates ----
        p.setName(cleanName);
        p.setDescription(description);
        p.setMrpPrice(mrpPrice);
        p.setOfferPercent(offerPercent);
        p.setDeliveryCharge(deliveryCharge);
        p.setStock(stock);
        p.setBestSeller(Boolean.TRUE.equals(bestSeller));
        p.setDeliveryDetails(deliveryDetails);
        p.setHighlights(highlights);
        p.setWarrantyInfo(warrantyInfo);
        productDetails.applyBasics(p, brand, countryOfOrigin, manufacturer);
        productDetails.applySpecifications(p, specsJson);
        productDetails.applyVariants(p, option1Name, option2Name, variantsJson, p.getImages().size());

        SubscriptionPlan plan = sub.getPlan();


        if (!plan.hasProductPaymentControl()
                && (allowUpi != null || allowCod != null)) {
            throw new RuntimeException(
                    "Your plan does not allow per-product payment settings"
            );
        }

        if (plan.hasProductPaymentControl()) {
            // Allowed plans (NOT FREE)
            if (allowUpi != null) {
                p.setAllowUpi(allowUpi);
            }
            if (allowCod != null) {
                p.setAllowCod(allowCod);
            }
        }

        if (offerPercent != null) {
            featureGuard.checkFeature(shop, SubscriptionFeature.PRODUCT_OFFERS);
        }

        // selling price
        BigDecimal finalSellingPrice = MoneyCalculationService.resolveSellingPriceStatic(
                mrpPrice, sellingPrice, offerPercent
        );

        p.setSellingPrice(finalSellingPrice);

        Category category = categoryRepo.findById(categoryId)
                .orElseThrow(() -> new RuntimeException("Category not found"));
        if (category.getShop() == null || !category.getShop().getId().equals(shop.getId())) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN,
                    "Category does not belong to your shop"
            );
        }
        p.setCategory(category);

        if (image != null) {

            int maxImages = 1;

            if (featureGuard.hasFeature(shop, SubscriptionFeature.MULTI_IMAGE_5)) {
                maxImages = 5;
            } else if (featureGuard.hasFeature(shop, SubscriptionFeature.MULTI_IMAGE_3)) {
                maxImages = 3;
            }

            // --------- REPLACE ---------
            if (replaceIndex != null) {

                ProductImage oldImage = p.getImages().stream()
                        .filter(img -> img.getOrderIndex() == replaceIndex)
                        .findFirst()
                        .orElseThrow(() -> new RuntimeException("Image not found"));

                fileStorageService.delete(oldImage.getImageUrl());

                String newUrl = fileStorageService.storeProductImage(
                        image,
                        shop.getPublicCode(),
                        p.getId(),
                        replaceIndex
                );

                oldImage.setImageUrl(newUrl);
            }

            // --------- ADD NEW ---------
            else {

                if (p.getImages().size() >= maxImages) {
                    throw new RuntimeException("Image limit reached for your plan");
                }

                int nextIndex = p.getImages().size();

                String newUrl = fileStorageService.storeProductImage(
                        image,
                        shop.getPublicCode(),
                        p.getId(),
                        nextIndex
                );

                ProductImage newImage = new ProductImage();
                newImage.setProduct(p);
                newImage.setImageUrl(newUrl);
                newImage.setOrderIndex(nextIndex);

                p.getImages().add(newImage);
            }
        }

        productRepo.save(p);
// ✅ RETURN DTO
        return ResponseEntity.ok(ProductResponse.from(p, shop));
    }



    /* ---------- ACTIVE ON / OFF ---------- */
    @PatchMapping("/{id}/status")
    public ResponseEntity<?> toggle(
            @PathVariable Long id,
            @RequestParam Boolean active,
            Authentication auth
    ) {
        Shop shop = shopRepo.findByOwner_Email(auth.getName()).orElseThrow();
        Product p = productRepo.findByIdAndShopId(id, shop.getId());
        if (p == null) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.NOT_FOUND,
                    "Product not found"
            );
        }
        p.setActive(active);
        productRepo.save(p);
        return ResponseEntity.ok(Map.of("message","Product status updated"));
    }

    /* ---------- DELETE ---------- */

    @Transactional
    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable Long id, Authentication auth) {

        Shop shop = shopRepo.findByOwner_Email(auth.getName())
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        Product product = productRepo.findByIdAndShopId(id, shop.getId());
        if (product == null) {
            throw new RuntimeException("Product not found");
        }

        // Check if product is in any order
        boolean hasOrders = orderItemRepository.existsByProduct_Id(product.getId());
        if (hasOrders) {
            // Soft delete: just mark as inactive
            product.setActive(false);
            productRepo.save(product);
            return ResponseEntity.ok(Map.of(
                    "message", "Product has orders, so it is marked as inactive"
            ));
        }

        // Delete reviews + product (safe)
        productRepo.delete(product);

        return ResponseEntity.ok(Map.of(
                "message", "Product and its reviews deleted successfully"
        ));
    }


}


