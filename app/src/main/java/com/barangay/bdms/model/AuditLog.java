package com.barangay.bdms.model;

import com.google.gson.annotations.SerializedName;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

public class AuditLog {
    @SerializedName("auditLogId")
    private UUID auditLogId;

    @SerializedName("performedBy")
    private UUID performedBy;

    @SerializedName("performedByName")
    private String performedByName;

    @SerializedName("performedByEmail")
    private String performedByEmail;

    @SerializedName("performedByRole")
    private String performedByRole;

    @SerializedName("action")
    private String action;

    @SerializedName("targetId")
    private UUID targetId;

    @SerializedName("details")
    private String details;

    @SerializedName("ipAddress")
    private String ipAddress;

    @SerializedName("userAgent")
    private String userAgent;

    @SerializedName("metadata")
    private Map<String, Object> metadata;

    @SerializedName("createdAt")
    private OffsetDateTime createdAt;

    public AuditLog() {
    }

    public AuditLog(UUID auditLogId, UUID performedBy, String action,
                    UUID targetId, String details) {
        this.auditLogId = auditLogId;
        this.performedBy = performedBy;
        this.action = action;
        this.targetId = targetId;
        this.details = details;
        this.createdAt = OffsetDateTime.now();
    }

    public String describeAction() {
        String actor = (performedByName != null && !performedByName.trim().isEmpty())
                ? performedByName
                : (performedBy != null ? performedBy.toString() : "Unknown");
        String target = targetId != null ? targetId.toString() : "N/A";
        return action + " on " + target + " by " + actor;
    }

    public UUID getAuditLogId() { return auditLogId; }
    public UUID getPerformedBy() { return performedBy; }
    public String getPerformedByName() { return performedByName; }
    public String getPerformedByEmail() { return performedByEmail; }
    public String getPerformedByRole() { return performedByRole; }
    public String getAction() { return action; }
    public UUID getTargetId() { return targetId; }
    public String getDetails() { return details; }
    public String getIpAddress() { return ipAddress; }
    public String getUserAgent() { return userAgent; }
    public Map<String, Object> getMetadata() { return metadata; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
