package com.barangay.bdms.model;

import com.google.gson.annotations.SerializedName;

/**
 * One-time response wrapper for POST /api/residents/walk-in.
 * temporaryPassword is displayed once on the Credential Slip and never persisted.
 */
public class WalkInRegistrationResponse {
    @SerializedName("user")
    private Profile user;

    @SerializedName("temporaryPassword")
    private String temporaryPassword;

    public WalkInRegistrationResponse() {
    }

    public Profile getUser() { return user; }
    public String getTemporaryPassword() { return temporaryPassword; }
}
