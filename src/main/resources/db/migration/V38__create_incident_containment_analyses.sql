CREATE TABLE incident_containment_analyses (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    incident_id UUID NOT NULL,
    user_id UUID NOT NULL,
    context_hash VARCHAR(64) NOT NULL,
    result_json TEXT NOT NULL,
    generated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_containment_incident FOREIGN KEY (tenant_id, incident_id) REFERENCES incidents(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_containment_user FOREIGN KEY (tenant_id, user_id) REFERENCES users(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uq_containment_context UNIQUE (tenant_id, incident_id, user_id)
);
