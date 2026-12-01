-- M5: опросы, встречи 1:1, уведомления (ТЗ 4.4, 4.5, 4.12; раздел 7.4).
-- Схема V1 уже содержит таблицы; здесь добавляются только колонки, которых не хватало для правил этапа.

-- FR-SRV-3: черновик ответа можно сохранять и править, после отправки — нельзя.
ALTER TABLE pulse_response ADD COLUMN draft boolean NOT NULL DEFAULT false;

-- FR-SRV-6: доля ответивших = ответившие / приглашённые. Приглашённые фиксируются в момент создания раунда.
ALTER TABLE pulse_round ADD COLUMN invited_count int NOT NULL DEFAULT 0;
-- FR-SRV-2 / PulseReminder: одно напоминание в день на раунд.
ALTER TABLE pulse_round ADD COLUMN last_reminder_at timestamptz;

-- FR-1ON1-3: MISSED ставится только если организатор получил напоминание в день встречи и через 3 дня.
ALTER TABLE one_on_one ADD COLUMN reminder_day_sent_at timestamptz;
ALTER TABLE one_on_one ADD COLUMN reminder_plus3_sent_at timestamptz;

-- FR-NTF-1: «интерфейс не врёт о доставке» — факт отправки письма хранится рядом с уведомлением.
ALTER TABLE notification ADD COLUMN email_sent boolean NOT NULL DEFAULT false;

-- Выборки агрегатов пульса и признака satisfaction (ТЗ 5.5) идут по сотруднику и интервалу.
CREATE INDEX pulse_response_employee_idx ON pulse_response (employee_id, submitted_at DESC);
CREATE INDEX pulse_response_round_submitted_idx ON pulse_response (round_id) WHERE draft = false;
CREATE INDEX one_on_one_org_status_idx ON one_on_one (organization_id, status, scheduled_at);
CREATE INDEX analytics_event_user_idx ON analytics_event (organization_id, user_id, at DESC);
