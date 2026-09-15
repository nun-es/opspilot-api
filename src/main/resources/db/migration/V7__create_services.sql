CREATE TABLE services (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    name VARCHAR(150) NOT NULL,
    description VARCHAR(500),
    status VARCHAR(30) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT pk_services PRIMARY KEY (id),
    CONSTRAINT fk_services_tenant
        FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT,
    CONSTRAINT uq_services_tenant_name UNIQUE (tenant_id, name),
    CONSTRAINT uq_services_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_services_status
        CHECK (status IN ('ACTIVE', 'INACTIVE', 'MAINTENANCE'))
);
