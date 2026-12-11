-- Supports the periodic cleanup of published events, which deletes the
-- oldest rows first. Pending events are already covered by
-- idx_outbox_events_pending.
CREATE INDEX idx_outbox_events_published
    ON outbox_events (published_at)
    WHERE published_at IS NOT NULL;
