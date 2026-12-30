package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.dto.ownerorder.OwnerOrderSummaryResponse;
import com.synix.uwait_backend.model.OrderStatus;
import com.synix.uwait_backend.model.PaymentMode;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.repository.OrderRepository;
import com.synix.uwait_backend.repository.ShopRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class OwnerOrderControllerWebMvcTest {

    @Autowired private MockMvc mockMvc;

    @MockBean private OrderRepository orderRepo;
    @MockBean private ShopRepository shopRepo;

    @Test
    void unauthenticatedRequestToOwnerOrdersPagedReturns401() throws Exception {
        mockMvc.perform(get("/owner/orders/paged"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Unauthorized"));
    }

    @Test
    @WithMockUser(username = "admin@qshopn.com", roles = {"ADMIN"})
    void nonClientRoleIsForbiddenFromOwnerOrdersPaged() throws Exception {
        mockMvc.perform(get("/owner/orders/paged"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("Forbidden"));
    }

    @Test
    @WithMockUser(username = "owner@qshopn.com", roles = {"CLIENT"})
    void clientRoleCanFetchPagedOrdersScopedToOwnedShop() throws Exception {
        Shop shop = new Shop();
        shop.setId(UUID.randomUUID());

        OwnerOrderSummaryResponse row = new OwnerOrderSummaryResponse(
                10L, "2026-12-00010", "Customer One", "9876543210",
                PaymentMode.UPI, OrderStatus.NEW, BigDecimal.valueOf(350), LocalDateTime.now()
        );

        when(shopRepo.findByOwner_Email("owner@qshopn.com")).thenReturn(Optional.of(shop));
        when(orderRepo.findOwnerOrdersPaged(eq(shop.getId()), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(row), PageRequest.of(0, 10), 1));

        mockMvc.perform(get("/owner/orders/paged?page=0&size=10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].orderNumber").value("2026-12-00010"))
                .andExpect(jsonPath("$.totalElements").value(1));
    }
}
