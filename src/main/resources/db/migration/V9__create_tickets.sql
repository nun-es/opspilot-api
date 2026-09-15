CREATE TABLE tickets (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    service_id UUID,
    requester_id UUID NOT NULL,
    assigned_user_id UUID,
    assigned_team_id UUID,
    sla_policy_id UUID,
    title VARCHAR(200) NOT NULL,
    description TEXT NOT NULL,
    type VARCHAR(30) NOT NULL,
    priority VARCHAR(30) NOT NULL,
    status VARCHAR(30) NOT NULL,
    first_response_due_at TIMESTAMPTZ,
    resolution_due_at TIMESTAMPTZ,
    resolved_at TIMESTAMPTZ,
    closed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT pk_tickets PRIMARY KEY (id),
    CONSTRAINT fk_tickets_tenant
        FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT,
    CONSTRAINT fk_tickets_service
        FOREIGN KEY (tenant_id, service_id)
        REFERENCES services (tenant_id, id) ON DELETE RESTRICT,
    CONSTRAINT fk_tickets_requester
        FOREIGN KEY (tenant_id, requester_id)
        REFERENCES users (tenant_id, id) ON DELETE RESTRICT,
    CONSTRAINT fk_tickets_assigned_user
        FOREIGN KEY (tenant_id, assigned_user_id)
        REFERENCES users (tenant_id, id) ON DELETE RESTRICT,
    CONSTRAINT fk_tickets_assigned_team
        FOREIGN KEY (tenant_id, assigned_team_id)
        REFERENCES teams (tenant_id, id) ON DELETE RESTRICT,
    CONSTRAINT fk_tickets_sla_policy
        FOREIGN KEY (tenant_id, sla_policy_id)
        REFERENCES sla_policies (tenant_id, id) ON DELETE RESTRICT,
    CONSTRAINT uq_tickets_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_tickets_type
        CHECK (type IN ('REQUEST', 'QUESTION', 'PROBLEM', 'INCIDENT')),
    CONSTRAINT ck_tickets_priority
        CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    CONSTRAINT ck_tickets_status
        CHECK (status IN (
            'OPEN',
            'ASSIGNED',
            'IN_PROGRESS',
            'WAITING_FOR_CUSTOMER',
            'RESOLVED',
            'CLOSED',
            'CANCELLED'
        ))
);

CREATE INDEX idx_tickets_tenant_status
    ON tickets (tenant_id, status);

CREATE INDEX idx_tickets_tenant_priority
    ON tickets (tenant_id, priority);

CREATE INDEX idx_tickets_tenant_assigned_user
    ON tickets (tenant_id, assigned_user_id)
    WHERE assigned_user_id IS NOT NULL;

CREATE INDEX idx_tickets_tenant_assigned_team
    ON tickets (tenant_id, assigned_team_id)
    WHERE assigned_team_id IS NOT NULL;

CREATE INDEX idx_tickets_tenant_service
    ON tickets (tenant_id, service_id)
    WHERE service_id IS NOT NULL;

CREATE INDEX idx_tickets_tenant_first_response_due
    ON tickets (tenant_id, first_response_due_at)
    WHERE first_response_due_at IS NOT NULL;

CREATE INDEX idx_tickets_tenant_resolution_due
    ON tickets (tenant_id, resolution_due_at)
    WHERE resolution_due_at IS NOT NULL;
