-- V6: аудит может фиксировать события до аутентификации (например, неудачный вход по неизвестной почте),
-- когда организация ещё не определена. Поэтому organization_id в audit_log допускает NULL.
ALTER TABLE audit_log ALTER COLUMN organization_id DROP NOT NULL;

-- Индекс по событию и времени уже есть; добавим поиск по диапазону времени без организации (pre-auth события).
CREATE INDEX IF NOT EXISTS audit_log_at_idx ON audit_log (at DESC);
