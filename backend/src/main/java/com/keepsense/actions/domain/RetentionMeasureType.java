package com.keepsense.actions.domain;

import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** Справочник типовых мер удержания (FR-ACT-1): 9 видов, создаются при bootstrap организации. */
@Getter
@Setter
@Entity
@Table(name = "retention_measure_type")
public class RetentionMeasureType extends BaseEntity {

    @Column(name = "code", nullable = false, length = 60)
    private String code;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "sort", nullable = false)
    private int sort;
}