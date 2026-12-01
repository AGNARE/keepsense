package com.keepsense.analytics.domain;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Клиентское событие аналитики (D-101, раздел 7.7). Хранение 13 месяцев; сервер дополняет пользователя, роль,
 * организацию и время.
 *
 * <p>Не наследует {@code BaseEntity}: у таблицы нет {@code created_at} — есть {@code at} (время события).
 */
@Getter
@Setter
@Entity
@Table(name = "analytics_event")
public class AnalyticsEvent {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id = UUID.randomUUID();

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "at", nullable = false)
    private Instant at;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "role", length = 20)
    private String role;

    @Column(name = "session_id", length = 100)
    private String sessionId;

    @Column(name = "name", nullable = false, length = 60)
    private String name;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "properties")
    private JsonNode properties;

    @Column(name = "route", length = 300)
    private String route;
}
