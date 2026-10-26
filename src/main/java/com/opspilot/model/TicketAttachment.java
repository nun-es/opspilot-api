package com.opspilot.model;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.Instant;
import java.util.*;
@Getter @Entity @Table(name="ticket_attachments") @NoArgsConstructor(access=AccessLevel.PROTECTED)
public class TicketAttachment implements TenantScoped{
 @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="tenant_id",nullable=false,updatable=false) private Tenant tenant;
 @Column(name="tenant_id",insertable=false,updatable=false) private UUID tenantId;
 @Column(name="ticket_id",nullable=false,updatable=false) private UUID ticketId;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumns({@JoinColumn(name="ticket_id",referencedColumnName="id",insertable=false,updatable=false),@JoinColumn(name="tenant_id",referencedColumnName="tenant_id",insertable=false,updatable=false)}) private Ticket ticket;
 @Column(name="comment_id") private UUID commentId;
 @Column(name="original_name",nullable=false,length=255) private String originalName;
 @Column(name="object_key",nullable=false,length=500) private String objectKey;
 @Column(name="content_type",nullable=false,length=120) private String contentType;
 @Column(name="size_bytes",nullable=false) private long sizeBytes;
 @Column(name="uploaded_by",nullable=false) private UUID uploadedBy;
 @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt;
 @Column(name="deletion_pending",nullable=false) private boolean deletionPending;
 public TicketAttachment(Ticket ticket,User user,String name,String key,String type,long size){tenant=ticket.getTenant();validateSameTenant(user);this.ticket=ticket;ticketId=ticket.getId();uploadedBy=user.getId();originalName=name;objectKey=key;contentType=type;sizeBytes=size;}
 public void markDeletionPending(){deletionPending=true;}
 @PrePersist void create(){tenantId=tenant.getId();createdAt=Instant.now();}
}
