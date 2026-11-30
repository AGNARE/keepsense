package com.keepsense.projects.domain;

import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * Проект (FR-PRJ-1). Удаления нет: статус {@code ARCHIVED} — единственный способ «убрать» проект.
 *
 * <p>Участники хранятся в {@code project_member} — таблица-связка без собственного {@code id}
 * и {@code organization_id}, поэтому она отображена как {@link ElementCollection}, а не как сущность
 * с {@code BaseEntity} (см. DECISIONS D-202).
 */
@Getter
@Setter
@Entity
@Table(name = "project")
public class Project extends BaseEntity {

    @Column(nullable = false, length = 200)
    private String name;

    @Column(length = 2000)
    private String description;

    @Column(name = "owner_id")
    private UUID ownerId;

    @Column(name = "planned_start")
    private LocalDate plannedStart;

    @Column(name = "planned_end")
    private LocalDate plannedEnd;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProjectStatus status = ProjectStatus.ACTIVE;

    @Column(name = "external_id", length = 120)
    private String externalId;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "project_member", joinColumns = @JoinColumn(name = "project_id"))
    @Column(name = "employee_id", nullable = false)
    private Set<UUID> memberIds = new LinkedHashSet<>();

    public boolean isArchived() {
        return status == ProjectStatus.ARCHIVED;
    }

    public boolean hasMember(UUID employeeId) {
        return memberIds.contains(employeeId);
    }
}
