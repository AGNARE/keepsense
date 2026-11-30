package com.keepsense.org.domain;

import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** Подразделение: дерево до 3 уровней (FR-ORG-1). */
@Getter
@Setter
@Entity
@Table(name = "department")
public class Department extends BaseEntity {

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "parent_id")
    private UUID parentId;
}
