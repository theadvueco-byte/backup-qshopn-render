package com.synix.uwait_backend.service;

import com.synix.uwait_backend.exception.ResourceNotFoundException;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.repository.ShopRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

/**
 * Centralized multi-tenant shop resolution and ownership verification.
 * Always derives the shop from the authenticated principal, never from client-supplied IDs.
 */
@Service
@RequiredArgsConstructor
public class ShopAuthorizationService {

    private final ShopRepository shopRepo;

    @Transactional(readOnly = true)
    public Shop requireOwnedShop(Authentication auth) {
        if (auth == null || !auth.isAuthenticated() || auth.getName() == null || auth.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        return requireOwnedShop(auth.getName());
    }

    @Transactional(readOnly = true)
    public Shop requireOwnedShop(String ownerEmail) {
        if (ownerEmail == null || ownerEmail.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        return shopRepo.findByOwner_Email(ownerEmail)
                .orElseThrow(() -> new ResourceNotFoundException("Shop not found"));
    }

    @Transactional(readOnly = true)
    public UUID requireOwnedShopId(Authentication auth) {
        return requireOwnedShop(auth).getId();
    }

    public void assertSameShop(Shop entityShop, Shop ownerShop, String resourceName) {
        if (entityShop == null || ownerShop == null || entityShop.getId() == null || !entityShop.getId().equals(ownerShop.getId())) {
            throw new AccessDeniedException("You do not have permission to access this " + resourceName);
        }
    }
}

