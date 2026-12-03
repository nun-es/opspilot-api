package com.opspilot.dto.response;

import java.util.UUID;

public record PresignedUploadResponse(
        UUID attachmentId,
        String storageKey,
        String uploadUrl
) {}
