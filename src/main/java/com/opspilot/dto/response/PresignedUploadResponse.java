package com.opspilot.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

public record PresignedUploadResponse(
        @Schema(description = "Attachment identifier, used to confirm the upload")
        UUID attachmentId,

        @Schema(
                description = "Object key in the storage bucket",
                example = "tickets/3fa85f64-5717-4562-b3fc-2c963f66afa6/attachments/8d8f24c0-51bd-4f9e-9393-366bd1ab9814"
        )
        String storageKey,

        @Schema(
                description = "Presigned URL for a PUT upload, valid for 10 minutes. "
                        + "The request must use the Content-Type informed when requesting the upload"
        )
        String uploadUrl
) {
}
