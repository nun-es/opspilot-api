package com.opspilot.model;
import com.opspilot.enums.NotificationEventType;import jakarta.persistence.*;import lombok.*;import java.time.Instant;import java.util.UUID;
@Getter @Entity @Table(name="notification_preferences") @NoArgsConstructor(access=AccessLevel.PROTECTED)
public class NotificationPreference{
 @Id @GeneratedValue(strategy=GenerationType.UUID)private UUID id;@Column(name="tenant_id",nullable=false)private UUID tenantId;@Column(name="user_id",nullable=false)private UUID userId;@Enumerated(EnumType.STRING)@Column(name="event_type",nullable=false)private NotificationEventType eventType;@Column(name="email_enabled",nullable=false)private boolean emailEnabled;@Column(name="in_app_enabled",nullable=false)private boolean inAppEnabled;@Column(name="external_enabled",nullable=false)private boolean externalEnabled;@Column(name="updated_at",nullable=false)private Instant updatedAt;
 public NotificationPreference(UUID tenant,UUID user,NotificationEventType event){tenantId=tenant;userId=user;eventType=event;emailEnabled=true;inAppEnabled=true;}public void update(boolean email,boolean inApp,boolean external){emailEnabled=email;inAppEnabled=inApp;externalEnabled=external;updatedAt=Instant.now();}@PrePersist void create(){updatedAt=Instant.now();}
}
