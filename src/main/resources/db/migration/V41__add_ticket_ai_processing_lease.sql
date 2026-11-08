ALTER TABLE ticket_ai_analyses
    ADD COLUMN processing_token UUID,
    ADD COLUMN processing_lease_until TIMESTAMPTZ,
    ADD CONSTRAINT ck_ticket_ai_processing_claim
        CHECK (
            (processing_token IS NULL AND processing_lease_until IS NULL)
            OR
            (processing_token IS NOT NULL AND processing_lease_until IS NOT NULL)
        );
