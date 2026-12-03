package com.opspilot.controller;

import com.opspilot.dto.request.RequestUploadAttachmentRequest;
import com.opspilot.dto.response.PresignedUploadResponse;
import com.opspilot.dto.response.TicketAttachmentResponse;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.TicketAttachmentService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tickets/{ticketId}/attachments")
public class TicketAttachmentController {

    private final TicketAttachmentService attachmentService;

    public TicketAttachmentController(
            TicketAttachmentService attachmentService
    ) {
        this.attachmentService = attachmentService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PresignedUploadResponse requestUpload(
            @PathVariable UUID ticketId,
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody RequestUploadAttachmentRequest request
    ) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        return attachmentService.requestUpload(
                ticketId,
                tenantId,
                request
        );
    }

    @PostMapping("/{attachmentId}/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirmUpload(
            @PathVariable UUID ticketId,
            @PathVariable UUID attachmentId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        attachmentService.confirmUpload(
                attachmentId,
                tenantId
        );
    }

    @GetMapping
    public List<TicketAttachmentResponse> listAttachments(
            @PathVariable UUID ticketId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID tenantId = CurrentUser.getTenantId(jwt);

        return attachmentService.listAttachments(
                ticketId,
                tenantId
        );
    }
}