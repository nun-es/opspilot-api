package com.opspilot.messaging.event;
import com.opspilot.enums.NotificationEventType;
import java.util.*;
public record NotificationRequestedEvent(UUID eventId,UUID tenantId,NotificationEventType eventType,String title,String body,String safeExternalBody,String resourceType,UUID resourceId,List<UUID> recipientIds){
 public NotificationRequestedEvent{recipientIds=recipientIds==null?List.of():List.copyOf(recipientIds);}
 public static NotificationRequestedEvent ticket(UUID tenantId,NotificationEventType type,UUID ticketId,String title,String body,List<UUID> recipients){return new NotificationRequestedEvent(UUID.randomUUID(),tenantId,type,title,body,"Há uma atualização operacional no OpsPilot.","TICKET",ticketId,recipients);}
 public static NotificationRequestedEvent incident(UUID tenantId,NotificationEventType type,UUID incidentId,String title,String body,List<UUID> recipients){return new NotificationRequestedEvent(UUID.randomUUID(),tenantId,type,title,body,"Há uma atualização de incidente no OpsPilot.","INCIDENT",incidentId,recipients);}
}
