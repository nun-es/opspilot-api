package com.opspilot.dto.response;
import java.time.Instant;
import java.util.UUID;
public record TicketAttachmentResponse(UUID id,UUID ticketId,String originalName,String contentType,long sizeBytes,UUID uploadedBy,Instant createdAt){}
