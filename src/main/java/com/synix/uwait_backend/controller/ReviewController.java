package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.model.Product;
import com.synix.uwait_backend.model.ProductReview;
import com.synix.uwait_backend.repository.ProductRepository;
import com.synix.uwait_backend.repository.ProductReviewRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/reviews")
@RequiredArgsConstructor
public class ReviewController {

    private final ProductRepository productRepo;
    private final ProductReviewRepository reviewRepo;

    private String sanitizeText(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("<[^>]*>", "").trim();
    }

    @PostMapping("/{productId}")
    public ResponseEntity<?> addReview(
            @PathVariable Long productId,
            @Valid @RequestBody ProductReview review
    ) {
        Product p = productRepo.findById(productId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found"));

        if (!p.isActive() || p.getShop() == null || !p.getShop().isActive()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Product is not available for reviews");
        }

        String cleanName = sanitizeText(review.getCustomerName());
        String cleanComment = sanitizeText(review.getComment());
        if (cleanName.isEmpty() || cleanComment.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Customer name and review comment are required");
        }

        if (reviewRepo.existsByProductIdAndCustomerNameIgnoreCaseAndCommentIgnoreCase(
                productId, cleanName, cleanComment)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Duplicate review already submitted");
        }

        review.setCustomerName(cleanName);
        review.setComment(cleanComment);
        review.setProduct(p);
        review.setShop(p.getShop());
        ProductReview saved = reviewRepo.save(review);
        return ResponseEntity.ok(Map.of("message", "Review added", "id", saved.getId() != null ? saved.getId() : 0L));
    }

    @GetMapping("/{productId}")
    public ResponseEntity<List<ProductReview>> getReviews(@PathVariable Long productId) {
        Product p = productRepo.findById(productId)
                .orElseThrow(() -> new RuntimeException("Product not found"));

        List<ProductReview> reviews = reviewRepo.findByProductId(productId);
        return ResponseEntity.ok(reviews);
    }
}

