package com.keepsense.surveys.domain;

import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** Расписание пульса (FR-SRV-2): периодичность, день недели, окно ответа, включено/выключено. */
@Getter
@Setter
@Entity
@Table(name = "pulse_schedule")
public class PulseSchedule extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "frequency", nullable = false, length = 20)
    private PulseFrequency frequency = PulseFrequency.WEEKLY;

    /** День недели по ISO: 1 — понедельник … 7 — воскресенье. */
    @Column(name = "weekday", nullable = false)
    private short weekday = 1;

    /** Окно ответа в днях: сколько дней раунд остаётся открытым. */
    @Column(name = "window_days", nullable = false)
    private short windowDays = 2;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;
}
