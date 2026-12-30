package com.synix.uwait_backend.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One line of an order the customer wants to return: the order item and how many of it. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ReturnItemSelection {
    private Long itemId;
    private Integer quantity;
}
