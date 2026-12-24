package com.synix.uwait_backend.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
public class PromoValidateRequest {
    private String code;
    private BigDecimal subTotal;
    private String customerEmail;
}

