CREATE TABLE ticket_history (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    ticket_id UUID NOT NULL,
    user_id UUID,
    action VARCHAR(100) NOT NULL,
    field_name VARCHAR(100),
    old_value TEXT,
    new_value TEXT,
    created_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT pk_ticket_history PRIMARY KEY (id),
    CONSTRAINT fk_ticket_history_tenant
        FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT,
    CONSTRAINT fk_ticket_history_ticket
        FOREIGN KEY (tenant_id, ticket_id)
        REFERENCES tickets (tenant_id, id) ON DELETE RESTRICT,
    CONSTRAINT fk_ticket_history_user
        FOREIGN KEY (tenant_id, user_id)
        REFERENCES users (tenant_id, id) ON DELETE RESTRICT
);

CREATE INDEX idx_ticket_history_tenant_ticket_created_at
    ON ticket_history (tenant_id, ticket_id, created_at);
