package com.synix.uwait_backend.dto;

import com.synix.uwait_backend.model.supports.TicketTarget;
import com.synix.uwait_backend.model.supports.TicketType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SupportTicketRequest {

    private Long orderId;      // optional (needed for a refund request)

    // The order number the customer sees, like 2026-12-00003. It can be used instead of the order id.
    @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{5}$", message = "Order number must look like 2026-12-00001")
    private String orderNumber;

    @NotBlank(message = "Email is required")
    @Size(max = 150, message = "Email must not exceed 150 characters")
    @Pattern(regexp = RegisterRequest.EMAIL_REGEX, message = "Invalid email format")
    private String email;

    @NotBlank(message = "Name is required")
    @Size(min = 2, max = 60, message = "Name must be 2 to 60 characters")
    private String name;

    @NotNull(message = "Ticket type is required")
    private TicketType type;

    @NotNull(message = "Ticket target is required")
    private TicketTarget target;

    @NotBlank(message = "Message is required")
    @Size(min = 10, max = 2000, message = "Message must be 10 to 2000 characters")
    private String message;

    // outer spaces are not part of the value
    public void setEmail(String email) {
        this.email = email == null ? null : email.trim();
    }

    public void setName(String name) {
        this.name = name == null ? null : name.trim();
    }

    public void setMessage(String message) {
        this.message = message == null ? null : message.trim();
    }
}
