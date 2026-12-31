package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.controller.supports.PublicSupportController;
import com.synix.uwait_backend.dto.ContactRequest;
import com.synix.uwait_backend.model.NotificationSourceType;
import com.synix.uwait_backend.service.AdminNotificationService;
import com.synix.uwait_backend.service.EmailNotificationService;
import com.synix.uwait_backend.service.SupportTicketService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class PublicSupportControllerTest {

    @Mock private SupportTicketService supportTicketService;
    @Mock private EmailNotificationService emailNotificationService;
    @Mock private AdminNotificationService adminNotificationService;

    @InjectMocks private PublicSupportController controller;

    @Test
    void contactSendsEmailToConfiguredAdminAndCreatesAdminNotification() {
        ReflectionTestUtils.setField(controller, "adminEmail", "custom-admin@qshopn.com");

        ContactRequest req = new ContactRequest();
        req.setPhone("+919876543210");
        req.setMessage("Need help setting up my shop");

        MockHttpServletRequest http = new MockHttpServletRequest();
        http.setRemoteAddr("10.10.10.10");

        ResponseEntity<?> res = controller.contact(req, http);
        assertEquals(200, res.getStatusCode().value());

        verify(emailNotificationService).sendMail(
                eq("custom-admin@qshopn.com"),
                eq("Contact Request from +919876543210"),
                eq("Need help setting up my shop")
        );
        verify(adminNotificationService).notifyAllAdmins(
                eq("New Landing Page Contact Request"),
                contains("+919876543210"),
                eq(NotificationSourceType.SYSTEM)
        );
    }
}

