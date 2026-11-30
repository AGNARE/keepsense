-- V2: технические колонки таблиц сигналов (DEV-GUIDE §4).
--
-- В V1 таблицы kpi_record и signal_snapshot создавались без полного набора служебных колонок:
--   * kpi_record   — не попала в блок «Единые технические колонки» (раздел 8 V1);
--   * signal_snapshot — получила updated_at/version, но не created_at.
-- Без этих колонок сущности не могут наследовать shared.domain.BaseEntity, а ddl-auto=validate
-- требует полного совпадения. Добавляем колонки миграцией, V1 не редактируем.

ALTER TABLE kpi_record ADD COLUMN IF NOT EXISTS created_at timestamptz NOT NULL DEFAULT now();
ALTER TABLE kpi_record ADD COLUMN IF NOT EXISTS updated_at timestamptz;
ALTER TABLE kpi_record ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0;

ALTER TABLE signal_snapshot ADD COLUMN IF NOT EXISTS created_at timestamptz NOT NULL DEFAULT now();

-- task_event: V1 добавила только updated_at/version, а истории задачи нужен created_at (BaseEntity).
ALTER TABLE task_event ADD COLUMN IF NOT EXISTS created_at timestamptz NOT NULL DEFAULT now();
