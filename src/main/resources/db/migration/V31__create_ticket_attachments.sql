CREATE TABLE ticket_attachments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    ticket_id UUID NOT NULL,
    comment_id UUID,
    original_name VARCHAR(255) NOT NULL,
    object_key VARCHAR(500) NOT NULL,
    content_type VARCHAR(120) NOT NULL,
    size_bytes BIGINT NOT NULL,
    uploaded_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    deletion_pending BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT uq_ticket_attachments_object_key UNIQUE (object_key),
    CONSTRAINT fk_ticket_attachments_ticket FOREIGN KEY (tenant_id, ticket_id)
        REFERENCES tickets (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_ticket_attachments_comment FOREIGN KEY (comment_id)
        REFERENCES ticket_comments (id) ON DELETE CASCADE,
    CONSTRAINT fk_ticket_attachments_user FOREIGN KEY (tenant_id, uploaded_by)
        REFERENCES users (tenant_id, id) ON DELETE RESTRICT,
    CONSTRAINT ck_ticket_attachments_size CHECK (size_bytes > 0)
);
CREATE INDEX idx_ticket_attachments_ticket ON ticket_attachments (tenant_id, ticket_id, created_at);
