-- V3: приводим технические колонки всех доменных таблиц к единому виду.
-- Часть таблиц раздела 7 ТЗ создавалась без created_at (или updated_at/version), а сущности наследуют BaseEntity,
-- где эти колонки обязательны (ddl-auto: validate). Блок идемпотентен: добавляет только отсутствующее.

DO $$
DECLARE
    t text;
    tables text[] := ARRAY[
        'organization', 'organization_settings', 'holiday', 'department', 'employee', 'users', 'invitation',
        'project', 'project_member', 'task', 'task_event',
        'time_entry', 'absence', 'manager_rating', 'kpi_record', 'signal_snapshot',
        'pulse_template', 'pulse_schedule', 'pulse_round', 'pulse_response', 'one_on_one',
        'risk_snapshot', 'risk_current', 'recommendation', 'risk_recalc_job',
        'retention_measure_type', 'hr_action', 'hr_action_event', 'action_followup', 'budget', 'exit_event',
        'import_job', 'notification', 'audit_log', 'salary_access_log', 'analytics_event', 'idempotency_key'
    ];
BEGIN
    FOREACH t IN ARRAY tables LOOP
        IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = t AND column_name = 'created_at') THEN
            EXECUTE format('ALTER TABLE %I ADD COLUMN created_at timestamptz NOT NULL DEFAULT now()', t);
        END IF;
        IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = t AND column_name = 'updated_at') THEN
            EXECUTE format('ALTER TABLE %I ADD COLUMN updated_at timestamptz', t);
        END IF;
        IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = t AND column_name = 'version') THEN
            EXECUTE format('ALTER TABLE %I ADD COLUMN version bigint NOT NULL DEFAULT 0', t);
        END IF;
    END LOOP;
END $$;
