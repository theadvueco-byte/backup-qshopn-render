package com.synix.uwait_backend.dto.ownerorder;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class OrderTimelineEventResponse {
    private String eventType;
    private String title;
    private String description;
    private String actor;
    private LocalDateTime createdAt;
}

