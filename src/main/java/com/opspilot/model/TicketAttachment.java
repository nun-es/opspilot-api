package com.opspilot.model;

import com.opspilot.enums.AttachmentStatus;
import com.opspilot.exception.InvalidAttachmentStateException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;

@Getter
@Entity
@Table(name = "ticket_attachments")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TicketAttachment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ticket_id", nullable = false)
    private Ticket ticket;

    @Column(name = "original_filename", nullable = false)
    private String originalFilename;

    @Column(name = "storage_key", nullable = false, unique = true)
    private String storageKey;

    @Column(name = "content_type", nullable = false)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private Long sizeBytes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AttachmentStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    /** Registers an attachment whose file has not been uploaded to storage yet. */
    public TicketAttachment(
            Ticket ticket,
            String originalFilename,
            String storageKey,
            String contentType,
            Long sizeBytes
    ) {
        this.ticket = Objects.requireNonNull(ticket);
        this.originalFilename = Objects.requireNonNull(originalFilename);
        this.storageKey = Objects.requireNonNull(storageKey);
        this.contentType = Objects.requireNonNull(contentType);
        this.sizeBytes = Objects.requireNonNull(sizeBytes);
        this.status = AttachmentStatus.PENDING_UPLOAD;
    }

    public void assertAwaitingUpload() {
        if (status != AttachmentStatus.PENDING_UPLOAD) {
            throw new InvalidAttachmentStateException(
                    "Attachment is not awaiting upload confirmation");
        }
    }

    public void markUploaded() {
        assertAwaitingUpload();
        this.status = AttachmentStatus.UPLOADED;
    }

    @PrePersist
    void prePersist() {
        createdAt = OffsetDateTime.now();
    }
}
