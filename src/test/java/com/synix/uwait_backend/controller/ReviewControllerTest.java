package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.model.Product;
import com.synix.uwait_backend.model.ProductReview;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.repository.ProductRepository;
import com.synix.uwait_backend.repository.ProductReviewRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReviewControllerTest {

    @Mock private ProductRepository productRepo;
    @Mock private ProductReviewRepository reviewRepo;
    @InjectMocks private ReviewController controller;

    @Test
    void rejectsBlankOrScriptOnlyReviews() {
        Shop shop = new Shop();
        shop.setActive(true);
        Product product = new Product();
        product.setId(1L);
        product.setActive(true);
        product.setShop(shop);

        when(productRepo.findById(1L)).thenReturn(Optional.of(product));

        ProductReview scriptOnly = new ProductReview();
        scriptOnly.setCustomerName("   ");
        scriptOnly.setComment("<script>alert(1)</script>");
        scriptOnly.setRating(5);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.addReview(1L, scriptOnly));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        verify(reviewRepo, never()).save(any());
    }

    @Test
    void stripsHtmlTagsAndBlocksDuplicateReviews() {
        Shop shop = new Shop();
        shop.setActive(true);
        Product product = new Product();
        product.setId(1L);
        product.setActive(true);
        product.setShop(shop);

        when(productRepo.findById(1L)).thenReturn(Optional.of(product));
        when(reviewRepo.existsByProductIdAndCustomerNameIgnoreCaseAndCommentIgnoreCase(
                1L, "QA Tester", "xGreat product"))
                .thenReturn(false)
                .thenReturn(true);
        when(reviewRepo.save(any(ProductReview.class))).thenAnswer(inv -> {
            ProductReview r = inv.getArgument(0);
            r.setId(10L);
            return r;
        });

        ProductReview review = new ProductReview();
        review.setCustomerName("  <b>QA Tester</b>  ");
        review.setComment("  <script>x</script>Great product  ");
        review.setRating(4);

        ResponseEntity<?> res = controller.addReview(1L, review);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertEquals("QA Tester", review.getCustomerName());
        assertEquals("xGreat product", review.getComment());

        ResponseStatusException dupEx = assertThrows(ResponseStatusException.class,
                () -> controller.addReview(1L, review));
        assertEquals(HttpStatus.CONFLICT, dupEx.getStatusCode());
    }

    @Test
    void rejectsInactiveProductReviews() {
        Shop shop = new Shop();
        shop.setActive(true);
        Product inactive = new Product();
        inactive.setId(2L);
        inactive.setActive(false);
        inactive.setShop(shop);

        when(productRepo.findById(2L)).thenReturn(Optional.of(inactive));

        ProductReview review = new ProductReview();
        review.setCustomerName("Alice");
        review.setComment("Nice");
        review.setRating(5);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.addReview(2L, review));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }
}

