package com.opspilot.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record RequestUploadAttachmentRequest(
        @NotBlank
        @Size(max = 255)
        @Schema(description = "Original file name", example = "error-screenshot.png")
        String originalFilename,

        @NotBlank
        @Size(max = 100)
        @Schema(
                description = "File MIME type. The upload must be sent with this same Content-Type",
                example = "image/png"
        )
        String contentType,

        @NotNull
        @Positive
        @Schema(description = "File size in bytes", example = "204800")
        Long sizeBytes
) {
}
