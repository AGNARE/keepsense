-- M6: импорт CSV (ТЗ 4.11, FR-IMP-1…8; раздел 7.7).
--
-- Таблица import_job создана в V1 — её структуры достаточно для истории, прогресса и счётчиков.
-- Здесь добавлено только то, чего не хватало:
--   1) внешний ключ идемпотентности для часов и отсутствий (у сотрудников и задач external_id был в V1);
--   2) таблица import_error — отчёт об ошибках строится из неё, а не из файла на диске.

ALTER TABLE time_entry ADD COLUMN IF NOT EXISTS external_id varchar(120);
ALTER TABLE absence ADD COLUMN IF NOT EXISTS external_id varchar(120);

CREATE UNIQUE INDEX IF NOT EXISTS time_entry_org_external_uq
    ON time_entry (organization_id, external_id) WHERE external_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS absence_org_external_uq
    ON absence (organization_id, external_id) WHERE external_id IS NOT NULL;

-- История импортов открывается списком «сначала новые» (FR-IMP-8).
CREATE INDEX IF NOT EXISTS import_job_org_created_idx ON import_job (organization_id, created_at DESC);

CREATE TABLE import_error (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid         NOT NULL REFERENCES organization (id),
    import_job_id   uuid         NOT NULL REFERENCES import_job (id) ON DELETE CASCADE,
    row_number      int          NOT NULL,
    column_name     varchar(120),
    message         varchar(500) NOT NULL,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz,
    version         bigint       NOT NULL DEFAULT 0
);
CREATE INDEX import_error_job_idx ON import_error (import_job_id, row_number);
