package com.keepsense.org.domain;

import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/** Организация-клиент. В MVP одна на инсталляцию (решение 16.1). */
@Getter
@Setter
@Entity
@Table(name = "organization")
public class Organization extends BaseEntity {

    @Column(nullable = false, length = 200)
    private String name;

    @Column(nullable = false, length = 3)
    private String currency = "KGS";

    @Column(nullable = false, length = 64)
    private String timezone = "Asia/Bishkek";

    @Column(name = "work_days_mask", nullable = false)
    private short workDaysMask = 62;

    @Column(name = "work_hours_per_day", nullable = false, precision = 4, scale = 2)
    private BigDecimal workHoursPerDay = new BigDecimal("8.00");

    public java.time.ZoneId zoneId() {
        return java.time.ZoneId.of(timezone);
    }
}
