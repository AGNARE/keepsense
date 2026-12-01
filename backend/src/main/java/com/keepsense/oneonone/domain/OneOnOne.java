package com.keepsense.oneonone.domain;

import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * Встреча 1:1 (ТЗ 4.5, 7.4). Заметки видит только автор — организатор (FR-1ON1-4); HR видит факт, дату и статус.
 */
@Getter
@Setter
@Entity
@Table(name = "one_on_one")
public class OneOnOne extends BaseEntity {

    @Column(name = "employee_id", nullable = false)
    private UUID employeeId;

    @Column(name = "organizer_id", nullable = false)
    private UUID organizerId;

    @Column(name = "scheduled_at", nullable = false)
    private Instant scheduledAt;

    @Column(name = "topic", length = 500)
    private String topic;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private OneOnOneStatus status = OneOnOneStatus.PLANNED;

    /** Текст заметок: отдаётся только организатору (FR-1ON1-4). */
    @Column(name = "notes")
    private String notes;

    @Column(name = "completed_at")
    private Instant completedAt;

    /** «Состоялась» после автопометки MISSED в течение 14 дней (FR-1ON1-3). */
    @Column(name = "late_confirmed", nullable = false)
    private boolean lateConfirmed;

    /** Напоминание в день встречи — обязательное условие автопометки MISSED (FR-1ON1-3). */
    @Column(name = "reminder_day_sent_at")
    private Instant reminderDaySentAt;

    /** Напоминание через 3 дня — второе условие автопометки MISSED (FR-1ON1-3). */
    @Column(name = "reminder_plus3_sent_at")
    private Instant reminderPlus3SentAt;
}
