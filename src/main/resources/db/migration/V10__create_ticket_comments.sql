CREATE TABLE ticket_comments (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    ticket_id UUID NOT NULL,
    author_id UUID NOT NULL,
    content TEXT NOT NULL,
    internal BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT pk_ticket_comments PRIMARY KEY (id),
    CONSTRAINT fk_ticket_comments_tenant
        FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT,
    CONSTRAINT fk_ticket_comments_ticket
        FOREIGN KEY (tenant_id, ticket_id)
        REFERENCES tickets (tenant_id, id) ON DELETE RESTRICT,
    CONSTRAINT fk_ticket_comments_author
        FOREIGN KEY (tenant_id, author_id)
        REFERENCES users (tenant_id, id) ON DELETE RESTRICT
);

CREATE INDEX idx_ticket_comments_tenant_ticket_created_at
    ON ticket_comments (tenant_id, ticket_id, created_at);
