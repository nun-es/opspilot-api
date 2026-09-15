CREATE TABLE sla_policies (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    name VARCHAR(100) NOT NULL,
    priority VARCHAR(30) NOT NULL,
    first_response_minutes INTEGER NOT NULL,
    resolution_minutes INTEGER NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT pk_sla_policies PRIMARY KEY (id),
    CONSTRAINT fk_sla_policies_tenant
        FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT,
    CONSTRAINT uq_sla_policies_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_sla_policies_priority
        CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    CONSTRAINT ck_sla_policies_first_response_minutes
        CHECK (first_response_minutes > 0),
    CONSTRAINT ck_sla_policies_resolution_minutes
        CHECK (resolution_minutes > 0),
    CONSTRAINT ck_sla_policies_resolution_after_response
        CHECK (resolution_minutes >= first_response_minutes)
);
