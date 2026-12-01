package com.keepsense.imports.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.keepsense.imports.domain.ImportEntity;
import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.error.ApiException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Разбор CSV (FR-IMP-4): BOM, разделитель, синонимы заголовков и честная ошибка формата.
 * Проверяется без Spring и базы — это чистая функция разбора.
 */
class ImportParserTest {

    @Test
    @DisplayName("Точка с запятой, BOM и русские заголовки распознаются")
    void detectsSemicolonBomAndRussianHeaders() {
        String csv = "\uFEFFВнешний_ид;ФИО;E-mail;Оклад\n"
                + "E-1;Иванов Иван;ivanov@example.com;75000\n";

        ImportParser.ParsedFile parsed =
                ImportParser.parse(csv.getBytes(StandardCharsets.UTF_8), ImportEntity.EMPLOYEES);

        assertThat(parsed.columns()).containsExactly("external_id", "full_name", "email", "salary");
        assertThat(parsed.unmappedColumns()).isEmpty();
        assertThat(parsed.rows()).hasSize(1);
        assertThat(parsed.rows().getFirst().number()).isEqualTo(2);
        assertThat(parsed.rows().getFirst().get("full_name")).isEqualTo("Иванов Иван");
        assertThat(parsed.rows().getFirst().get("external_id")).isEqualTo("E-1");
    }

    @Test
    @DisplayName("Запятая и английские синонимы работают так же")
    void detectsCommaAndEnglishSynonyms() {
        String csv = "external_id,full_name,email,manager_external_id\n" + "E-2,Петров Пётр,petrov@example.com,E-1\n";

        ImportParser.ParsedFile parsed =
                ImportParser.parse(csv.getBytes(StandardCharsets.UTF_8), ImportEntity.EMPLOYEES);

        assertThat(parsed.columns()).contains("manager_external_id");
        assertThat(parsed.rows().getFirst().get("manager_external_id")).isEqualTo("E-1");
    }

    @Test
    @DisplayName("Неизвестные колонки попадают в unmappedColumns, а не ломают импорт")
    void reportsUnmappedColumns() {
        String csv = "external_id,ФИО,Лишняя колонка\nE-3,Сидоров,значение\n";

        ImportParser.ParsedFile parsed =
                ImportParser.parse(csv.getBytes(StandardCharsets.UTF_8), ImportEntity.EMPLOYEES);

        assertThat(parsed.columns()).contains("external_id", "full_name");
        assertThat(parsed.unmappedColumns()).containsExactly("Лишняя колонка");
    }

    @Test
    @DisplayName("Не UTF-8 и пустой файл — 400 IMPORT_INVALID_FORMAT")
    void rejectsBrokenEncodingAndEmptyFile() {
        byte[] broken = new byte[] {(byte) 0xFF, (byte) 0xFE, 'a', '\n'};
        assertThatThrownBy(() -> ImportParser.parse(broken, ImportEntity.EMPLOYEES))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code())
                        .isEqualTo(ApiErrorCode.IMPORT_INVALID_FORMAT));

        assertThatThrownBy(() -> ImportParser.parse(new byte[0], ImportEntity.EMPLOYEES))
                .isInstanceOf(ApiException.class);

        assertThatThrownBy(() -> ImportParser.parse(
                        "a,b,c\n1,2,3\n".getBytes(StandardCharsets.UTF_8), ImportEntity.EMPLOYEES))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code())
                        .isEqualTo(ApiErrorCode.IMPORT_INVALID_FORMAT));
    }

    @Test
    @DisplayName("Лимит размера файла — 10 МБ (413 IMPORT_TOO_LARGE)")
    void rejectsOversizedFiles() {
        assertThatThrownBy(() -> ImportParser.assertSize(ImportParser.MAX_BYTES + 1))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code())
                        .isEqualTo(ApiErrorCode.IMPORT_TOO_LARGE));
        ImportParser.assertSize(ImportParser.MAX_BYTES);
    }
}
