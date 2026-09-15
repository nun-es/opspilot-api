CREATE TABLE team_members (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    team_id UUID NOT NULL,
    user_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT pk_team_members PRIMARY KEY (id),
    CONSTRAINT fk_team_members_tenant
        FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT,
    CONSTRAINT fk_team_members_team
        FOREIGN KEY (tenant_id, team_id)
        REFERENCES teams (tenant_id, id) ON DELETE RESTRICT,
    CONSTRAINT fk_team_members_user
        FOREIGN KEY (tenant_id, user_id)
        REFERENCES users (tenant_id, id) ON DELETE RESTRICT,
    CONSTRAINT uq_team_members_team_user UNIQUE (team_id, user_id)
);

CREATE INDEX idx_team_members_tenant_id
    ON team_members (tenant_id);

CREATE INDEX idx_team_members_user_id
    ON team_members (user_id);
