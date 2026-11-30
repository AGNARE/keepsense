package com.keepsense.actions.domain;

import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * Ключ идемпотентности POST-запросов (6.6, хранение 24 ч). В {@code response_hash} хранится ссылка на результат
 * в виде {@code action:<uuid>} — этого достаточно, чтобы повторить ответ на повторный запрос.
 */
@Getter
@Setter
@Entity
@Table(name = "idempotency_key")
public class IdempotencyKey extends BaseEntity {

    @Column(name = "key", nullable = false, length = 200)
    private String key;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "response_hash", length = 120)
    private String responseHash;
}