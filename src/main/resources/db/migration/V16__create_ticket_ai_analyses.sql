CREATE TABLE ticket_ai_analyses
(
    id                 UUID         NOT NULL,
    tenant_id          UUID         NOT NULL,
    ticket_id          UUID         NOT NULL,

    suggested_priority VARCHAR(30),
    suggested_type     VARCHAR(30),

    summary            TEXT,
    reason             TEXT,

    status             VARCHAR(30)  NOT NULL,
    model_name         VARCHAR(100) NOT NULL,

    created_at         TIMESTAMPTZ  NOT NULL,
    updated_at         TIMESTAMPTZ  NOT NULL,

    CONSTRAINT pk_ticket_ai_analyses
        PRIMARY KEY (id),

    CONSTRAINT fk_ticket_ai_analyses_tenant
        FOREIGN KEY (tenant_id)
            REFERENCES tenants (id),

    CONSTRAINT fk_ticket_ai_analyses_ticket
        FOREIGN KEY (tenant_id, ticket_id)
            REFERENCES tickets (tenant_id, id)
            ON DELETE CASCADE,

    CONSTRAINT uq_ticket_ai_analyses_ticket
        UNIQUE (tenant_id, ticket_id),

    CONSTRAINT ck_ticket_ai_analyses_status
        CHECK (
            status IN ('PENDING', 'COMPLETED', 'FAILED')
            )
);

CREATE INDEX idx_ticket_ai_analyses_tenant_id
    ON ticket_ai_analyses (tenant_id);

CREATE INDEX idx_ticket_ai_analyses_status
    ON ticket_ai_analyses (tenant_id, status);
