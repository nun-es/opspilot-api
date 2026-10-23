package com.opspilot.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

import java.time.Instant;
import java.util.UUID;

@Getter @Entity @Immutable @Table(name="incident_history")
@NoArgsConstructor(access=AccessLevel.PROTECTED)
public class IncidentHistory {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @Column(name="tenant_id",nullable=false,updatable=false) private UUID tenantId;
    @Column(name="incident_id",nullable=false,updatable=false) private UUID incidentId;
    @Column(name="user_id",updatable=false) private UUID userId;
    @Column(nullable=false,length=100,updatable=false) private String action;
    @Column(name="field_name",length=100,updatable=false) private String fieldName;
    @Column(name="old_value",updatable=false) private String oldValue;
    @Column(name="new_value",updatable=false) private String newValue;
    @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt;
    protected IncidentHistory(Incident incident, User user, String action, String field, String oldValue, String newValue) {
        tenantId=incident.getTenant().getId(); incidentId=incident.getId(); userId=user==null?null:user.getId();
        this.action=action; fieldName=field; this.oldValue=oldValue; this.newValue=newValue;
    }
    public static IncidentHistory create(Incident incident, User user, String action, String field, String oldValue, String newValue) {
        return new IncidentHistory(incident,user,action,field,oldValue,newValue);
    }
    @PrePersist void createTime(){createdAt=Instant.now();}
}
