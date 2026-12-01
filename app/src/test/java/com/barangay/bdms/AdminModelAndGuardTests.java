package com.barangay.bdms;

import com.barangay.bdms.model.AuditLog;
import com.barangay.bdms.model.CertificateTemplate;
import com.barangay.bdms.model.Notification;
import com.barangay.bdms.model.Purok;
import com.barangay.bdms.ui.staff.AdminGuard;

import org.junit.Test;

import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests for Member 3 Admin models and role-gating helper logic.
 */
public class AdminModelAndGuardTests {

    @Test
    public void adminGuard_isAdminRole_matchesAdminCaseInsensitivelyOnly() {
        assertTrue(AdminGuard.isAdminRole("admin"));
        assertTrue(AdminGuard.isAdminRole("ADMIN"));
        assertTrue(AdminGuard.isAdminRole(" admin "));
        assertFalse(AdminGuard.isAdminRole("staff"));
        assertFalse(AdminGuard.isAdminRole("resident"));
        assertFalse(AdminGuard.isAdminRole(""));
        assertFalse(AdminGuard.isAdminRole(null));
    }

    @Test
    public void certificateTemplate_isConfigured_requiresBothSealAndSignature() {
        CertificateTemplate incompleteNoSig = new CertificateTemplate(
                UUID.randomUUID(),
                "Barangay Clearance",
                "uploads/templates/seal.png",
                null,
                "Hon. Juan Santos",
                "Punong Barangay"
        );
        assertFalse(incompleteNoSig.isConfigured());

        CertificateTemplate incompleteBlankSeal = new CertificateTemplate(
                UUID.randomUUID(),
                "Barangay Clearance",
                "   ",
                "uploads/templates/sig.png",
                "Hon. Juan Santos",
                "Punong Barangay"
        );
        assertFalse(incompleteBlankSeal.isConfigured());

        CertificateTemplate configured = new CertificateTemplate(
                UUID.randomUUID(),
                "Barangay Clearance",
                "uploads/templates/seal.png",
                "uploads/templates/sig.png",
                "Hon. Juan Santos",
                "Punong Barangay"
        );
        assertTrue(configured.isConfigured());
        assertEquals("uploads/templates/seal.png", configured.getSealUrl());
        assertEquals("uploads/templates/sig.png", configured.getSignatureUrl());
    }

    @Test
    public void auditLog_describeAction_includesActionTargetAndActor() {
        UUID actorId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        AuditLog log = new AuditLog(
                UUID.randomUUID(),
                actorId,
                "USER_ROLE_CHANGED",
                targetId,
                "Changed role from resident to staff"
        );
        assertNotNull(log.getCreatedAt());
        assertTrue(log.describeAction().contains("USER_ROLE_CHANGED"));
        assertTrue(log.describeAction().contains(targetId.toString()));
        assertTrue(log.describeAction().contains(actorId.toString()));
    }

    @Test
    public void purokAndNotification_constructWithExpectedDefaults() {
        Purok purok = new Purok("Purok 6", "Hillside zone");
        assertEquals("Purok 6", purok.getName());
        assertEquals("Hillside zone", purok.getDescription());

        Notification notif = new Notification(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Certificate Ready",
                "Your clearance is ready for pickup.",
                "request_update"
        );
        assertEquals("pending", notif.getDeliveryStatus());
        assertEquals(0, notif.getDeliveryAttempts());
        assertFalse(notif.isRead());
    }
}
