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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TicketAttachmentServiceTest {

    private static final String STORAGE_KEY = "tickets/ticket/attachments/file";

    @Mock
    private TicketRepository ticketRepository;
    @Mock
    private TicketAttachmentRepository attachmentRepository;
    @Mock
    private TicketAttachmentMapper attachmentMapper;
    @Mock
    private TicketAuthorizationPolicy ticketAuthorizationPolicy;
    @Mock
    private S3StorageService s3StorageService;

    private TicketAttachmentService attachmentService;

    private final UUID tenantId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        attachmentService = new TicketAttachmentService(
                ticketRepository,
                attachmentRepository,
                attachmentMapper,
                ticketAuthorizationPolicy,
                s3StorageService
        );
    }

    @Test
    void shouldRegisterPendingAttachmentAndReturnPresignedUpload() {
        Ticket ticket = mock(Ticket.class);
        UUID attachmentId = UUID.randomUUID();
        RequestUploadAttachmentRequest request = new RequestUploadAttachmentRequest(
                "  screenshot.png  ", "image/png", 1024L);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(s3StorageService.generateUploadUrl(ticketId, "image/png"))
                .thenReturn(new S3StorageService.PresignedUpload(
                        STORAGE_KEY, "https://bucket.example/upload"));
        when(attachmentRepository.save(any(TicketAttachment.class)))
                .thenAnswer(invocation -> {
                    TicketAttachment saved = invocation.getArgument(0);
                    ReflectionTestUtils.setField(saved, "id", attachmentId);
                    return saved;
                });

        PresignedUploadResponse response = attachmentService
                .requestUpload(ticketId, tenantId, userId, request);

        assertEquals(attachmentId, response.attachmentId());
        assertEquals(STORAGE_KEY, response.storageKey());
        assertEquals("https://bucket.example/upload", response.uploadUrl());
        ArgumentCaptor<TicketAttachment> captor =
                ArgumentCaptor.forClass(TicketAttachment.class);
        verify(attachmentRepository).save(captor.capture());
        TicketAttachment attachment = captor.getValue();
        assertSame(ticket, attachment.getTicket());
        assertEquals("screenshot.png", attachment.getOriginalFilename());
        assertEquals("image/png", attachment.getContentType());
        assertEquals(1024L, attachment.getSizeBytes());
        assertEquals(STORAGE_KEY, attachment.getStorageKey());
        assertEquals(AttachmentStatus.PENDING_UPLOAD, attachment.getStatus());
        verify(ticketAuthorizationPolicy).assertCanModify(
                ticket, tenantId, userId, TicketOperation.UPDATE_DETAILS);
    }

    @Test
    void shouldRejectUploadRequestForTicketOutsideTenant() {
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.empty());

        assertThrows(TicketNotFoundException.class, () -> attachmentService.requestUpload(
                ticketId, tenantId, userId,
                new RequestUploadAttachmentRequest("a.png", "image/png", 1L)));

        verifyNoInteractions(s3StorageService, attachmentRepository);
    }

    @Test
    void shouldNotGenerateUploadUrlWhenUserCannotModifyTicket() {
        Ticket ticket = mock(Ticket.class);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        doThrow(new AccessDeniedException("Ticket access denied"))
                .when(ticketAuthorizationPolicy)
                .assertCanModify(ticket, tenantId, userId, TicketOperation.UPDATE_DETAILS);

        assertThrows(AccessDeniedException.class, () -> attachmentService.requestUpload(
                ticketId, tenantId, userId,
                new RequestUploadAttachmentRequest("a.png", "image/png", 1L)));

        verifyNoInteractions(s3StorageService, attachmentRepository);
    }

    @Test
    void shouldConfirmUploadWhenStorageMetadataMatches() {
        TicketAttachment attachment = pendingAttachment();
        UUID attachmentId = UUID.randomUUID();
        stubAttachment(attachmentId, attachment);
        when(s3StorageService.getObjectMetadata(STORAGE_KEY))
                .thenReturn(metadata(1024L, "image/png"));

        attachmentService.confirmUpload(ticketId, attachmentId, tenantId, userId);

        assertEquals(AttachmentStatus.UPLOADED, attachment.getStatus());
        verify(ticketAuthorizationPolicy).assertCanModify(
                attachment.getTicket(), tenantId, userId, TicketOperation.UPDATE_DETAILS);
    }

    @Test
    void shouldReturnNotFoundWhenAttachmentDoesNotBelongToTicketAndTenant() {
        UUID attachmentId = UUID.randomUUID();
        when(attachmentRepository.findByIdAndTicket_IdAndTicket_Tenant_Id(
                attachmentId, ticketId, tenantId))
                .thenReturn(Optional.empty());

        assertThrows(TicketAttachmentNotFoundException.class, () ->
                attachmentService.confirmUpload(ticketId, attachmentId, tenantId, userId));

        verifyNoInteractions(s3StorageService, ticketAuthorizationPolicy);
    }

    @Test
    void shouldRejectConfirmationWhenAttachmentIsNotPending() {
        TicketAttachment attachment = pendingAttachment();
        attachment.setStatus(AttachmentStatus.UPLOADED);
        UUID attachmentId = UUID.randomUUID();
        stubAttachment(attachmentId, attachment);

        assertThrows(InvalidAttachmentStateException.class, () ->
                attachmentService.confirmUpload(ticketId, attachmentId, tenantId, userId));

        verifyNoInteractions(s3StorageService);
    }

    @Test
    void shouldRejectConfirmationWhenUploadedSizeDiffers() {
        TicketAttachment attachment = pendingAttachment();
        UUID attachmentId = UUID.randomUUID();
        stubAttachment(attachmentId, attachment);
        when(s3StorageService.getObjectMetadata(STORAGE_KEY))
                .thenReturn(metadata(2048L, "image/png"));

        assertThrows(InvalidAttachmentStateException.class, () ->
                attachmentService.confirmUpload(ticketId, attachmentId, tenantId, userId));

        assertEquals(AttachmentStatus.PENDING_UPLOAD, attachment.getStatus());
    }

    @Test
    void shouldRejectConfirmationWhenUploadedContentTypeDiffers() {
        TicketAttachment attachment = pendingAttachment();
        UUID attachmentId = UUID.randomUUID();
        stubAttachment(attachmentId, attachment);
        when(s3StorageService.getObjectMetadata(STORAGE_KEY))
                .thenReturn(metadata(1024L, "application/octet-stream"));

        assertThrows(InvalidAttachmentStateException.class, () ->
                attachmentService.confirmUpload(ticketId, attachmentId, tenantId, userId));

        assertEquals(AttachmentStatus.PENDING_UPLOAD, attachment.getStatus());
    }

    @Test
    void shouldRejectConfirmationWhenFileWasNotUploaded() {
        TicketAttachment attachment = pendingAttachment();
        UUID attachmentId = UUID.randomUUID();
        stubAttachment(attachmentId, attachment);
        when(s3StorageService.getObjectMetadata(STORAGE_KEY))
                .thenThrow(NoSuchKeyException.builder().message("missing").build());

        assertThrows(InvalidAttachmentStateException.class, () ->
                attachmentService.confirmUpload(ticketId, attachmentId, tenantId, userId));

        assertEquals(AttachmentStatus.PENDING_UPLOAD, attachment.getStatus());
    }

    @Test
    void shouldListAttachmentsAfterValidatingTicketAccess() {
        Ticket ticket = mock(Ticket.class);
        List<TicketAttachment> attachments = List.of(pendingAttachment());
        List<TicketAttachmentResponse> expected = List.of(new TicketAttachmentResponse(
                UUID.randomUUID(), "screenshot.png", "image/png", 1024L,
                AttachmentStatus.PENDING_UPLOAD, OffsetDateTime.now()));
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(attachmentRepository
                .findAllByTicket_IdAndTicket_Tenant_IdOrderByCreatedAtAsc(ticketId, tenantId))
                .thenReturn(attachments);
        when(attachmentMapper.toResponseList(attachments)).thenReturn(expected);

        List<TicketAttachmentResponse> actual =
                attachmentService.listAttachments(ticketId, tenantId);

        assertSame(expected, actual);
        verify(ticketAuthorizationPolicy).assertCanView(ticket, tenantId);
    }

    @Test
    void shouldNotListAttachmentsForTicketOutsideTenant() {
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.empty());

        assertThrows(TicketNotFoundException.class, () ->
                attachmentService.listAttachments(ticketId, tenantId));

        verifyNoInteractions(attachmentRepository);
    }

    private void stubAttachment(UUID attachmentId, TicketAttachment attachment) {
        when(attachmentRepository.findByIdAndTicket_IdAndTicket_Tenant_Id(
                attachmentId, ticketId, tenantId))
                .thenReturn(Optional.of(attachment));
    }

    private TicketAttachment pendingAttachment() {
        return TicketAttachment.builder()
                .ticket(mock(Ticket.class))
                .originalFilename("screenshot.png")
                .storageKey(STORAGE_KEY)
                .contentType("image/png")
                .sizeBytes(1024L)
                .status(AttachmentStatus.PENDING_UPLOAD)
                .build();
    }

    private HeadObjectResponse metadata(long length, String contentType) {
        return HeadObjectResponse.builder()
                .contentLength(length)
                .contentType(contentType)
                .build();
    }
}
