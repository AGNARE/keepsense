package com.keepsense.imports.service;

import com.keepsense.imports.domain.ImportEntity;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Описание CSV-колонок по сущностям (FR-IMP-1): русские заголовки с английскими синонимами.
 *
 * <p>Шаблон отдаёт русские заголовки, а разбор принимает любой из синонимов. Нормализация заголовка —
 * нижний регистр, «ё» → «е», пробелы и дефисы → «_»: поэтому «Дата приёма», «дата_приема» и
 * «hire_date» — одна и та же колонка.
 */
public final class ImportSchema {

    public static final char BOM = '\uFEFF';

    /** Колонка CSV. {@code key} — внутреннее имя, {@code titleRu} — заголовок шаблона. */
    public record Column(String key, String titleRu, boolean required, String sample, List<String> aliases) {

        public boolean matches(String normalizedHeader) {
            if (key.equals(normalizedHeader) || normalize(titleRu).equals(normalizedHeader)) {
                return true;
            }
            return aliases.stream().map(ImportSchema::normalize).anyMatch(normalizedHeader::equals);
        }
    }

    public record Schema(ImportEntity entity, List<Column> columns) {

        public List<String> headers() {
            return columns.stream().map(Column::titleRu).toList();
        }

        public List<String> keys() {
            return columns.stream().map(Column::key).toList();
        }

        public Optional<Column> match(String header) {
            String normalized = normalize(header);
            return columns.stream().filter(column -> column.matches(normalized)).findFirst();
        }

        /** CSV-шаблон: BOM, шапка на русском и одна строка примера. */
        public String templateCsv() {
            StringBuilder builder = new StringBuilder();
            builder.append(quote(headers()));
            builder.append('\r').append('\n');
            builder.append(quote(columns.stream().map(Column::sample).toList()));
            builder.append('\r').append('\n');
            return builder.toString();
        }

        private static String quote(List<String> values) {
            List<String> escaped = new ArrayList<>();
            for (String value : values) {
                String text = value == null ? "" : value;
                escaped.add('"'
                        + text.replace("\"", "\"\"")
                        + '"');
            }
            return String.join(",", escaped);
        }
    }

    private ImportSchema() {}

    public static Schema of(ImportEntity entity) {
        return SCHEMAS.get(entity);
    }

    /** Нормализация заголовка и значений-справочников: «Дата приёма» ≡ «дата_приема» ≡ «hire_date». */
    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw.replace("\uFEFF", " ").trim().toLowerCase(Locale.ROOT).replace('ё', 'е');
        value = value.replaceAll("[\\s\\-–—]+", "_");
        value = value.replaceAll("[^0-9a-zа-я_.]", "");
        value = value.replaceAll("_+", "_");
        if (value.startsWith("_")) {
            value = value.substring(1);
        }
        if (value.endsWith("_")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    private static final Map<ImportEntity, Schema> SCHEMAS = build();

    private static Map<ImportEntity, Schema> build() {
        Map<ImportEntity, Schema> schemas = new LinkedHashMap<>();
        schemas.put(
                ImportEntity.EMPLOYEES,
                new Schema(
                        ImportEntity.EMPLOYEES,
                        List.of(
                                column("external_id", "Внешний_ид", false, "EMP-001", "внешний_ид", "ид", "id", "табельный_номер"),
                                column("full_name", "ФИО", true, "Иванов Иван Иванович", "фио", "имя", "name", "сотрудник"),
                                column("email", "E-mail", false, "ivanov@example.com", "email", "e_mail", "почта", "эл_почта"),
                                column("department", "Подразделение", false, "Разработка", "department", "department_name", "подразделение", "отдел"),
                                column("position", "Должность", false, "Инженер-программист", "position", "должность"),
                                column("grade", "Грейд", false, "MIDDLE", "grade", "грейд", "уровень"),
                                column("manager_external_id", "Руководитель_ид", false, "EMP-000", "manager_external_id", "manager_id", "manager", "руководитель", "руководитель_ид"),
                                column("hire_date", "Дата_приема", false, "2024-03-01", "hire_date", "дата_приема", "дата_найма"),
                                column("salary", "Оклад", false, "75000", "salary", "оклад", "зарплата"),
                                column("status", "Статус", false, "ACTIVE", "status", "статус"))));
        schemas.put(
                ImportEntity.TASKS,
                new Schema(
                        ImportEntity.TASKS,
                        List.of(
                                column("external_id", "Внешний_ид", true, "TASK-001", "внешний_ид", "ид", "id"),
                                column("project", "Проект", true, "Платформа", "project", "project_name", "проект"),
                                column("title", "Название", true, "Перевести отчёты на новый движок", "title", "название", "задача"),
                                column("description", "Описание", false, "Разбить на этапы и согласовать с аналитикой", "description", "описание"),
                                column("assignee", "Исполнитель", false, "ivanov@example.com", "assignee", "assignee_email", "assignee_external_id", "исполнитель"),
                                column("priority", "Приоритет", false, "HIGH", "priority", "приоритет"),
                                column("estimate_hours", "Оценка_часов", false, "40", "estimate_hours", "оценка_часов", "часы"),
                                column("planned_start", "Плановая_дата", false, "2026-01-10", "planned_start", "плановая_дата", "дата_начала"),
                                column("due_date", "Срок", false, "2026-02-01", "due_date", "срок", "дедлайн"),
                                column("status", "Статус", false, "IN_PROGRESS", "status", "статус"))));
        schemas.put(
                ImportEntity.TIME_ENTRIES,
                new Schema(
                        ImportEntity.TIME_ENTRIES,
                        List.of(
                                column("external_id", "Внешний_ид", false, "TE-0001", "внешний_ид", "ид", "id"),
                                column("employee", "Сотрудник", true, "ivanov@example.com", "employee", "employee_email", "employee_external_id", "сотрудник"),
                                column("date", "Дата", true, "2026-01-15", "date", "дата"),
                                column("hours", "Часы", true, "8", "hours", "часы"),
                                column("task", "Задача", false, "TASK-001", "task", "task_external_id", "задача", "задача_ид"),
                                column("source", "Источник", false, "IMPORT", "source", "источник"))));
        schemas.put(
                ImportEntity.ABSENCES,
                new Schema(
                        ImportEntity.ABSENCES,
                        List.of(
                                column("external_id", "Внешний_ид", false, "ABS-0001", "внешний_ид", "ид", "id"),
                                column("employee", "Сотрудник", true, "ivanov@example.com", "employee", "employee_email", "employee_external_id", "сотрудник"),
                                column("date_from", "Дата_начала", true, "2026-01-20", "date_from", "дата_начала", "с"),
                                column("date_to", "Дата_окончания", true, "2026-01-27", "date_to", "дата_окончания", "по"),
                                column("type", "Тип", true, "VACATION", "type", "тип"))));
        return Map.copyOf(schemas);
    }

    private static Column column(String key, String titleRu, boolean required, String sample, String... aliases) {
        return new Column(key, titleRu, required, sample, List.of(aliases));
    }
}
