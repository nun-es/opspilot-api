package com.opspilot.dto.request;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class UpdateProfileRequest {
    @NotBlank
    @Size(max = 150)
    private String name;
    private boolean hasUnknownFields;

    public String name() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    @JsonAnySetter
    public void rejectUnknownField(String field, Object ignored) {
        hasUnknownFields = true;
    }

    @AssertTrue(message = "Profile requests may contain only name")
    public boolean isAllowedFieldsOnly() {
        return !hasUnknownFields;
    }
}
