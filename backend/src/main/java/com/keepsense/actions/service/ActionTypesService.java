package com.keepsense.actions.service;

import com.keepsense.actions.api.ActionTypeDto;
import com.keepsense.actions.domain.RetentionMeasureType;
import com.keepsense.actions.repo.RetentionMeasureTypeRepository;
import com.keepsense.shared.error.ApiException;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Справочник типовых мер удержания (FR-ACT-1). Девять видов создаются при bootstrap организации или лениво —
 * при первом обращении к справочнику, чтобы существующие организации не оставались без списка.
 */
@Service
@Transactional
public class ActionTypesService {

    private static final List<Seed> DEFAULTS = List.of(
            new Seed("ONE_ON_ONE_PERSPECTIVES", "Разговор 1:1 о перспективах", 10),
            new Seed("WORKLOAD_REVIEW", "Пересмотр нагрузки", 20),
            new Seed("TRAINING_CERTIFICATION", "Обучение/сертификация", 30),
            new Seed("ROLE_PROJECT_CHANGE", "Смена проекта/роли", 40),
            new Seed("MENTOR", "Наставник", 50),
            new Seed("FLEXIBLE_SCHEDULE", "Гибкий график", 60),
            new Seed("COMPENSATION_REVIEW", "Пересмотр условий оплаты", 70),
            new Seed("EXTRA_VACATION", "Дополнительный отпуск", 80),
            new Seed("OTHER", "Другое", 90));

    private record Seed(String code, String title, int sort) {}

    private final RetentionMeasureTypeRepository repository;

    public ActionTypesService(RetentionMeasureTypeRepository repository) {
        this.repository = repository;
    }

    public List<ActionTypeDto> list(UUID organizationId) {
        ensureSeeded(organizationId);
        return repository.findByOrganizationIdOrderBySortAsc(organizationId).stream()
                .filter(RetentionMeasureType::isActive)
                .map(type -> new ActionTypeDto(type.getId(), type.getCode(), type.getTitle(), type.isActive(), type.getSort()))
                .toList();
    }

    /** Вид меры по коду; неизвестный код — ошибка валидации поля. */
    public RetentionMeasureType require(UUID organizationId, String code) {
        ensureSeeded(organizationId);
        return repository
                .findByOrganizationIdAndCode(organizationId, code.trim().toUpperCase())
                .filter(RetentionMeasureType::isActive)
                .orElseThrow(() -> ApiException.validation("measureTypeCode", "Неизвестный вид меры"));
    }

    /** Идемпотентное наполнение справочника: повторный вызов ничего не дублирует. */
    public void ensureSeeded(UUID organizationId) {
        if (repository.countByOrganizationId(organizationId) > 0) {
            return;
        }
        for (Seed seed : DEFAULTS) {
            RetentionMeasureType type = new RetentionMeasureType();
            type.setOrganizationId(organizationId);
            type.setCode(seed.code());
            type.setTitle(seed.title());
            type.setSort(seed.sort());
            type.setActive(true);
            repository.save(type);
        }
    }
}