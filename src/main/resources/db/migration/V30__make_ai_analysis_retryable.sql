ALTER TABLE ticket_ai_analyses DROP CONSTRAINT ck_ticket_ai_analyses_status;
ALTER TABLE ticket_ai_analyses
    ADD CONSTRAINT ck_ticket_ai_analyses_status
    CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED'));
ALTER TABLE ticket_ai_analyses
    ADD COLUMN attempt_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN last_failure TEXT,
    ADD COLUMN failure_type VARCHAR(20),
    ADD COLUMN last_failed_at TIMESTAMPTZ,
    ADD COLUMN retry_requested_at TIMESTAMPTZ;
