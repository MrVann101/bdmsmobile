package com.barangay.bdms.model;

import com.google.gson.annotations.SerializedName;

import java.time.OffsetDateTime;

public class Purok {
    @SerializedName("name")
    private String name;

    @SerializedName("description")
    private String description;

    @SerializedName("createdAt")
    private OffsetDateTime createdAt;

    public Purok() {
    }

    public Purok(String name, String description) {
        this.name = name;
        this.description = description;
    }

    public String getName() { return name; }
    public String getDescription() { return description; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
