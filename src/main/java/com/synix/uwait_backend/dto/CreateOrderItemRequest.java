package com.synix.uwait_backend.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
public class CreateOrderItemRequest {
    private Long productId;
    /** The chosen variant (size, colour...). Required when the product has variants. */
    private Long variantId;
    private String productName;
    private BigDecimal price;
    private int quantity;
}
