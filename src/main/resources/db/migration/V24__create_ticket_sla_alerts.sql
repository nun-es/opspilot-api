
CREATE TABLE ticket_sla_alerts (
                                   id UUID NOT NULL,
                                   tenant_id UUID NOT NULL,
                                   ticket_id UUID NOT NULL,
                                   recipient_user_id UUID NOT NULL,

                                   kind VARCHAR(32) NOT NULL,
                                   due_at TIMESTAMPTZ NOT NULL,
                                   status VARCHAR(20) NOT NULL DEFAULT 'PENDING',

                                   last_published_at TIMESTAMPTZ,
                                   delivered_at TIMESTAMPTZ,
                                   created_at TIMESTAMPTZ NOT NULL,

                                   CONSTRAINT pk_ticket_sla_alerts
                                       PRIMARY KEY (id),

                                   CONSTRAINT fk_sla_alert_tenant
                                       FOREIGN KEY (tenant_id)
                                           REFERENCES tenants (id) ON DELETE RESTRICT,

                                   CONSTRAINT fk_sla_alert_ticket
                                       FOREIGN KEY (tenant_id, ticket_id)
                                           REFERENCES tickets (tenant_id, id) ON DELETE RESTRICT,

                                   CONSTRAINT fk_sla_alert_recipient
                                       FOREIGN KEY (tenant_id, recipient_user_id)
                                           REFERENCES users (tenant_id, id) ON DELETE RESTRICT,

                                   CONSTRAINT uq_sla_alert_cycle
                                       UNIQUE (tenant_id, ticket_id, kind, due_at),

                                   CONSTRAINT ck_sla_alert_kind
                                       CHECK (kind IN (
                                                       'FIRST_RESPONSE_WARNING',
                                                       'FIRST_RESPONSE_BREACH',
                                                       'RESOLUTION_WARNING',
                                                       'RESOLUTION_BREACH'
                                           )),

                                   CONSTRAINT ck_sla_alert_status
                                       CHECK (status IN (
                                                         'PENDING',
                                                         'DELIVERED',
                                                         'SKIPPED'
                                           ))
);

CREATE INDEX idx_sla_alert_pending
    ON ticket_sla_alerts (last_published_at, created_at)
    WHERE status = 'PENDING';

CREATE INDEX idx_sla_alert_tenant_ticket
    ON ticket_sla_alerts (tenant_id, ticket_id);
