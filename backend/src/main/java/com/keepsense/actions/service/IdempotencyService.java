package com.keepsense.actions.service;

import com.keepsense.actions.domain.IdempotencyKey;
import com.keepsense.actions.repo.IdempotencyKeyRepository;
import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.error.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Идемпотентность POST-создания (6.6, хранение 24 ч). Ключ уникален в рамках организации и пользователя.
 *
 * <p>Каждый метод идёт в отдельной транзакции ({@code REQUIRES_NEW}): запись о ключе сохраняется сразу,
 * а если основная операция упадёт — {@link #release} удалит её, и клиент сможет повторить запрос.
 */
@Service
public class IdempotencyService {

    public static final Duration TTL = Duration.ofHours(24);
    private static final String ACTION_PREFIX = "action:";

    private final IdempotencyKeyRepository repository;

    public IdempotencyService(IdempotencyKeyRepository repository) {
        this.repository = repository;
    }

    /**
     * Захватить ключ.
     *
     * @return id ранее созданного действия, если ключ уже использован в пределах 24 ч
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<UUID> claim(UUID organizationId, UUID userId, String key) {
        Instant now = Instant.now();
        repository.deleteByOrganizationIdAndUserIdAndKeyAndCreatedAtBefore(
                organizationId, userId, key, now.minus(TTL));
        Optional<IdempotencyKey> existing =
                repository.findByOrganizationIdAndUserIdAndKey(organizationId, userId, key);
        if (existing.isPresent()) {
            return Optional.of(parseActionId(existing.get()));
        }
        IdempotencyKey created = new IdempotencyKey();
        created.setOrganizationId(organizationId);
        created.setUserId(userId);
        created.setKey(key);
        try {
            repository.saveAndFlush(created);
        } catch (DataIntegrityViolationException raced) {
            // Параллельный запрос с тем же ключом успел раньше: читаем его результат.
            return repository
                    .findByOrganizationIdAndUserIdAndKey(organizationId, userId, key)
                    .map(this::parseActionId);
        }
        return Optional.empty();
    }

    /** Сохранить ссылку на созданное действие, чтобы повторный запрос вернул тот же результат. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void complete(UUID organizationId, UUID userId, String key, UUID actionId) {
        repository.findByOrganizationIdAndUserIdAndKey(organizationId, userId, key).ifPresent(row -> {
            row.setResponseHash(ACTION_PREFIX + actionId);
            repository.save(row);
        });
    }

    /** Освободить ключ, если создать действие не удалось: повтор запроса должен снова попробовать. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void release(UUID organizationId, UUID userId, String key) {
        repository.findByOrganizationIdAndUserIdAndKey(organizationId, userId, key).ifPresent(repository::delete);
    }

    private UUID parseActionId(IdempotencyKey row) {
        String hash = row.getResponseHash();
        if (hash == null || !hash.startsWith(ACTION_PREFIX)) {
            // Ключ захвачен, но ответ ещё не записан: параллельный запрос в процессе.
            throw new ApiException(
                    ApiErrorCode.CONFLICT_VERSION, "Запрос с этим ключом уже выполняется. Повторите через секунду");
        }
        try {
            return UUID.fromString(hash.substring(ACTION_PREFIX.length()));
        } catch (IllegalArgumentException invalid) {
            throw new ApiException(ApiErrorCode.INTERNAL_ERROR, "Повреждён ключ идемпотентности");
        }
    }
}