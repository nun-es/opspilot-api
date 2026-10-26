CREATE TABLE incident_escalation_policies (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    name VARCHAR(100) NOT NULL,
    severity VARCHAR(30) NOT NULL,
    team_id UUID,
    calendar_id UUID,
    stop_on_acknowledge BOOLEAN NOT NULL DEFAULT TRUE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_incident_escalation_policy_id UNIQUE (tenant_id, id),
    CONSTRAINT uq_incident_escalation_policy_name UNIQUE (tenant_id, name),
    CONSTRAINT fk_incident_escalation_policy_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE CASCADE,
    CONSTRAINT fk_incident_escalation_policy_team FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id) ON DELETE RESTRICT,
    CONSTRAINT fk_incident_escalation_policy_calendar FOREIGN KEY (tenant_id, calendar_id) REFERENCES business_calendars (tenant_id, id) ON DELETE RESTRICT,
    CONSTRAINT ck_incident_escalation_policy_severity CHECK (severity IN ('LOW','MEDIUM','HIGH','CRITICAL'))
);

CREATE TABLE incident_escalation_levels (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    policy_id UUID NOT NULL,
    level_number INTEGER NOT NULL,
    delay_minutes INTEGER NOT NULL,
    target_type VARCHAR(30) NOT NULL,
    target_user_id UUID,
    target_team_id UUID,
    notify_email BOOLEAN NOT NULL DEFAULT TRUE,
    notify_in_app BOOLEAN NOT NULL DEFAULT TRUE,
    notify_webhook BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT uq_incident_escalation_level UNIQUE (policy_id, level_number),
    CONSTRAINT fk_incident_escalation_level_policy FOREIGN KEY (policy_id) REFERENCES incident_escalation_policies (id) ON DELETE CASCADE,
    CONSTRAINT ck_incident_escalation_level_delay CHECK (delay_minutes > 0),
    CONSTRAINT ck_incident_escalation_level_target CHECK (target_type IN ('RESPONSIBLE','MANAGER','USER','TEAM'))
);

ALTER TABLE incidents
    ADD COLUMN escalation_policy_id UUID,
    ADD COLUMN assigned_user_id UUID,
    ADD COLUMN assigned_team_id UUID,
    ADD COLUMN acknowledged_at TIMESTAMPTZ,
    ADD COLUMN acknowledged_by UUID,
    ADD COLUMN current_escalation_level INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN next_escalation_at TIMESTAMPTZ;
ALTER TABLE incidents ADD CONSTRAINT fk_incidents_escalation_policy FOREIGN KEY (tenant_id, escalation_policy_id)
    REFERENCES incident_escalation_policies (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE incidents ADD CONSTRAINT fk_incidents_assigned_user FOREIGN KEY (tenant_id, assigned_user_id)
    REFERENCES users (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE incidents ADD CONSTRAINT fk_incidents_assigned_team FOREIGN KEY (tenant_id, assigned_team_id)
    REFERENCES teams (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE incidents ADD CONSTRAINT fk_incidents_acknowledged_by FOREIGN KEY (tenant_id, acknowledged_by)
    REFERENCES users (tenant_id, id) ON DELETE RESTRICT;

CREATE TABLE incident_escalation_actions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    incident_id UUID NOT NULL,
    policy_id UUID,
    level_number INTEGER NOT NULL,
    action_type VARCHAR(30) NOT NULL,
    target_type VARCHAR(30),
    target_id UUID,
    executed_by UUID,
    detail TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_incident_escalation_action UNIQUE (tenant_id, incident_id, level_number, action_type),
    CONSTRAINT fk_incident_escalation_action_incident FOREIGN KEY (tenant_id, incident_id) REFERENCES incidents (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_incident_escalation_action_user FOREIGN KEY (tenant_id, executed_by) REFERENCES users (tenant_id, id) ON DELETE RESTRICT,
    CONSTRAINT ck_incident_escalation_action_type CHECK (action_type IN ('AUTOMATIC','MANUAL'))
);
CREATE INDEX idx_incidents_next_escalation ON incidents (next_escalation_at)
    WHERE next_escalation_at IS NOT NULL;
