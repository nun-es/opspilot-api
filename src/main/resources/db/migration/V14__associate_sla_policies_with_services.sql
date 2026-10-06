ALTER TABLE sla_policies
    ADD COLUMN managed_service_id UUID NOT NULL;

ALTER TABLE sla_policies
    ADD CONSTRAINT fk_sla_policies_managed_service
        FOREIGN KEY (tenant_id, managed_service_id)
        REFERENCES services (tenant_id, id)
        ON DELETE RESTRICT;

ALTER TABLE sla_policies
    ADD CONSTRAINT uq_sla_policies_tenant_service_priority
        UNIQUE (tenant_id, managed_service_id, priority);
