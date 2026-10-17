
ALTER TABLE ticket_sla_alerts
DROP CONSTRAINT ck_sla_alert_status;

ALTER TABLE ticket_sla_alerts
    ADD CONSTRAINT ck_sla_alert_status
        CHECK (status IN (
                          'PENDING',
                          'DELIVERED',
                          'SKIPPED',
                          'FAILED'
            ));
