-- KeepSense schema v1 (PostgreSQL 16)
-- Раздел 7 ТЗ. Все доменные таблицы: id uuid PK, organization_id, created_at, updated_at, version.

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- ---------------------------------------------------------------------------
-- 1. Организация и идентификация
-- ---------------------------------------------------------------------------

CREATE TABLE organization (
    id                 uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id    uuid         NOT NULL,
    name               varchar(200) NOT NULL,
    currency           varchar(3)      NOT NULL DEFAULT 'KGS',
    timezone           varchar(64)  NOT NULL DEFAULT 'Asia/Bishkek',
    work_days_mask     smallint     NOT NULL DEFAULT 62,   -- Пн..Пт
    work_hours_per_day numeric(4, 2) NOT NULL DEFAULT 8.00,
    created_at         timestamptz  NOT NULL DEFAULT now(),
    updated_at         timestamptz,
    version            bigint       NOT NULL DEFAULT 0,
    CONSTRAINT organization_work_hours_positive CHECK (work_hours_per_day > 0 AND work_hours_per_day <= 24)
);

CREATE TABLE organization_settings (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid         NOT NULL REFERENCES organization (id),
    key             varchar(100) NOT NULL,
    value           jsonb        NOT NULL,
    updated_by      uuid,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz,
    version         bigint       NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX organization_settings_org_key_uq ON organization_settings (organization_id, key);

CREATE TABLE holiday (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid         NOT NULL REFERENCES organization (id),
    date            date         NOT NULL,
    name            varchar(200),
    created_at      timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX holiday_org_date_uq ON holiday (organization_id, date);

CREATE TABLE department (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid         NOT NULL REFERENCES organization (id),
    name            varchar(200) NOT NULL,
    parent_id       uuid         REFERENCES department (id),
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz,
    version         bigint       NOT NULL DEFAULT 0
);
CREATE INDEX department_org_idx ON department (organization_id);
CREATE INDEX department_parent_idx ON department (parent_id);
CREATE UNIQUE INDEX department_org_name_parent_uq ON department (organization_id, name, COALESCE(parent_id, '00000000-0000-0000-0000-000000000000'::uuid));

CREATE TABLE employee (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid         NOT NULL REFERENCES organization (id),
    full_name       varchar(200) NOT NULL,
    email           varchar(200),
    department_id   uuid         REFERENCES department (id),
    position        varchar(200),
    grade           varchar(20)  NOT NULL DEFAULT 'MIDDLE',
    manager_id      uuid         REFERENCES employee (id),
    hire_date       date,
    salary          numeric(14, 2),
    status          varchar(20)  NOT NULL DEFAULT 'ACTIVE',
    external_id     varchar(120),
    left_at         date,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz,
    version         bigint       NOT NULL DEFAULT 0,
    CONSTRAINT employee_grade_chk CHECK (grade IN ('JUNIOR', 'MIDDLE', 'SENIOR', 'LEAD')),
    CONSTRAINT employee_status_chk CHECK (status IN ('ACTIVE', 'ON_LEAVE', 'LEFT')),
    CONSTRAINT employee_salary_non_negative CHECK (salary IS NULL OR salary >= 0),
    CONSTRAINT employee_not_own_manager CHECK (manager_id IS NULL OR manager_id <> id)
);
CREATE INDEX employee_org_idx ON employee (organization_id);
CREATE INDEX employee_manager_idx ON employee (manager_id);
CREATE INDEX employee_department_idx ON employee (department_id);
CREATE INDEX employee_status_idx ON employee (organization_id, status);
CREATE UNIQUE INDEX employee_org_external_uq ON employee (organization_id, external_id) WHERE external_id IS NOT NULL;
CREATE UNIQUE INDEX employee_org_email_uq ON employee (organization_id, lower(email)) WHERE email IS NOT NULL;

CREATE TABLE users (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid         NOT NULL REFERENCES organization (id),
    employee_id     uuid         NOT NULL REFERENCES employee (id),
    email           varchar(200) NOT NULL,
    password_hash   varchar(200),
    role            varchar(20)  NOT NULL,
    status          varchar(20)  NOT NULL DEFAULT 'INVITED',
    last_login_at   timestamptz,
    failed_attempts smallint     NOT NULL DEFAULT 0,
    locked_until    timestamptz,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz,
    version         bigint       NOT NULL DEFAULT 0,
    CONSTRAINT users_role_chk CHECK (role IN ('OWNER', 'HR', 'MANAGER', 'EMPLOYEE')),
    CONSTRAINT users_status_chk CHECK (status IN ('INVITED', 'ACTIVE', 'BLOCKED'))
);
CREATE UNIQUE INDEX users_org_email_uq ON users (organization_id, lower(email));
CREATE UNIQUE INDEX users_employee_uq ON users (employee_id);
CREATE INDEX users_org_role_idx ON users (organization_id, role, status);

CREATE TABLE invitation (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid         NOT NULL REFERENCES organization (id),
    user_id         uuid         NOT NULL REFERENCES users (id),
    token_hash      varchar(128) NOT NULL,
    expires_at      timestamptz  NOT NULL,
    used_at         timestamptz,
    created_at      timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX invitation_token_uq ON invitation (token_hash);
CREATE INDEX invitation_user_idx ON invitation (user_id);

-- Spring Session JDBC
CREATE TABLE spring_session (
    primary_id            char(36) NOT NULL PRIMARY KEY,
    session_id            char(36) NOT NULL,
    creation_time         bigint   NOT NULL,
    last_access_time      bigint   NOT NULL,
    max_inactive_interval int      NOT NULL,
    expiry_time           bigint   NOT NULL,
    principal_name        varchar(200)
);
CREATE UNIQUE INDEX spring_session_ix1 ON spring_session (session_id);
CREATE INDEX spring_session_ix2 ON spring_session (expiry_time);
CREATE INDEX spring_session_ix3 ON spring_session (principal_name);

CREATE TABLE spring_session_attributes (
    session_primary_id char(36)     NOT NULL REFERENCES spring_session (primary_id) ON DELETE CASCADE,
    attribute_name     varchar(200) NOT NULL,
    attribute_bytes    bytea        NOT NULL,
    PRIMARY KEY (session_primary_id, attribute_name)
);

-- ShedLock
CREATE TABLE shedlock (
    name       varchar(64)  NOT NULL PRIMARY KEY,
    lock_until timestamptz  NOT NULL,
    locked_at  timestamptz  NOT NULL,
    locked_by  varchar(255) NOT NULL
);

-- ---------------------------------------------------------------------------
-- 2. Проекты и задачи
-- ---------------------------------------------------------------------------

CREATE TABLE project (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid         NOT NULL REFERENCES organization (id),
    name            varchar(200) NOT NULL,
    description     varchar(2000),
    owner_id        uuid         REFERENCES employee (id),
    planned_start   date,
    planned_end     date,
    status          varchar(20)  NOT NULL DEFAULT 'ACTIVE',
    external_id     varchar(120),
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz,
    version         bigint       NOT NULL DEFAULT 0,
    CONSTRAINT project_status_chk CHECK (status IN ('ACTIVE', 'ARCHIVED'))
);
CREATE INDEX project_org_idx ON project (organization_id, status);
CREATE INDEX project_owner_idx ON project (owner_id);

CREATE TABLE project_member (
    project_id  uuid        NOT NULL REFERENCES project (id),
    employee_id uuid        NOT NULL REFERENCES employee (id),
    created_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (project_id, employee_id)
);
CREATE INDEX project_member_employee_idx ON project_member (employee_id);

CREATE TABLE task (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid          NOT NULL REFERENCES organization (id),
    project_id      uuid          NOT NULL REFERENCES project (id),
    title           varchar(300)  NOT NULL,
    description     varchar(4000),
    assignee_id     uuid          REFERENCES employee (id),
    priority        varchar(20)   NOT NULL DEFAULT 'NORMAL',
    estimate_hours  numeric(5, 1),
    planned_start   date,
    due_date        date,
    status          varchar(20)   NOT NULL DEFAULT 'TODO',
    reopen_count    int           NOT NULL DEFAULT 0,
    completed_at    timestamptz,
    archived_at     timestamptz,
    external_id     varchar(120),
    created_at      timestamptz   NOT NULL DEFAULT now(),
    updated_at      timestamptz,
    version         bigint        NOT NULL DEFAULT 0,
    CONSTRAINT task_priority_chk CHECK (priority IN ('LOW', 'NORMAL', 'HIGH', 'CRITICAL')),
    CONSTRAINT task_status_chk CHECK (status IN ('TODO', 'IN_PROGRESS', 'REVIEW', 'DONE')),
    CONSTRAINT task_estimate_range CHECK (estimate_hours IS NULL OR (estimate_hours >= 0.5 AND estimate_hours <= 200))
);
CREATE INDEX task_project_idx ON task (project_id, status);
CREATE INDEX task_assignee_idx ON task (assignee_id, status);
CREATE INDEX task_due_idx ON task (organization_id, due_date);
CREATE UNIQUE INDEX task_org_external_uq ON task (organization_id, external_id) WHERE external_id IS NOT NULL;

CREATE TABLE task_event (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid         NOT NULL REFERENCES organization (id),
    task_id         uuid         NOT NULL REFERENCES task (id),
    type            varchar(40)  NOT NULL,
    from_value      varchar(200),
    to_value        varchar(200),
    actor_id        uuid         REFERENCES employee (id),
    at              timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT task_event_type_chk CHECK (type IN ('CREATED', 'STATUS_CHANGED', 'REOPENED', 'ASSIGNEE_CHANGED', 'ESTIMATE_CHANGED', 'DUE_CHANGED', 'ARCHIVED', 'UPDATED'))
);
CREATE INDEX task_event_task_idx ON task_event (task_id, at DESC);

-- ---------------------------------------------------------------------------
-- 3. Сигналы
-- ---------------------------------------------------------------------------

CREATE TABLE time_entry (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid          NOT NULL REFERENCES organization (id),
    employee_id     uuid          NOT NULL REFERENCES employee (id),
    date            date          NOT NULL,
    hours           numeric(4, 1) NOT NULL,
    source          varchar(20)   NOT NULL DEFAULT 'MANUAL',
    task_id         uuid          REFERENCES task (id),
    created_at      timestamptz   NOT NULL DEFAULT now(),
    updated_at      timestamptz,
    version         bigint        NOT NULL DEFAULT 0,
    CONSTRAINT time_entry_hours_chk CHECK (hours >= 0 AND hours <= 24),
    CONSTRAINT time_entry_source_chk CHECK (source IN ('MANUAL', 'IMPORT', 'TASK'))
);
CREATE UNIQUE INDEX time_entry_emp_date_task_uq ON time_entry (employee_id, date, task_id) WHERE task_id IS NOT NULL;
CREATE UNIQUE INDEX time_entry_emp_date_uq ON time_entry (employee_id, date) WHERE task_id IS NULL;
CREATE INDEX time_entry_org_date_idx ON time_entry (organization_id, date);

CREATE TABLE absence (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid         NOT NULL REFERENCES organization (id),
    employee_id     uuid         NOT NULL REFERENCES employee (id),
    date_from       date         NOT NULL,
    date_to         date         NOT NULL,
    type            varchar(20)  NOT NULL,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz,
    version         bigint       NOT NULL DEFAULT 0,
    CONSTRAINT absence_type_chk CHECK (type IN ('VACATION', 'SICK', 'OTHER')),
    CONSTRAINT absence_range_chk CHECK (date_to >= date_from)
);
CREATE INDEX absence_employee_idx ON absence (employee_id, date_from);

CREATE TABLE manager_rating (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid         NOT NULL REFERENCES organization (id),
    employee_id     uuid         NOT NULL REFERENCES employee (id),
    rated_by        uuid         NOT NULL REFERENCES employee (id),
    period          date         NOT NULL,
    rating          smallint     NOT NULL,
    comment         varchar(1000),
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz,
    version         bigint       NOT NULL DEFAULT 0,
    CONSTRAINT manager_rating_range_chk CHECK (rating BETWEEN 1 AND 5),
    CONSTRAINT manager_rating_period_chk CHECK (EXTRACT(DAY FROM period) = 1)
);
CREATE UNIQUE INDEX manager_rating_emp_period_uq ON manager_rating (employee_id, period);

CREATE TABLE kpi_record (
    id                      uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id         uuid          NOT NULL REFERENCES organization (id),
    employee_id             uuid          NOT NULL REFERENCES employee (id),
    period                  date          NOT NULL,
    kpi                     numeric(5, 2) NOT NULL,
    on_time_rate            numeric(5, 4),
    reopen_rate             numeric(5, 4),
    rating_norm             numeric(5, 4),
    weights                 jsonb,
    manager_rating_missing  boolean       NOT NULL DEFAULT false,
    computed_at             timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT kpi_period_chk CHECK (EXTRACT(DAY FROM period) = 1),
    CONSTRAINT kpi_range_chk CHECK (kpi >= 0 AND kpi <= 100)
);
CREATE UNIQUE INDEX kpi_record_emp_period_uq ON kpi_record (employee_id, period);

CREATE TABLE signal_snapshot (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    employee_id     uuid        NOT NULL REFERENCES employee (id),
    computed_at     timestamptz NOT NULL DEFAULT now(),
    features        jsonb       NOT NULL,
    measured        jsonb       NOT NULL,
    coverage        smallint    NOT NULL
);
CREATE INDEX signal_snapshot_emp_idx ON signal_snapshot (employee_id, computed_at DESC);

-- ---------------------------------------------------------------------------
-- 4. Опросы и встречи
-- ---------------------------------------------------------------------------

CREATE TABLE pulse_template (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    version         int         NOT NULL,
    questions       jsonb       NOT NULL,
    notice_text     text        NOT NULL,
    active          boolean     NOT NULL DEFAULT true,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz,
    CONSTRAINT pulse_template_version_positive CHECK (version > 0)
);
CREATE UNIQUE INDEX pulse_template_active_uq ON pulse_template (organization_id) WHERE active;

CREATE TABLE pulse_schedule (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    frequency       varchar(20) NOT NULL DEFAULT 'WEEKLY',
    weekday         smallint    NOT NULL DEFAULT 1,
    window_days     smallint    NOT NULL DEFAULT 2,
    enabled         boolean     NOT NULL DEFAULT false,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz,
    CONSTRAINT pulse_schedule_freq_chk CHECK (frequency IN ('WEEKLY', 'BIWEEKLY', 'MONTHLY')),
    CONSTRAINT pulse_schedule_weekday_chk CHECK (weekday BETWEEN 1 AND 7),
    CONSTRAINT pulse_schedule_window_chk CHECK (window_days BETWEEN 1 AND 14)
);
CREATE UNIQUE INDEX pulse_schedule_org_uq ON pulse_schedule (organization_id);

CREATE TABLE pulse_round (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    template_id     uuid        NOT NULL REFERENCES pulse_template (id),
    opens_at        timestamptz NOT NULL,
    closes_at       timestamptz NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pulse_round_window_chk CHECK (closes_at > opens_at)
);
CREATE INDEX pulse_round_org_idx ON pulse_round (organization_id, opens_at DESC);

CREATE TABLE pulse_response (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    round_id        uuid        NOT NULL REFERENCES pulse_round (id),
    employee_id     uuid        NOT NULL REFERENCES employee (id),
    answers         jsonb       NOT NULL,
    submitted_at    timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX pulse_response_round_emp_uq ON pulse_response (round_id, employee_id);

CREATE TABLE one_on_one (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid         NOT NULL REFERENCES organization (id),
    employee_id     uuid         NOT NULL REFERENCES employee (id),
    organizer_id    uuid         NOT NULL REFERENCES employee (id),
    scheduled_at    timestamptz  NOT NULL,
    topic           varchar(500),
    status          varchar(20)  NOT NULL DEFAULT 'PLANNED',
    notes           text,
    completed_at    timestamptz,
    late_confirmed  boolean      NOT NULL DEFAULT false,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz,
    version         bigint       NOT NULL DEFAULT 0,
    CONSTRAINT one_on_one_status_chk CHECK (status IN ('PLANNED', 'COMPLETED', 'CANCELLED', 'MISSED'))
);
CREATE INDEX one_on_one_employee_idx ON one_on_one (employee_id, scheduled_at DESC);
CREATE INDEX one_on_one_organizer_idx ON one_on_one (organizer_id, scheduled_at DESC);

-- ---------------------------------------------------------------------------
-- 5. Риск и рекомендации
-- ---------------------------------------------------------------------------

CREATE TABLE risk_snapshot (
    id                      uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id         uuid         NOT NULL REFERENCES organization (id),
    employee_id             uuid         NOT NULL REFERENCES employee (id),
    computed_at             timestamptz  NOT NULL DEFAULT now(),
    score                   smallint,
    level                   varchar(10)  NOT NULL,
    features                jsonb        NOT NULL,
    factors                 jsonb,
    coverage                smallint     NOT NULL,
    algorithm               varchar(30)  NOT NULL,
    model_version           varchar(60),
    data_origin             varchar(20),
    source                  varchar(10)  NOT NULL,
    feature_schema_version  smallint     NOT NULL DEFAULT 1,
    trigger                 varchar(20)  NOT NULL,
    CONSTRAINT risk_snapshot_level_chk CHECK (level IN ('LOW', 'MEDIUM', 'HIGH', 'NONE')),
    CONSTRAINT risk_snapshot_source_chk CHECK (source IN ('ML', 'FALLBACK')),
    CONSTRAINT risk_snapshot_trigger_chk CHECK (trigger IN ('NIGHTLY', 'EVENT', 'MANUAL', 'SETTINGS', 'IMPORT')),
    CONSTRAINT risk_snapshot_algorithm_chk CHECK (algorithm IN ('LOGREG', 'RANDOM_FOREST', 'GRADIENT_BOOSTING', 'RULES')),
    CONSTRAINT risk_snapshot_score_chk CHECK (score IS NULL OR (score >= 0 AND score <= 100))
);
CREATE INDEX risk_snapshot_emp_idx ON risk_snapshot (employee_id, computed_at DESC);
CREATE INDEX risk_snapshot_org_idx ON risk_snapshot (organization_id, computed_at DESC);

CREATE TABLE risk_current (
    employee_id     uuid PRIMARY KEY REFERENCES employee (id),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    snapshot_id     uuid        NOT NULL REFERENCES risk_snapshot (id),
    level           varchar(10) NOT NULL,
    score           smallint,
    updated_at      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX risk_current_org_level_idx ON risk_current (organization_id, level, score DESC);

CREATE TABLE recommendation (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id  uuid          NOT NULL REFERENCES organization (id),
    employee_id      uuid          NOT NULL REFERENCES employee (id),
    segment          varchar(30)   NOT NULL,
    suggested        jsonb         NOT NULL,
    risk_snapshot_id uuid          REFERENCES risk_snapshot (id),
    kpi              numeric(5, 2),
    is_current       boolean       NOT NULL DEFAULT true,
    computed_at      timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT recommendation_segment_chk CHECK (segment IN ('RETAIN_PRIORITY', 'SUPPORT_TALK', 'SUPPORT_PLAN', 'REWARD', 'WATCH', 'NONE', 'DATA_NEEDED'))
);
CREATE UNIQUE INDEX recommendation_current_uq ON recommendation (employee_id) WHERE is_current;

CREATE TABLE risk_recalc_job (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    status          varchar(20) NOT NULL DEFAULT 'QUEUED',
    total           int         NOT NULL DEFAULT 0,
    processed       int         NOT NULL DEFAULT 0,
    failed          int         NOT NULL DEFAULT 0,
    created_by      uuid        REFERENCES users (id),
    error           varchar(1000),
    created_at      timestamptz NOT NULL DEFAULT now(),
    finished_at     timestamptz,
    CONSTRAINT risk_recalc_job_status_chk CHECK (status IN ('QUEUED', 'RUNNING', 'DONE', 'FAILED'))
);

-- ---------------------------------------------------------------------------
-- 6. Действия, бюджет, уходы
-- ---------------------------------------------------------------------------

CREATE TABLE retention_measure_type (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid         NOT NULL REFERENCES organization (id),
    code            varchar(60)  NOT NULL,
    title           varchar(200) NOT NULL,
    active          boolean      NOT NULL DEFAULT true,
    sort            int          NOT NULL DEFAULT 0,
    created_at      timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX retention_measure_type_org_code_uq ON retention_measure_type (organization_id, code);

CREATE TABLE budget (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid          NOT NULL REFERENCES organization (id),
    department_id   uuid          REFERENCES department (id),
    period_start    date          NOT NULL,
    period_end      date          NOT NULL,
    amount          numeric(14, 2) NOT NULL,
    currency        varchar(3)       NOT NULL,
    created_at      timestamptz   NOT NULL DEFAULT now(),
    updated_at      timestamptz,
    version         bigint        NOT NULL DEFAULT 0,
    CONSTRAINT budget_amount_non_negative CHECK (amount >= 0),
    CONSTRAINT budget_period_chk CHECK (period_end >= period_start)
);
CREATE INDEX budget_org_period_idx ON budget (organization_id, period_start);

CREATE TABLE hr_action (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id  uuid          NOT NULL REFERENCES organization (id),
    employee_id      uuid          NOT NULL REFERENCES employee (id),
    type             varchar(30)   NOT NULL,
    measure_type_id  uuid          REFERENCES retention_measure_type (id),
    title            varchar(300)  NOT NULL,
    description      varchar(4000) NOT NULL,
    proposed_by      uuid          NOT NULL REFERENCES users (id),
    responsible_id   uuid          REFERENCES employee (id),
    due_date         date,
    reward_level     varchar(1),
    amount           numeric(14, 2),
    currency         varchar(3),
    basis            jsonb,
    status           varchar(20)   NOT NULL DEFAULT 'PROPOSED',
    decided_by       uuid          REFERENCES users (id),
    decided_at       timestamptz,
    decision_comment varchar(2000),
    outcome          varchar(20),
    outcome_comment  varchar(2000),
    done_at          timestamptz,
    over_budget      boolean       NOT NULL DEFAULT false,
    self_approved    boolean       NOT NULL DEFAULT false,
    budget_id        uuid          REFERENCES budget (id),
    created_at       timestamptz   NOT NULL DEFAULT now(),
    updated_at       timestamptz,
    version          bigint        NOT NULL DEFAULT 0,
    CONSTRAINT hr_action_type_chk CHECK (type IN ('RETENTION_MEASURE', 'BONUS')),
    CONSTRAINT hr_action_status_chk CHECK (status IN ('PROPOSED', 'APPROVED', 'REJECTED', 'CANCELLED', 'DONE')),
    CONSTRAINT hr_action_level_chk CHECK (reward_level IS NULL OR reward_level IN ('S', 'M', 'L')),
    CONSTRAINT hr_action_outcome_chk CHECK (outcome IS NULL OR outcome IN ('EFFECTIVE', 'PARTIAL', 'NOT_EFFECTIVE', 'UNKNOWN')),
    CONSTRAINT hr_action_description_len CHECK (char_length(description) >= 10),
    CONSTRAINT hr_action_bonus_amount_req CHECK (type <> 'BONUS' OR amount IS NOT NULL),
    CONSTRAINT hr_action_amount_non_negative CHECK (amount IS NULL OR amount >= 0)
);
CREATE INDEX hr_action_org_status_idx ON hr_action (organization_id, status, created_at DESC);
CREATE INDEX hr_action_employee_idx ON hr_action (employee_id, created_at DESC);
CREATE INDEX hr_action_proposed_by_idx ON hr_action (proposed_by);

CREATE TABLE hr_action_event (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    action_id       uuid        NOT NULL REFERENCES hr_action (id),
    type            varchar(40) NOT NULL,
    actor_id        uuid        REFERENCES users (id),
    from_status     varchar(20),
    to_status       varchar(20),
    payload         jsonb,
    at              timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX hr_action_event_action_idx ON hr_action_event (action_id, at);

CREATE TABLE action_followup (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id  uuid        NOT NULL REFERENCES organization (id),
    action_id        uuid        NOT NULL REFERENCES hr_action (id),
    days             smallint    NOT NULL,
    risk_snapshot_id uuid        REFERENCES risk_snapshot (id),
    score_delta      smallint,
    created_at       timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT action_followup_days_chk CHECK (days IN (30, 60, 90))
);
CREATE UNIQUE INDEX action_followup_action_days_uq ON action_followup (action_id, days);

CREATE TABLE exit_event (
    id                    uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id       uuid        NOT NULL REFERENCES organization (id),
    employee_id           uuid        NOT NULL REFERENCES employee (id),
    left_at               date        NOT NULL,
    type                  varchar(20) NOT NULL,
    reason_category       varchar(60),
    comment               varchar(2000),
    risk_level_90d_before varchar(10),
    created_at            timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT exit_event_type_chk CHECK (type IN ('VOLUNTARY', 'INVOLUNTARY', 'OTHER'))
);
CREATE UNIQUE INDEX exit_event_employee_uq ON exit_event (employee_id);

-- ---------------------------------------------------------------------------
-- 7. Импорт, уведомления, аудит, аналитика
-- ---------------------------------------------------------------------------

CREATE TABLE import_job (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid         NOT NULL REFERENCES organization (id),
    entity          varchar(30)  NOT NULL,
    file_name       varchar(300) NOT NULL,
    status          varchar(20)  NOT NULL DEFAULT 'QUEUED',
    created_by      uuid         REFERENCES users (id),
    total           int          NOT NULL DEFAULT 0,
    created_count   int          NOT NULL DEFAULT 0,
    updated_count   int          NOT NULL DEFAULT 0,
    skipped_count   int          NOT NULL DEFAULT 0,
    error_count     int          NOT NULL DEFAULT 0,
    report_path     varchar(500),
    started_at      timestamptz,
    finished_at     timestamptz,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT import_job_entity_chk CHECK (entity IN ('employees', 'tasks', 'time_entries', 'absences')),
    CONSTRAINT import_job_status_chk CHECK (status IN ('QUEUED', 'RUNNING', 'DONE', 'FAILED'))
);
CREATE INDEX import_job_org_idx ON import_job (organization_id, created_at DESC);

CREATE TABLE notification (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid         NOT NULL REFERENCES organization (id),
    user_id         uuid         NOT NULL REFERENCES users (id),
    type            varchar(50)  NOT NULL,
    title           varchar(300) NOT NULL,
    body            varchar(2000),
    link            varchar(500),
    created_at      timestamptz  NOT NULL DEFAULT now(),
    read_at         timestamptz
);
CREATE INDEX notification_user_idx ON notification (user_id, read_at, created_at DESC);

CREATE TABLE audit_log (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid         NOT NULL REFERENCES organization (id),
    at              timestamptz  NOT NULL DEFAULT now(),
    actor_id        uuid,
    event_type      varchar(50)  NOT NULL,
    object_type     varchar(50),
    object_id       varchar(100),
    details         jsonb,
    ip              varchar(60)
);
CREATE INDEX audit_log_org_at_idx ON audit_log (organization_id, at DESC);
CREATE INDEX audit_log_event_idx ON audit_log (organization_id, event_type, at DESC);
CREATE INDEX audit_log_object_idx ON audit_log (object_id);

CREATE OR REPLACE FUNCTION audit_log_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'audit_log is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER audit_log_no_update BEFORE UPDATE OR DELETE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION audit_log_immutable();

CREATE TABLE salary_access_log (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    at              timestamptz NOT NULL DEFAULT now(),
    actor_id        uuid        NOT NULL,
    employee_id     uuid        NOT NULL REFERENCES employee (id),
    screen          varchar(100)
);
CREATE INDEX salary_access_log_employee_idx ON salary_access_log (employee_id, at DESC);

CREATE TABLE analytics_event (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    at              timestamptz NOT NULL DEFAULT now(),
    user_id         uuid,
    role            varchar(20),
    session_id      varchar(100),
    name            varchar(60) NOT NULL,
    properties      jsonb,
    route           varchar(300)
);
CREATE INDEX analytics_event_org_at_idx ON analytics_event (organization_id, at DESC);
CREATE INDEX analytics_event_name_idx ON analytics_event (organization_id, name, at DESC);

CREATE TABLE idempotency_key (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid         NOT NULL REFERENCES organization (id),
    key             varchar(200) NOT NULL,
    user_id         uuid         NOT NULL,
    response_hash   varchar(120),
    created_at      timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX idempotency_key_uq ON idempotency_key (organization_id, user_id, key);

-- ---------------------------------------------------------------------------
-- 8. Единые технические колонки
--    Все доменные таблицы имеют updated_at и version, чтобы сущности могли
--    наследовать общий BaseEntity без расхождений с ddl-auto=validate.
-- ---------------------------------------------------------------------------
DO $$
DECLARE
    t text;
    tables text[] := ARRAY[
        'invitation', 'project_member', 'task_event', 'signal_snapshot',
        'pulse_template', 'pulse_schedule', 'pulse_round', 'pulse_response',
        'risk_snapshot', 'risk_current', 'recommendation', 'risk_recalc_job',
        'retention_measure_type', 'hr_action_event', 'action_followup', 'exit_event',
        'import_job', 'notification', 'audit_log', 'salary_access_log',
        'analytics_event', 'idempotency_key', 'holiday'
    ];
BEGIN
    FOREACH t IN ARRAY tables LOOP
        IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = t AND column_name = 'updated_at') THEN
            EXECUTE format('ALTER TABLE %I ADD COLUMN updated_at timestamptz', t);
        END IF;
        IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = t AND column_name = 'version') THEN
            EXECUTE format('ALTER TABLE %I ADD COLUMN version bigint NOT NULL DEFAULT 0', t);
        END IF;
    END LOOP;
END $$;
