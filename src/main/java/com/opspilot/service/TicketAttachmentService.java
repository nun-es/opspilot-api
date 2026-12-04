package com.opspilot.service;

import com.opspilot.dto.request.RequestUploadAttachmentRequest;
import com.opspilot.dto.response.PresignedUploadResponse;
import com.opspilot.dto.response.TicketAttachmentResponse;
import com.opspilot.enums.AttachmentStatus;
import com.opspilot.exception.InvalidAttachmentStateException;
import com.opspilot.exception.TicketAttachmentNotFoundException;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.mapper.TicketAttachmentMapper;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketAttachment;
import com.opspilot.repository.TicketAttachmentRepository;
import com.opspilot.repository.TicketRepository;
import com.opspilot.security.ticket.TicketAuthorizationPolicy;
import com.opspilot.security.ticket.TicketOperation;
import com.opspilot.storage.s3.S3StorageService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

import java.util.List;
import java.util.UUID;

@ConditionalOnProperty(
        prefix = "opspilot.aws.s3",
        name = "enabled",
        havingValue = "true"
)
@Service
public class TicketAttachmentService {

    private final TicketRepository ticketRepository;
    private final TicketAttachmentRepository attachmentRepository;
    private final TicketAttachmentMapper attachmentMapper;
    private final TicketAuthorizationPolicy ticketAuthorizationPolicy;
    private final S3StorageService s3StorageService;

    public TicketAttachmentService(
            TicketRepository ticketRepository,
            TicketAttachmentRepository attachmentRepository,
            TicketAttachmentMapper attachmentMapper,
            TicketAuthorizationPolicy ticketAuthorizationPolicy,
            S3StorageService s3StorageService
    ) {
        this.ticketRepository = ticketRepository;
        this.attachmentRepository = attachmentRepository;
        this.attachmentMapper = attachmentMapper;
        this.ticketAuthorizationPolicy = ticketAuthorizationPolicy;
        this.s3StorageService = s3StorageService;
    }

    @Transactional
    public PresignedUploadResponse requestUpload(
            UUID ticketId,
            UUID tenantId,
            UUID userId,
            RequestUploadAttachmentRequest request
    ) {
        Ticket ticket = findTicketByIdAndTenant(ticketId, tenantId);
        ticketAuthorizationPolicy.assertCanModify(
                ticket, tenantId, userId, TicketOperation.UPDATE_DETAILS);

        S3StorageService.PresignedUpload presignedUpload =
                s3StorageService.generateUploadUrl(ticketId, request.contentType());

        TicketAttachment savedAttachment = attachmentRepository.save(
                TicketAttachment.builder()
                        .ticket(ticket)
                        .originalFilename(request.originalFilename().trim())
                        .storageKey(presignedUpload.storageKey())
                        .contentType(request.contentType())
                        .sizeBytes(request.sizeBytes())
                        .status(AttachmentStatus.PENDING_UPLOAD)
                        .build()
        );

        return new PresignedUploadResponse(
                savedAttachment.getId(),
                presignedUpload.storageKey(),
                presignedUpload.uploadUrl()
        );
    }

    @Transactional
    public void confirmUpload(
            UUID ticketId,
            UUID attachmentId,
            UUID tenantId,
            UUID userId
    ) {
        TicketAttachment attachment = attachmentRepository
                .findByIdAndTicket_IdAndTicket_Tenant_Id(
                        attachmentId, ticketId, tenantId)
                .orElseThrow(TicketAttachmentNotFoundException::new);
        ticketAuthorizationPolicy.assertCanModify(
                attachment.getTicket(), tenantId, userId, TicketOperation.UPDATE_DETAILS);

        if (attachment.getStatus() != AttachmentStatus.PENDING_UPLOAD) {
            throw new InvalidAttachmentStateException(
                    "Attachment is not awaiting upload confirmation");
        }

        HeadObjectResponse metadata = fetchMetadata(attachment.getStorageKey());

        if (!attachment.getSizeBytes().equals(metadata.contentLength())) {
            throw new InvalidAttachmentStateException(
                    "Uploaded file size does not match");
        }

        if (!attachment.getContentType().equals(metadata.contentType())) {
            throw new InvalidAttachmentStateException(
                    "Uploaded file content type does not match");
        }

        attachment.setStatus(AttachmentStatus.UPLOADED);
    }

    @Transactional(readOnly = true)
    public List<TicketAttachmentResponse> listAttachments(
            UUID ticketId,
            UUID tenantId
    ) {
        Ticket ticket = findTicketByIdAndTenant(ticketId, tenantId);
        ticketAuthorizationPolicy.assertCanView(ticket, tenantId);

        return attachmentMapper.toResponseList(
                attachmentRepository
                        .findAllByTicket_IdAndTicket_Tenant_IdOrderByCreatedAtAsc(
                                ticketId, tenantId)
        );
    }

    private HeadObjectResponse fetchMetadata(String storageKey) {
        try {
            return s3StorageService.getObjectMetadata(storageKey);
        } catch (NoSuchKeyException exception) {
            throw new InvalidAttachmentStateException(
                    "Uploaded file was not found in storage");
        }
    }

    private Ticket findTicketByIdAndTenant(UUID ticketId, UUID tenantId) {
        return ticketRepository.findByIdAndTenantId(ticketId, tenantId)
                .orElseThrow(TicketNotFoundException::new);
    }
}
