package com.synix.uwait_backend.dto;

import com.synix.uwait_backend.model.supports.TicketTarget;
import com.synix.uwait_backend.model.supports.TicketType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SupportTicketRequest {

    private Long orderId;      // optional

    @NotBlank(message = "Email is required")
    @Email(message = "Invalid email format")
    private String email;

    @NotBlank(message = "Name is required")
    private String name;

    @NotNull(message = "Ticket type is required")
    private TicketType type;

    @NotNull(message = "Ticket target is required")
    private TicketTarget target;

    @NotBlank(message = "Message is required")
    private String message;
}

