package com.synix.uwait_backend.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class CreateOrderRequest {
    @NotBlank(message = "Customer name is required")
    private String customerName;

    @NotBlank(message = "Customer phone is required")
    private String customerPhone;

    @Email(message = "Invalid customer email")
    private String customerEmail;

    @NotBlank(message = "Delivery address is required")
    @Size(max = 300, message = "Delivery address must be at most 300 characters")
    private String deliveryAddress;

    @Size(max = 10, message = "Invalid pincode")
    private String pincode;

    private Boolean payLater;

    @NotEmpty(message = "Order must contain at least one item")
    @Valid
    private List<CreateOrderItemRequest> items;

    private String couponCode;

    private String giftCardCode;
}
