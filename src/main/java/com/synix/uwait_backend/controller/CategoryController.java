package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.model.Category;
import com.synix.uwait_backend.model.Product;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.repository.CategoryRepository;
import com.synix.uwait_backend.repository.ProductRepository;
import com.synix.uwait_backend.repository.ShopRepository;
import com.synix.uwait_backend.service.SubscriptionGuardService;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/owner/categories")
@RequiredArgsConstructor
public class CategoryController {

    private final CategoryRepository categoryRepo;
    private final ShopRepository shopRepo;
    private final SubscriptionGuardService guard;
    private final ProductRepository productRepository;


    private String validateAndNormalizeCategoryName(String rawName, Shop shop, Long excludeId) {
        String cleanName = rawName == null ? "" : rawName.trim();
        if (cleanName.isEmpty()) {
            throw new IllegalArgumentException("Category name is required");
        }
        if (!cleanName.matches(".*[\\p{L}0-9].*")) {
            throw new IllegalArgumentException("Category name must contain letters or numbers");
        }
        boolean duplicate = categoryRepo.findByShopId(shop.getId()).stream()
                .anyMatch(c -> (excludeId == null || !excludeId.equals(c.getId()))
                        && c.getName() != null
                        && c.getName().trim().equalsIgnoreCase(cleanName));
        if (duplicate) {
            throw new IllegalArgumentException("Category already exists");
        }
        return cleanName;
    }

    @PostMapping
    public Category create(@RequestBody Category c, Authentication auth) {
        Shop shop = shopRepo.findByOwner_Email(auth.getName()).orElseThrow();

        // PLAN CHECK
        guard.checkCategoryLimit(shop);

        c.setName(validateAndNormalizeCategoryName(c.getName(), shop, null));
        c.setShop(shop);
        return categoryRepo.save(c);
    }

    @PutMapping("/{id}")
    public Category update(
            @PathVariable Long id,
            @RequestBody Category updated,
            Authentication auth) {

        Shop shop = shopRepo.findByOwner_Email(auth.getName())
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        Category existing = categoryRepo.findById(id)
                .orElseThrow(() -> new RuntimeException("Category not found"));

        // Ownership check (VERY IMPORTANT)
        if (!existing.getShop().getId().equals(shop.getId())) {
            throw new RuntimeException("Unauthorized access");
        }

        existing.setName(validateAndNormalizeCategoryName(updated.getName(), shop, existing.getId()));
        return categoryRepo.save(existing);
    }



    @GetMapping
    public ResponseEntity<?> list(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String search,
            Authentication auth
    ) {
        if (auth == null || !auth.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }

        Shop shop = shopRepo.findByOwner_Email(auth.getName()).orElseThrow();

        if (page != null || size != null) {
            int safePage = Math.max(0, page != null ? page : 0);
            int safeSize = Math.min(Math.max(1, size != null ? size : 10), 100);
            Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "id"));
            String cleanSearch = (search != null && !search.isBlank()) ? search.trim() : null;

            return ResponseEntity.ok(
                    categoryRepo.findOwnerCategoriesPaged(shop.getId(), cleanSearch, pageable)
                            .map(c -> {
                                if (c.getCreatedAt() == null) {
                                    c.setCreatedAt(java.time.LocalDateTime.now(java.time.ZoneId.of("Asia/Kolkata")));
                                }
                                return c;
                            })
            );
        }

        List<Category> list = categoryRepo.findByShopId(shop.getId());
        list.forEach(c -> {
            if (c.getCreatedAt() == null) {
                c.setCreatedAt(java.time.LocalDateTime.now(java.time.ZoneId.of("Asia/Kolkata")));
            }
        });
        return ResponseEntity.ok(list);
    }

    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<?> delete(
            @PathVariable Long id,
            Authentication auth) {

        Shop shop = shopRepo.findByOwner_Email(auth.getName())
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        Category category = categoryRepo.findById(id)
                .orElseThrow(() -> new RuntimeException("Category not found"));

        // Ownership check
        if (!category.getShop().getId().equals(shop.getId())) {
            throw new RuntimeException("Unauthorized access");
        }

        if (productRepository.existsByCategory_IdAndActiveTrue(id)) {
            throw new RuntimeException("Cannot delete category with active products");
        }

        // Get any inactive/soft-deleted products linked to this category
        List<Product> products = productRepository.findByCategory_Id(id);

        // Unlink category from all products
        products.forEach(p -> p.setCategory(null));
        productRepository.saveAll(products);

        // Now delete the category
        categoryRepo.delete(category);

        return ResponseEntity.ok(
                Map.of("message", "Category deleted successfully, products unlinked")
        );
    }


}
