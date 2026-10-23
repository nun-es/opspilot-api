CREATE TABLE ticket_active_embeddings (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    ticket_id UUID NOT NULL,
    embedding vector(768) NOT NULL,
    embedding_model VARCHAR(100) NOT NULL,
    content_hash VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_ticket_active_embeddings_ticket UNIQUE (tenant_id, ticket_id),
    CONSTRAINT fk_ticket_active_embeddings_ticket FOREIGN KEY (tenant_id, ticket_id)
        REFERENCES tickets (tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE incidents (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    service_id UUID,
    title VARCHAR(200) NOT NULL,
    description TEXT NOT NULL,
    correlation_explanation TEXT,
    status VARCHAR(30) NOT NULL,
    severity VARCHAR(30) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    confirmed_at TIMESTAMPTZ,
    resolved_at TIMESTAMPTZ,
    confirmed_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT pk_incidents PRIMARY KEY (id),
    CONSTRAINT uq_incidents_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT fk_incidents_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT,
    CONSTRAINT fk_incidents_service FOREIGN KEY (tenant_id, service_id)
        REFERENCES services (tenant_id, id) ON DELETE RESTRICT,
    CONSTRAINT fk_incidents_confirmed_by FOREIGN KEY (tenant_id, confirmed_by)
        REFERENCES users (tenant_id, id) ON DELETE RESTRICT,
    CONSTRAINT ck_incidents_status CHECK (status IN ('SUGGESTED','CONFIRMED','INVESTIGATING','RESOLVED','REJECTED')),
    CONSTRAINT ck_incidents_severity CHECK (severity IN ('LOW','MEDIUM','HIGH','CRITICAL'))
);

CREATE TABLE incident_tickets (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    incident_id UUID NOT NULL,
    ticket_id UUID NOT NULL,
    association_source VARCHAR(20) NOT NULL,
    similarity_score DOUBLE PRECISION,
    associated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_incident_tickets UNIQUE (tenant_id, incident_id, ticket_id),
    CONSTRAINT fk_incident_tickets_incident FOREIGN KEY (tenant_id, incident_id)
        REFERENCES incidents (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_incident_tickets_ticket FOREIGN KEY (tenant_id, ticket_id)
        REFERENCES tickets (tenant_id, id) ON DELETE RESTRICT,
    CONSTRAINT ck_incident_tickets_source CHECK (association_source IN ('AUTOMATIC','MANUAL')),
    CONSTRAINT ck_incident_tickets_similarity CHECK (similarity_score IS NULL OR similarity_score BETWEEN 0 AND 1)
);

CREATE TABLE incident_history (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    incident_id UUID NOT NULL,
    user_id UUID,
    action VARCHAR(100) NOT NULL,
    field_name VARCHAR(100),
    old_value TEXT,
    new_value TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_incident_history_incident FOREIGN KEY (tenant_id, incident_id)
        REFERENCES incidents (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_incident_history_user FOREIGN KEY (tenant_id, user_id)
        REFERENCES users (tenant_id, id) ON DELETE RESTRICT
);

CREATE INDEX idx_active_embeddings_tenant_model ON ticket_active_embeddings (tenant_id, embedding_model);
CREATE INDEX idx_active_embeddings_cosine ON ticket_active_embeddings USING hnsw (embedding vector_cosine_ops);
CREATE INDEX idx_incidents_tenant_status_created ON incidents (tenant_id, status, created_at DESC);
CREATE INDEX idx_incidents_tenant_severity ON incidents (tenant_id, severity);
CREATE INDEX idx_incident_tickets_ticket ON incident_tickets (tenant_id, ticket_id);
CREATE INDEX idx_incident_history_incident_created ON incident_history (tenant_id, incident_id, created_at);
