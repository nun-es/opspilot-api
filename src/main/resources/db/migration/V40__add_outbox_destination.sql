ALTER TABLE outbox_events
    ADD COLUMN destination VARCHAR(20);

-- Existing pending events were created for RabbitMQ. Keeping that destination
-- prevents a configuration change from silently rerouting them to SQS.
UPDATE outbox_events
SET destination = 'RABBITMQ'
WHERE destination IS NULL;

ALTER TABLE outbox_events
    ALTER COLUMN destination SET NOT NULL,
    ADD CONSTRAINT ck_outbox_events_destination
        CHECK (destination IN ('RABBITMQ', 'SQS'));
