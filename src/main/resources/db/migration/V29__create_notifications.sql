CREATE TABLE notification_preferences (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    user_id UUID NOT NULL,
    event_type VARCHAR(60) NOT NULL,
    email_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    in_app_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    external_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_notification_preferences UNIQUE (tenant_id, user_id, event_type),
    CONSTRAINT fk_notification_preferences_user FOREIGN KEY (tenant_id, user_id)
        REFERENCES users (tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE notification_integrations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    name VARCHAR(100) NOT NULL,
    channel VARCHAR(30) NOT NULL,
    webhook_url_encrypted TEXT NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    include_sensitive_data BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_notification_integrations_tenant_name UNIQUE (tenant_id, name),
    CONSTRAINT fk_notification_integrations_tenant FOREIGN KEY (tenant_id)
        REFERENCES tenants (id) ON DELETE CASCADE,
    CONSTRAINT ck_notification_integrations_channel CHECK (channel IN ('WEBHOOK'))
);

CREATE TABLE notifications (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    recipient_id UUID NOT NULL,
    event_id UUID NOT NULL,
    event_type VARCHAR(60) NOT NULL,
    title VARCHAR(200) NOT NULL,
    body TEXT NOT NULL,
    resource_type VARCHAR(30),
    resource_id UUID,
    read_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_notifications_recipient_event UNIQUE (tenant_id, recipient_id, event_id),
    CONSTRAINT fk_notifications_recipient FOREIGN KEY (tenant_id, recipient_id)
        REFERENCES users (tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE notification_deliveries (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    event_id UUID NOT NULL,
    recipient_id UUID,
    integration_id UUID,
    channel VARCHAR(30) NOT NULL,
    idempotency_key VARCHAR(180) NOT NULL,
    status VARCHAR(30) NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    last_error VARCHAR(1000),
    delivered_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_notification_deliveries_key UNIQUE (idempotency_key),
    CONSTRAINT fk_notification_deliveries_tenant FOREIGN KEY (tenant_id)
        REFERENCES tenants (id) ON DELETE CASCADE,
    CONSTRAINT fk_notification_deliveries_recipient FOREIGN KEY (tenant_id, recipient_id)
        REFERENCES users (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_notification_deliveries_integration FOREIGN KEY (integration_id)
        REFERENCES notification_integrations (id) ON DELETE CASCADE,
    CONSTRAINT ck_notification_deliveries_channel CHECK (channel IN ('EMAIL','IN_APP','WEBHOOK')),
    CONSTRAINT ck_notification_deliveries_status CHECK (status IN ('PENDING','DELIVERED','FAILED'))
);

CREATE INDEX idx_notifications_unread ON notifications (tenant_id, recipient_id, created_at DESC)
    WHERE read_at IS NULL;
CREATE INDEX idx_notification_deliveries_event ON notification_deliveries (tenant_id, event_id);
