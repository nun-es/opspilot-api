package com.opspilot.model;
import com.opspilot.enums.NotificationEventType;
import jakarta.persistence.*;
import lombok.AccessLevel;import lombok.Getter;import lombok.NoArgsConstructor;
import java.time.Instant;import java.util.UUID;
@Getter @Entity @Table(name="notifications") @NoArgsConstructor(access=AccessLevel.PROTECTED)
public class Notification{
 @Id @GeneratedValue(strategy=GenerationType.UUID)private UUID id;@Column(name="tenant_id",nullable=false)private UUID tenantId;@Column(name="recipient_id",nullable=false)private UUID recipientId;@Column(name="event_id",nullable=false)private UUID eventId;@Enumerated(EnumType.STRING)@Column(name="event_type",nullable=false)private NotificationEventType eventType;@Column(nullable=false,length=200)private String title;@Column(nullable=false,columnDefinition="TEXT")private String body;@Column(name="resource_type")private String resourceType;@Column(name="resource_id")private UUID resourceId;@Column(name="read_at")private Instant readAt;@Column(name="created_at",nullable=false,updatable=false)private Instant createdAt;
 public Notification(UUID tenantId,UUID recipientId,UUID eventId,NotificationEventType type,String title,String body,String resourceType,UUID resourceId){this.tenantId=tenantId;this.recipientId=recipientId;this.eventId=eventId;this.eventType=type;this.title=title;this.body=body;this.resourceType=resourceType;this.resourceId=resourceId;}
 public void markRead(){if(readAt==null)readAt=Instant.now();}@PrePersist void create(){createdAt=Instant.now();}
}
