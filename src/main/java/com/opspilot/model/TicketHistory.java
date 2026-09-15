package com.opspilot.model;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinColumns;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

import java.time.Instant;
import java.util.UUID;

@Getter
@Entity
@Immutable
@Table(name = "ticket_history")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TicketHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Getter(AccessLevel.NONE)
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "tenant_id",
            nullable = false,
            insertable = false,
            updatable = false,
            foreignKey = @ForeignKey(name = "fk_ticket_history_tenant")
    )
    private Tenant tenant;

    @Getter(AccessLevel.NONE)
    @Column(name = "ticket_id", nullable = false, updatable = false)
    private UUID ticketId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumns(
            value = {
                    @JoinColumn(
                            name = "ticket_id",
                            referencedColumnName = "id",
                            insertable = false,
                            updatable = false
                    ),
                    @JoinColumn(
                            name = "tenant_id",
                            referencedColumnName = "tenant_id",
                            insertable = false,
                            updatable = false
                    )
            },
            foreignKey = @ForeignKey(name = "fk_ticket_history_ticket")
    )
    private Ticket ticket;

    @Getter(AccessLevel.NONE)
    @Column(name = "user_id", updatable = false)
    private UUID userId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumns(
            value = {
                    @JoinColumn(
                            name = "user_id",
                            referencedColumnName = "id",
                            insertable = false,
                            updatable = false
                    ),
                    @JoinColumn(
                            name = "tenant_id",
                            referencedColumnName = "tenant_id",
                            insertable = false,
                            updatable = false
                    )
            },
            foreignKey = @ForeignKey(name = "fk_ticket_history_user")
    )
    private User user;

    @Column(name = "action", nullable = false, length = 100, updatable = false)
    private String action;

    @Column(name = "field_name", length = 100, updatable = false)
    private String fieldName;

    @Column(name = "old_value", updatable = false)
    private String oldValue;

    @Column(name = "new_value", updatable = false)
    private String newValue;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static TicketHistory record(Tenant tenant, Ticket ticket, User user, String action) {
        return new TicketHistory(tenant, ticket, user, action, null, null, null);
    }

    public static TicketHistory fieldChange(
            Tenant tenant,
            Ticket ticket,
            User user,
            String action,
            String fieldName,
            String oldValue,
            String newValue
    ) {
        return new TicketHistory(tenant, ticket, user, action, fieldName, oldValue, newValue);
    }

    private TicketHistory(
            Tenant tenant,
            Ticket ticket,
            User user,
            String action,
            String fieldName,
            String oldValue,
            String newValue
    ) {
        this.tenant = tenant;
        this.tenantId = tenant.getId();
        this.ticket = ticket;
        this.ticketId = ticket.getId();
        this.user = user;
        this.userId = user == null ? null : user.getId();
        this.action = action;
        this.fieldName = fieldName;
        this.oldValue = oldValue;
        this.newValue = newValue;
    }

    @PrePersist
    private void prePersist() {
        tenantId = tenant.getId();
        ticketId = ticket.getId();
        userId = user == null ? null : user.getId();
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
