package com.keepsense.imports.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Хранит сущность импорта кодом ({@code employees}, {@code tasks}…), как того требует ограничение
 * {@code import_job_entity_chk} из V1, а не именем enum.
 */
@Converter
public class ImportEntityConverter implements AttributeConverter<ImportEntity, String> {

    @Override
    public String convertToDatabaseColumn(ImportEntity attribute) {
        return attribute == null ? null : attribute.code();
    }

    @Override
    public ImportEntity convertToEntityAttribute(String value) {
        return value == null ? null : ImportEntity.fromCode(value);
    }
}
