package com.synix.uwait_backend.dto;

import lombok.Getter;
import java.util.List;
import lombok.Setter;

@Getter
@Setter
public class CancelOrderRequest {
    private String email;
    private String reason;
    /** only for a return: the items (and how many) to send back; empty means the whole order */
    private List<ReturnItemSelection> items;
}

