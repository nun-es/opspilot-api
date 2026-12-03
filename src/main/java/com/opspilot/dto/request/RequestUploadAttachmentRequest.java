package com.opspilot.dto.request;

public record RequestUploadAttachmentRequest(
        String originalFilename,
        String contentType,
        Long sizeBytes
) {}
