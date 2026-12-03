CREATE TABLE ticket_attachments (
    id UUID PRIMARY KEY,
    ticket_id UUID NOT NULL,
    original_filename VARCHAR(255) NOT NULL,
    storage_key VARCHAR(512) NOT NULL UNIQUE,
    content_type VARCHAR(100) NOT NULL,
    size_bytes BIGINT NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

   CONSTRAINT fk_ticket_attachments_ticket
       FOREIGN KEY (ticket_id)
       REFERENCES tickets(id)
       ON DELETE CASCADE,

   CONSTRAINT chk_ticket_attachments_status
       CHECK (status IN (
           'PENDING_UPLOAD',
           'UPLOADED',
           'PROCESSING',
           'READY',
           'FAILED'
       ))
);

CREATE INDEX idx_ticket_attachments_ticket_id
   ON ticket_attachments(ticket_id);