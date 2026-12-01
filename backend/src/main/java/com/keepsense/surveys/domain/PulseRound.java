package com.keepsense.surveys.domain;

import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** Раунд пульса (FR-SRV-2, FR-SRV-4): открывается планировщиком, живёт до конца окна ответа. */
@Getter
@Setter
@Entity
@Table(name = "pulse_round")
public class PulseRound extends BaseEntity {

    @Column(name = "template_id", nullable = false)
    private UUID templateId;

    @Column(name = "opens_at", nullable = false)
    private Instant opensAt;

    @Column(name = "closes_at", nullable = false)
    private Instant closesAt;

    /** Сколько пользователей приглашено — знаменатель доли ответивших (FR-SRV-6). */
    @Column(name = "invited_count", nullable = false)
    private int invitedCount;

    /** Когда последний раз рассылали напоминание: не чаще раза в день (PulseReminder). */
    @Column(name = "last_reminder_at")
    private Instant lastReminderAt;

    public boolean isOpen(Instant now) {
        return !now.isBefore(opensAt) && !now.isAfter(closesAt);
    }
}
