package com.barangay.bdms.model;

import com.google.gson.annotations.SerializedName;

/**
 * Response payload from POST /api/admin/users returning the created user
 * and a one-time temporary password for the Credential Slip.
 */
public class AdminUserCreateResponse {
    @SerializedName("user")
    private Profile user;

    @SerializedName("temporaryPassword")
    private String temporaryPassword;

    public AdminUserCreateResponse() {
    }

    public Profile getUser() {
        return user;
    }

    public String getTemporaryPassword() {
        return temporaryPassword;
    }
}
