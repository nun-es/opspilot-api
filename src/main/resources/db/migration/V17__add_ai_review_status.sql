ALTER TABLE ticket_ai_analyses
    ADD COLUMN review_status VARCHAR(30)
        NOT NULL DEFAULT 'PENDING';

ALTER TABLE ticket_ai_analyses
    ADD CONSTRAINT ck_ticket_ai_analyses_review_status
        CHECK ( ticket_ai_analyses.review_status IN ('PENDING', 'ACCEPTED', 'REJECTED') );