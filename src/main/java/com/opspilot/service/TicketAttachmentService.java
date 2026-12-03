
package com.opspilot.service;

import com.opspilot.dto.request.RequestUploadAttachmentRequest;
import com.opspilot.dto.response.PresignedUploadResponse;
import com.opspilot.dto.response.TicketAttachmentResponse;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketAttachment;
import com.opspilot.enums.AttachmentStatus;
import com.opspilot.repository.TicketRepository;
import com.opspilot.repository.TicketAttachmentRepository;
import com.opspilot.storage.s3.S3StorageService;

import jakarta.persistence.EntityNotFoundException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;

import java.util.List;
import java.util.UUID;

@Service
public class TicketAttachmentService {

    private final TicketRepository ticketRepository;
    private final TicketAttachmentRepository attachmentRepository;
    private final S3StorageService s3StorageService;

    public TicketAttachmentService(
            TicketRepository ticketRepository,
            TicketAttachmentRepository attachmentRepository,
            S3StorageService s3StorageService
    ) {
        this.ticketRepository = ticketRepository;
        this.attachmentRepository = attachmentRepository;
        this.s3StorageService = s3StorageService;
    }

    @Transactional
    public PresignedUploadResponse requestUpload(
            UUID ticketId,
            UUID tenantId,
            RequestUploadAttachmentRequest request
    ) {
        if (request.originalFilename() == null || request.originalFilename().isBlank()) {
            throw new IllegalArgumentException("Filename is required");
        }

        if (request.contentType() == null || request.contentType().isBlank()) {
            throw new IllegalArgumentException("Content type is required");
        }

        if (request.sizeBytes() == null || request.sizeBytes() <= 0) {
            throw new IllegalArgumentException("File size must be greater than zero");
        }

        Ticket ticket = ticketRepository
                .findByIdAndTenant_Id(ticketId, tenantId)
                .orElseThrow(() ->
                        new EntityNotFoundException("Ticket not found")
                );

        S3StorageService.PresignedUpload presignedUpload =
                s3StorageService.generateUploadUrl(ticketId, request.contentType());

        TicketAttachment attachment = TicketAttachment.builder()
                .ticket(ticket)
                .originalFilename(request.originalFilename().trim())
                .storageKey(presignedUpload.storageKey())
                .contentType(request.contentType())
                .sizeBytes(request.sizeBytes())
                .status(AttachmentStatus.PENDING_UPLOAD)
                .build();

        TicketAttachment savedAttachment =
                attachmentRepository.save(attachment);

        return new PresignedUploadResponse(
                savedAttachment.getId(),
                presignedUpload.storageKey(),
                presignedUpload.uploadUrl()
        );
    }

    @Transactional
    public void confirmUpload(
            UUID attachmentId,
            UUID tenantId
    ) {
        TicketAttachment attachment = attachmentRepository
                .findByIdAndTicket_Tenant_Id(attachmentId, tenantId)
                .orElseThrow(() ->
                        new EntityNotFoundException("Attachment not found")
                );

        if (attachment.getStatus() != AttachmentStatus.PENDING_UPLOAD) {
            throw new IllegalStateException(
                    "Attachment is not awaiting upload confirmation"
            );
        }

        HeadObjectResponse metadata = s3StorageService
                .getObjectMetadata(attachment.getStorageKey());

        if (!metadata.contentLength().equals(attachment.getSizeBytes())) {
            throw new IllegalStateException("Uploaded file size does not match");
        }

        if (!metadata.contentType().equals(attachment.getContentType())) {
            throw new IllegalStateException("Uploaded file content type does not match");
        }

        attachment.setStatus(AttachmentStatus.UPLOADED);
    }

    @Transactional(readOnly = true)
    public List<TicketAttachmentResponse> listAttachments(
            UUID ticketId,
            UUID tenantId
    ) {
        ticketRepository.findByIdAndTenant_Id(ticketId, tenantId)
                .orElseThrow(() ->
                        new EntityNotFoundException("Ticket not found")
                );

        return attachmentRepository
                .findAllByTicket_IdAndTicket_Tenant_Id(ticketId, tenantId)
                .stream()
                .map(attachment -> new TicketAttachmentResponse(
                        attachment.getId(),
                        attachment.getOriginalFilename(),
                        attachment.getContentType(),
                        attachment.getSizeBytes(),
                        attachment.getStatus(),
                        attachment.getCreatedAt()
                ))
                .toList();
    }
}
