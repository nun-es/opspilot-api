ALTER TABLE tickets
    ADD COLUMN first_response_warning_at TIMESTAMPTZ,
    ADD COLUMN resolution_warning_at TIMESTAMPTZ;

UPDATE tickets t
SET first_response_warning_at = t.first_response_due_at
        - INTERVAL '1 minute' * sp.first_response_minutes * 0.20,
    resolution_warning_at = t.resolution_due_at
        - INTERVAL '1 minute' * sp.resolution_minutes * 0.20
FROM sla_policies sp
WHERE sp.id = t.sla_policy_id
  AND sp.tenant_id = t.tenant_id;

CREATE INDEX idx_tickets_first_response_warning
    ON tickets (first_response_warning_at)
    WHERE first_response_at IS NULL
      AND first_response_warning_at IS NOT NULL;

CREATE INDEX idx_tickets_resolution_warning
    ON tickets (resolution_warning_at)
    WHERE resolved_at IS NULL
      AND resolution_warning_at IS NOT NULL;

ALTER TABLE ticket_sla_alerts
    ADD COLUMN failed_at TIMESTAMPTZ,
    ADD COLUMN failure_reason VARCHAR(1000);

ALTER TABLE ticket_sla_alerts
    ADD CONSTRAINT ck_sla_alert_failure_details
        CHECK (
            (status = 'FAILED'
                AND failed_at IS NOT NULL
                AND failure_reason IS NOT NULL)
            OR
            (status <> 'FAILED'
                AND failed_at IS NULL
                AND failure_reason IS NULL)
        );
