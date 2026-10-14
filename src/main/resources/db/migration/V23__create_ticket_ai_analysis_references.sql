ALTER TABLE ticket_ai_analyses
    ADD CONSTRAINT uq_ticket_ai_analyses_tenant_id
        UNIQUE (tenant_id, id);

CREATE TABLE ticket_ai_analysis_references
(
    analysis_id          UUID NOT NULL,
    tenant_id            UUID NOT NULL,
    referenced_ticket_id UUID NOT NULL,

    CONSTRAINT pk_ticket_ai_analysis_references
        PRIMARY KEY (analysis_id, referenced_ticket_id),

    CONSTRAINT fk_ai_references_analysis
        FOREIGN KEY (tenant_id, analysis_id)
            REFERENCES ticket_ai_analyses (tenant_id, id)
            ON DELETE CASCADE,

    CONSTRAINT fk_ai_references_ticket
        FOREIGN KEY (tenant_id, referenced_ticket_id)
            REFERENCES tickets (tenant_id, id)
            ON DELETE RESTRICT
);

CREATE INDEX idx_ai_references_tenant_ticket
    ON ticket_ai_analysis_references (tenant_id, referenced_ticket_id);