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
public class TicketHistory implements TenantScoped {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "tenant_id",
            nullable = false,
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


    private TicketHistory(
            Ticket ticket,
            User user,
            String action,
            String fieldName,
            String oldValue,
            String newValue
    ) {
        this.tenant = ticket.getTenant();
        this.ticket = ticket;
        this.ticketId = ticket.getId();
        validateSameTenant(user);
        this.user = user;
        this.userId = user == null ? null : user.getId();
        this.action = action;
        this.fieldName = fieldName;
        this.oldValue = oldValue;
        this.newValue = newValue;
    }

    public static TicketHistory create(
            Ticket ticket,
            User user,
            String action,
            String fieldName,
            String oldValue,
            String newValue
    ) {
        return new TicketHistory(
                ticket,
                user,
                action,
                fieldName,
                oldValue,
                newValue
        );
    }

    @PrePersist
    private void prePersist() {
        this.ticketId = ticket.getId();
        this.userId = user == null ? null : user.getId();
        this.createdAt = Instant.now();
    }
}
