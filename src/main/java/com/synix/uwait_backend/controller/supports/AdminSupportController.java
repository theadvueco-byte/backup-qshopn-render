package com.synix.uwait_backend.controller.supports;

import com.synix.uwait_backend.dto.TicketResponseRequest;
import com.synix.uwait_backend.model.supports.ContactQuery;
import com.synix.uwait_backend.repository.ContactQueryRepository;
import com.synix.uwait_backend.service.SupportTicketService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/support")
@RequiredArgsConstructor
public class AdminSupportController {

    private final SupportTicketService service;

    @Autowired(required = false)
    private ContactQueryRepository contactQueryRepo;

    @GetMapping
    public ResponseEntity<?> list() {
        return ResponseEntity.ok(service.getAdminTickets());
    }

    @PatchMapping("/{id}/respond")
    public ResponseEntity<?> respond(
            @PathVariable Long id,
            @RequestBody TicketResponseRequest req
    ) throws IOException {
        service.respondToTicket(id, req);
        return ResponseEntity.ok(Map.of("message", "Ticket updated"));
    }

    @GetMapping("/contacts")
    public ResponseEntity<List<ContactQuery>> listContactQueries() {
        if (contactQueryRepo == null) {
            return ResponseEntity.ok(List.of());
        }
        return ResponseEntity.ok(contactQueryRepo.findAllByOrderByCreatedAtDesc());
    }

    @PatchMapping("/contacts/{id}")
    public ResponseEntity<?> updateContactQueryStatus(
            @PathVariable Long id,
            @RequestBody Map<String, String> body
    ) {
        if (contactQueryRepo == null) {
            return ResponseEntity.notFound().build();
        }
        ContactQuery query = contactQueryRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Contact query not found"));
        String status = body != null ? body.getOrDefault("status", "CONTACTED").trim().toUpperCase() : "CONTACTED";
        if (!List.of("NEW", "CONTACTED", "RESOLVED").contains(status)) {
            throw new IllegalArgumentException("Invalid status: " + status);
        }
        query.setStatus(status);
        return ResponseEntity.ok(contactQueryRepo.save(query));
    }
}

