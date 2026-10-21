CREATE INDEX idx_tickets_tenant_created_at
    ON tickets (tenant_id, created_at);

CREATE INDEX idx_tickets_tenant_resolved_at
    ON tickets (tenant_id, resolved_at)
    WHERE resolved_at IS NOT NULL;
