package com.keepsense.surveys.domain;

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
 * Шаблон пульса (FR-SRV-1, FR-SRV-5): 3–5 вопросов Лайкерта, версия и текст о том, как используются ответы.
 *
 * <p>Не наследует {@code BaseEntity}: в таблице {@code pulse_template} колонка {@code version} — это <b>версия
 * шаблона</b> (int, FR-SRV-1), а не техническая версия строки. Оптимистичной блокировки здесь нет: правка шаблона
 * создаёт новую версию, а не меняет существующую.
 */
@Getter
@Setter
@Entity
@Table(name = "pulse_template")
public class PulseTemplate {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id = UUID.randomUUID();

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /** Версия шаблона: 1, 2, 3… Активна ровно одна версия (уникальный индекс по active). */
    @Column(name = "version", nullable = false)
    private Integer version;

    /** Вопросы: {@code [{"id":"q1","text":"…"}]}. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "questions", nullable = false)
    private JsonNode questions;

    /** Текст «как используются ответы» на момент версии (FR-SRV-5, BR-PRIV-3). */
    @Column(name = "notice_text", nullable = false)
    private String noticeText;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt;
}
