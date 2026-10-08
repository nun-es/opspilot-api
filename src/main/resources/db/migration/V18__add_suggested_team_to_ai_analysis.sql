ALTER TABLE ticket_ai_analyses
    ADD COLUMN suggested_team_id UUID;

ALTER TABLE ticket_ai_analyses
    ADD CONSTRAINT fk_ticket_ai_analyses_suggested_team
        FOREIGN KEY (tenant_id, suggested_team_id)
            REFERENCES teams (tenant_id, id)
            ON DELETE RESTRICT;