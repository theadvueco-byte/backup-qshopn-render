package com.synix.uwait_backend.controller.supports;

import com.synix.uwait_backend.dto.TicketResponseRequest;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.model.supports.OwnerSupportTicketRequest;
import com.synix.uwait_backend.model.supports.SupportTicket;
import com.synix.uwait_backend.repository.ShopRepository;
import com.synix.uwait_backend.repository.SupportTicketRepository;
import com.synix.uwait_backend.service.SupportTicketService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.Map;

@RestController
@RequestMapping("/api/owner/support")
@RequiredArgsConstructor
public class OwnerSupportController {

    private final SupportTicketService service;
    private final ShopRepository shopRepo;
    private final SupportTicketRepository ticketRepo;

    private Shop resolveOwnerShop(Authentication auth) {
        if (auth == null || !auth.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        return shopRepo.findByOwner_Email(auth.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Shop not found"));
    }

    private void requireOwnerTicket(Long ticketId, Authentication auth) {
        Shop ownerShop = resolveOwnerShop(auth);
        SupportTicket ticket = ticketRepo.findById(ticketId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket not found"));
        if (ticket.getShop() == null || !ticket.getShop().getId().equals(ownerShop.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Unauthorized access to another shop's ticket");
        }
    }

    //list all tickets for a shop
    @GetMapping("/{shopId}")
    public ResponseEntity<?> list(@PathVariable String shopId, Authentication auth) {
        Shop ownerShop = resolveOwnerShop(auth);
        if (!ownerShop.getPublicCode().equalsIgnoreCase(shopId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Unauthorized access to another shop's tickets");
        }
        return ResponseEntity.ok(service.getOwnerTickets(ownerShop.getPublicCode()));
    }

    //customer support ticket response by owner
    @PatchMapping("/{id}/respond")
    public ResponseEntity<?> respond(
            @PathVariable Long id,
            @RequestBody TicketResponseRequest req,
            Authentication auth
    ) throws IOException {
        requireOwnerTicket(id, auth);
        service.respondToTicket(id, req);
        return ResponseEntity.ok(Map.of("message", "Response sent"));
    }

    //raise ticket as owner to admin
    @PostMapping("/raise")
    public SupportTicket raiseTicket(
            Authentication authentication,
            @RequestBody OwnerSupportTicketRequest request
    ) throws IOException {
        String ownerEmail = authentication.getName();
        return service.raiseOwnerTicket(ownerEmail, request);
    }

    // Approve Refund/Cancel request
    @PatchMapping("/{id}/approve")
    public ResponseEntity<?> approveRequest(
            @PathVariable Long id,
            @RequestBody String responseMessage,
            Authentication auth
    ) throws IOException {
        requireOwnerTicket(id, auth);
        service.processRequest(id, true, responseMessage);
        return ResponseEntity.ok(Map.of(
                "message", "Request approved"
        ));
    }

    // Reject Refund/Cancel request
    @PatchMapping("/{id}/reject")
    public ResponseEntity<?> rejectRequest(
            @PathVariable Long id,
            @RequestParam String responseMessage,
            Authentication auth
    ) throws IOException {
        requireOwnerTicket(id, auth);
        service.processRequest(id, false, responseMessage);
        return ResponseEntity.ok(Map.of(
                "message", "Request rejected"
        ));
    }
}
