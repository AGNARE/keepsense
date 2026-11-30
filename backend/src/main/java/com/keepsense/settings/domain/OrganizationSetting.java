package com.keepsense.settings.domain;

import com.fasterxml.jackson.databind.JsonNode;
import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Пара ключ/значение настроек организации (FR-SET-2). Значения переопределяют конфигурацию по умолчанию. */
@Getter
@Setter
@Entity
@Table(name = "organization_settings")
public class OrganizationSetting extends BaseEntity {

    @Column(name = "key", nullable = false, length = 100)
    private String key;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "value", nullable = false)
    private JsonNode value;

    @Column(name = "updated_by")
    private UUID updatedBy;
}
