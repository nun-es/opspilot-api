CREATE TABLE business_calendars (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    name VARCHAR(100) NOT NULL,
    time_zone VARCHAR(80) NOT NULL,
    twenty_four_seven BOOLEAN NOT NULL DEFAULT FALSE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_business_calendars_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT uq_business_calendars_name UNIQUE (tenant_id, name),
    CONSTRAINT fk_business_calendars_tenant FOREIGN KEY (tenant_id)
        REFERENCES tenants (id) ON DELETE CASCADE
);

CREATE TABLE business_calendar_periods (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    calendar_id UUID NOT NULL,
    day_of_week SMALLINT NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    CONSTRAINT fk_business_calendar_periods_calendar FOREIGN KEY (calendar_id)
        REFERENCES business_calendars (id) ON DELETE CASCADE,
    CONSTRAINT ck_business_calendar_period_day CHECK (day_of_week BETWEEN 1 AND 7),
    CONSTRAINT ck_business_calendar_period_time CHECK (start_time < end_time),
    CONSTRAINT uq_business_calendar_period UNIQUE (calendar_id, day_of_week, start_time, end_time)
);

CREATE TABLE business_calendar_exceptions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    calendar_id UUID NOT NULL,
    exception_date DATE NOT NULL,
    name VARCHAR(150) NOT NULL,
    closed BOOLEAN NOT NULL DEFAULT TRUE,
    start_time TIME,
    end_time TIME,
    CONSTRAINT fk_business_calendar_exceptions_calendar FOREIGN KEY (calendar_id)
        REFERENCES business_calendars (id) ON DELETE CASCADE,
    CONSTRAINT uq_business_calendar_exception UNIQUE (calendar_id, exception_date),
    CONSTRAINT ck_business_calendar_exception_hours CHECK (
        (closed AND start_time IS NULL AND end_time IS NULL) OR
        (NOT closed AND start_time IS NOT NULL AND end_time IS NOT NULL AND start_time < end_time)
    )
);

ALTER TABLE sla_policies ADD COLUMN calendar_id UUID;
ALTER TABLE sla_policies ADD CONSTRAINT fk_sla_policies_calendar
    FOREIGN KEY (tenant_id, calendar_id) REFERENCES business_calendars (tenant_id, id) ON DELETE RESTRICT;
