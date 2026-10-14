CREATE TABLE ticket_solution_embeddings (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    tenant_id UUID NOT NULL,
    ticket_id UUID NOT NULL,

    embedding vector(768) NOT NULL,
    embedding_model VARCHAR(100) NOT NULL,
    content_hash VARCHAR(64) NOT NULL,

    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT uq_ticket_solution_embeddings_ticket
        UNIQUE (tenant_id, ticket_id),

    CONSTRAINT fk_ticket_solution_embeddings_ticket
        FOREIGN KEY (tenant_id, ticket_id)
            REFERENCES tickets (tenant_id, id)
            ON DELETE CASCADE
);