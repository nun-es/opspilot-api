CREATE TABLE teams (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT pk_teams PRIMARY KEY (id),
    CONSTRAINT fk_teams_tenant
        FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT,
    CONSTRAINT uq_teams_tenant_name UNIQUE (tenant_id, name),
    CONSTRAINT uq_teams_tenant_id UNIQUE (tenant_id, id)
);
