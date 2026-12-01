package com.keepsense.imports;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.keepsense.support.AbstractIntegrationTest;
import com.keepsense.support.ApiClient;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Импорт CSV через реальный HTTP (ТЗ 4.11, FR-IMP-1…8): шаблон, пробный прогон, применение, идемпотентность,
 * отчёт об ошибках и лимиты.
 *
 * <p>Тесты используют общую организацию прогона, поэтому ключи (e-mail и {@code external_id}) уникальны
 * для каждого метода.
 */
class ImportIT extends AbstractIntegrationTest {

    @Test
    @DisplayName("Шаблон CSV: BOM, русские заголовки и английские синонимы (FR-IMP-1)")
    void templatesHaveBomAndRussianHeaders_FR_IMP_1() {
        ApiClient hr = hrClient();

        var employees = hr.getCsv("/api/v1/imports/templates/employees");
        assertThat(employees.status()).isEqualTo(200);
        assertThat(employees.body()).startsWith("\uFEFF");
        assertThat(employees.body()).contains("Внешний_ид").contains("ФИО").contains("E-mail").contains("Оклад");

        var tasks = hr.getCsv("/api/v1/imports/templates/tasks");
        assertThat(tasks.status()).isEqualTo(200);
        assertThat(tasks.body()).contains("Проект").contains("Название").contains("Срок");

        var timeEntries = hr.getCsv("/api/v1/imports/templates/time_entries");
        assertThat(timeEntries.body()).contains("Сотрудник").contains("Часы");

        var absences = hr.getCsv("/api/v1/imports/templates/absences");
        assertThat(absences.body()).contains("Дата_начала").contains("Тип");

        var unknown = hr.get("/api/v1/imports/templates/unknown");
        assertThat(unknown.status()).isEqualTo(404);
        assertThat(unknown.json().path("code").asText()).isEqualTo("NOT_FOUND");
    }

    @Test
    @DisplayName("Пробный прогон, применение, отчёт и идемпотентность сотрудников (FR-IMP-2, FR-IMP-3)")
    void dryRunApplyReportAndIdempotency_FR_IMP_2_3() {
        ApiClient hr = hrClient();
        String prefix = uniquePrefix("emp");
        String firstEmail = prefix + "-1@keepsense.test";
        String secondEmail = prefix + "-2@keepsense.test";
        byte[] file = employeesCsv(prefix);

        // 1. Пробный прогон: 2 валидные строки, 1 ошибка в строке 4, в домен ничего не пишется.
        var dryRun = hr.postFile("/api/v1/imports/employees/dry-run", "employees.csv", file);
        assertThat(dryRun.status()).isEqualTo(200);
        JsonNode dry = dryRun.json();
        assertThat(dry.path("total").asInt()).isEqualTo(3);
        assertThat(dry.path("created").asInt()).isEqualTo(2);
        assertThat(dry.path("skipped").asInt()).isZero();
        assertThat(dry.path("updated").asInt()).isZero();
        assertThat(dry.path("errors")).hasSize(1);
        JsonNode error = dry.path("errors").get(0);
        assertThat(error.path("row").asInt()).isEqualTo(4);
        assertThat(error.path("column").asText()).isEqualTo("full_name");
        assertThat(error.path("message").asText()).contains("Обязательное");
        assertThat(dry.path("columns").toString()).contains("external_id", "full_name", "manager_external_id");
        assertThat(dry.path("unmappedColumns")).isEmpty();
        assertThat(employees(hr, firstEmail)).isEmpty();

        // 2. Применение: асинхронная задача, прогресс и итоги.
        var started = hr.postFile("/api/v1/imports/employees", "employees.csv", file);
        assertThat(started.status()).isEqualTo(202);
        UUID jobId = UUID.fromString(started.json().path("jobId").asText());
        // Интерфейсу для перехода нужен id карточки, спецификации — jobId: отдаём оба.
        assertThat(started.json().path("id").asText()).isEqualTo(jobId.toString());
        JsonNode job = awaitJob(hr, jobId);
        assertThat(job.path("status").asText()).isEqualTo("DONE");
        assertThat(job.path("entity").asText()).isEqualTo("employees");
        assertThat(job.path("total").asInt()).isEqualTo(3);
        assertThat(job.path("createdCount").asInt()).isEqualTo(2);
        assertThat(job.path("skippedCount").asInt()).isZero();
        assertThat(job.path("errorCount").asInt()).isEqualTo(1);
        assertThat(job.path("progress").asInt()).isEqualTo(100);
        assertThat(job.path("finishedAt").asText()).isNotBlank();

        JsonNode first = onlyEmployee(hr, firstEmail);
        assertThat(first.path("fullName").asText()).contains("Импортов");
        JsonNode second = onlyEmployee(hr, secondEmail);
        assertThat(second.path("managerId").asText()).isEqualTo(first.path("id").asText());
        assertThat(second.path("grade").asText()).isEqualTo("SENIOR");

        // 3. Отчёт об ошибках — CSV с номером строки и причиной.
        var report = hr.getCsv("/api/v1/imports/" + jobId + "/report");
        assertThat(report.status()).isEqualTo(200);
        assertThat(report.body()).startsWith("\uFEFF");
        assertThat(report.body()).contains("Строка").contains("Ошибка").contains("Обязательное поле пустое");
        // Карточка задачи отдаёт первые ошибки массивом — экран импорта показывает их без скачивания отчёта.
        assertThat(job.path("errors")).hasSize(1);
        assertThat(job.path("errors").get(0).path("row").asInt()).isEqualTo(4);
        assertThat(job.path("errors").get(0).path("column").asText()).isEqualTo("full_name");

        // 4. Повторная загрузка того же файла: ничего не создаёт и не дублирует.
        var again = hr.postFile("/api/v1/imports/employees", "employees.csv", file);
        assertThat(again.status()).isEqualTo(202);
        JsonNode secondJob = awaitJob(hr, UUID.fromString(again.json().path("jobId").asText()));
        assertThat(secondJob.path("createdCount").asInt()).isZero();
        assertThat(secondJob.path("skippedCount").asInt()).isEqualTo(2);
        assertThat(secondJob.path("errorCount").asInt()).isEqualTo(1);
        assertThat(employees(hr, firstEmail)).hasSize(1);

        // 5. История импортов и блок HR «Данные и опросы» показывают реальный статус.
        var history = hr.get("/api/v1/imports?size=5");
        assertThat(history.status()).isEqualTo(200);
        assertThat(history.json().path("items")).isNotEmpty();
        assertThat(history.json().path("items").get(0).path("entity").asText()).isNotBlank();

        JsonNode dataBlock = block(hr, "data-and-surveys");
        List<String> titles = new ArrayList<>();
        for (JsonNode item : dataBlock.path("items")) {
            if ("import".equals(item.path("kind").asText())) {
                titles.add(item.path("title").asText());
            }
        }
        assertThat(titles).isNotEmpty();
        assertThat(titles).anyMatch(title -> title.contains("Импорт"));
        assertThat(titles).noneMatch(title -> title.contains("ещё не было"));
    }

    @Test
    @DisplayName("Импорт задач, часов и отсутствий по правам сущностей (FR-IMP-1…7)")
    void importsTasksHoursAndAbsences() {
        ApiClient hr = hrClient();
        String prefix = uniquePrefix("mix");
        String email = prefix + "@keepsense.test";
        awaitJob(
                hr,
                UUID.fromString(hr.postFile(
                                "/api/v1/imports/employees", "employees.csv", employeesCsvSingle(prefix, email))
                        .json().path("jobId").asText()));
        JsonNode employee = onlyEmployee(hr, email);
        UUID employeeId = UUID.fromString(employee.path("id").asText());

        String projectName = "Импорт-проект " + prefix;
        String projectId = createProject(hr, projectName);

        // Задачи: одна валидная, одна с неизвестным проектом.
        String tasksCsv = "external_id,project,title,assignee,priority,estimate_hours,planned_start,due_date,status\n"
                + "TASK-" + prefix + "-1," + projectName + ",Подготовить отчёт," + email + ",HIGH,16,"
                + LocalDate.now().minusDays(10) + "," + LocalDate.now().plusDays(5) + ",IN_PROGRESS\n"
                + "TASK-" + prefix + "-2,Нет такого проекта,Лишняя задача," + email + ",NORMAL,8,,,TODO\n";
        var dryTasks = hr.postFile(
                "/api/v1/imports/tasks/dry-run", "tasks.csv", utf8(tasksCsv));
        assertThat(dryTasks.status()).isEqualTo(200);
        assertThat(dryTasks.json().path("created").asInt()).isEqualTo(1);
        assertThat(dryTasks.json().path("errors")).hasSize(1);
        assertThat(dryTasks.json().path("errors").get(0).path("column").asText()).isEqualTo("project");

        JsonNode tasksJob = awaitJob(
                hr,
                UUID.fromString(hr.postFile("/api/v1/imports/tasks", "tasks.csv", utf8(tasksCsv))
                        .json().path("jobId").asText()));
        assertThat(tasksJob.path("status").asText()).isEqualTo("DONE");
        assertThat(tasksJob.path("createdCount").asInt()).isEqualTo(1);
        assertThat(tasksJob.path("errorCount").asInt()).isEqualTo(1);

        var board = hr.get("/api/v1/projects/" + projectId + "/board");
        assertThat(board.status()).isEqualTo(200);
        assertThat(board.body()).contains("Подготовить отчёт");

        // Часы: одна валидная строка и одна с будущей датой.
        String hoursCsv = "external_id,employee,date,hours,task,source\n"
                + "TE-" + prefix + "-1," + email + "," + LocalDate.now().minusDays(2) + ",8,TASK-" + prefix + "-1,IMPORT\n"
                + "TE-" + prefix + "-2," + email + "," + LocalDate.now().plusDays(1) + ",8,,IMPORT\n";
        JsonNode hoursJob = awaitJob(
                hr,
                UUID.fromString(hr.postFile("/api/v1/imports/time_entries", "hours.csv", utf8(hoursCsv))
                        .json().path("jobId").asText()));
        assertThat(hoursJob.path("createdCount").asInt()).isEqualTo(1);
        assertThat(hoursJob.path("errorCount").asInt()).isEqualTo(1);
        var entries = hr.get("/api/v1/time-entries?employeeId=" + employeeId + "&size=10");
        assertThat(entries.status()).isEqualTo(200);
        assertThat(entries.json().path("total").asInt()).isGreaterThanOrEqualTo(1);

        // Отсутствия: одна строка.
        String absencesCsv = "external_id,employee,date_from,date_to,type\n"
                + "ABS-" + prefix + "-1," + email + "," + LocalDate.now().minusDays(20) + ","
                + LocalDate.now().minusDays(18) + ",VACATION\n";
        JsonNode absenceJob = awaitJob(
                hr,
                UUID.fromString(hr.postFile("/api/v1/imports/absences", "absences.csv", utf8(absencesCsv))
                        .json().path("jobId").asText()));
        assertThat(absenceJob.path("createdCount").asInt()).isEqualTo(1);
        assertThat(absenceJob.path("errorCount").asInt()).isZero();
        var absences = hr.get("/api/v1/absences?employeeId=" + employeeId + "&size=10");
        assertThat(absences.status()).isEqualTo(200);
        assertThat(absences.json().path("total").asInt()).isGreaterThanOrEqualTo(1);

        // Повторная загрузка задач и часов не создаёт дублей.
        JsonNode tasksAgain = awaitJob(
                hr,
                UUID.fromString(hr.postFile("/api/v1/imports/tasks", "tasks.csv", utf8(tasksCsv))
                        .json().path("jobId").asText()));
        assertThat(tasksAgain.path("createdCount").asInt()).isZero();
        assertThat(tasksAgain.path("skippedCount").asInt()).isEqualTo(1);
        JsonNode hoursAgain = awaitJob(
                hr,
                UUID.fromString(hr.postFile("/api/v1/imports/time_entries", "hours.csv", utf8(hoursCsv))
                        .json().path("jobId").asText()));
        assertThat(hoursAgain.path("createdCount").asInt()).isZero();
        assertThat(hoursAgain.path("skippedCount").asInt()).isEqualTo(1);
    }

    @Test
    @DisplayName("Неверная кодировка — 400 IMPORT_INVALID_FORMAT, файл больше 10 МБ — 413 IMPORT_TOO_LARGE (FR-IMP-4)")
    void rejectsInvalidFormatAndOversizedFiles_FR_IMP_4() {
        ApiClient hr = hrClient();

        byte[] broken = new byte[] {(byte) 0xFF, (byte) 0xFE, 'a', 'b', '\n'};
        var invalid = hr.postFile("/api/v1/imports/employees/dry-run", "broken.csv", broken);
        assertThat(invalid.status()).isEqualTo(400);
        assertThat(invalid.json().path("code").asText()).isEqualTo("IMPORT_INVALID_FORMAT");

        var empty = hr.postFile("/api/v1/imports/employees", "empty.csv", new byte[0]);
        assertThat(empty.status()).isEqualTo(400);
        assertThat(empty.json().path("code").asText()).isEqualTo("IMPORT_INVALID_FORMAT");

        byte[] huge = new byte[11 * 1024 * 1024];
        java.util.Arrays.fill(huge, (byte) ';');
        var tooLarge = hr.postFile("/api/v1/imports/employees", "huge.csv", huge);
        assertThat(tooLarge.status()).isEqualTo(413);
        assertThat(tooLarge.json().path("code").asText()).isEqualTo("IMPORT_TOO_LARGE");
    }

    @Test
    @DisplayName("Импорт закрыт правом import.run (раздел 3.2, FR-IMP-6)")
    void importRequiresImportRun() {
        assertThat(managerClient().get("/api/v1/imports").status()).isEqualTo(403);
        assertThat(managerClient().get("/api/v1/imports/templates/employees").status()).isEqualTo(403);
        assertThat(employeeClient().get("/api/v1/imports").status()).isEqualTo(403);
        assertThat(employeeClient()
                        .postFile("/api/v1/imports/employees/dry-run", "x.csv", utf8("Внешний_ид,ФИО\n"))
                        .status())
                .isEqualTo(403);
    }

    // ------------------------------------------------------------------ помощники

    private String uniquePrefix(String base) {
        return base + UUID.randomUUID().toString().substring(0, 8);
    }

    private byte[] employeesCsv(String prefix) {
        String csv = "Внешний_ид;ФИО;E-mail;Подразделение;Должность;Грейд;Руководитель_ид;Дата_приема;Оклад;Статус\n"
                + prefix + "-1;Импортов Иван;" + prefix + "-1@keepsense.test;Импорт-отдел;Инженер;MIDDLE;;01.02.2024;70000;ACTIVE\n"
                + prefix + "-2;Импортова Мария;" + prefix + "-2@keepsense.test;Импорт-отдел;Аналитик;SENIOR;"
                + prefix + "-1;15.03.2023;95000;ACTIVE\n"
                + prefix + "-3;;" + prefix + "-3@keepsense.test;Импорт-отдел;Стажёр;JUNIOR;;01.09.2025;40000;ACTIVE\n";
        return utf8(csv, true);
    }

    private byte[] employeesCsvSingle(String prefix, String email) {
        String csv = "external_id,full_name,email,department,position,grade,hire_date,salary\n"
                + prefix + ",Сотрудник Импортный," + email + ",Импорт-отдел,Инженер,MIDDLE,2024-01-10,80000\n";
        return utf8(csv);
    }

    private byte[] utf8(String csv) {
        return utf8(csv, false);
    }

    private byte[] utf8(String csv, boolean bom) {
        String text = (bom ? "\uFEFF" : "") + csv;
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private JsonNode awaitJob(ApiClient client, UUID jobId) {
        long deadline = System.currentTimeMillis() + 30_000;
        JsonNode last = null;
        while (System.currentTimeMillis() < deadline) {
            var response = client.get("/api/v1/imports/" + jobId);
            assertThat(response.status()).isEqualTo(200);
            last = response.json();
            String status = last.path("status").asText();
            if ("DONE".equals(status) || "FAILED".equals(status)) {
                return last;
            }
            try {
                Thread.sleep(150);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        throw new AssertionError("Импорт не завершился за 30 секунд: " + last);
    }

    private List<JsonNode> employees(ApiClient client, String email) {
        var response = client.get("/api/v1/employees?size=100&query=" + email);
        assertThat(response.status()).isEqualTo(200);
        List<JsonNode> matches = new ArrayList<>();
        for (JsonNode item : response.json().path("items")) {
            if (email.equalsIgnoreCase(item.path("email").asText())) {
                matches.add(item);
            }
        }
        return matches;
    }

    private JsonNode onlyEmployee(ApiClient client, String email) {
        List<JsonNode> matches = employees(client, email);
        assertThat(matches).as("сотрудник %s должен быть в организации", email).hasSize(1);
        return matches.get(0);
    }

    private JsonNode block(ApiClient client, String id) {
        var queue = client.get("/api/v1/home/queue");
        assertThat(queue.status()).isEqualTo(200);
        for (JsonNode block : queue.json().path("blocks")) {
            if (id.equals(block.path("id").asText())) {
                return block;
            }
        }
        throw new AssertionError("Блок очереди не найден: " + id);
    }

    private String createProject(ApiClient hr, String name) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("description", "Проект для проверки импорта задач");
        body.put("ownerId", hr.get("/api/v1/me").json().path("user").path("employeeId").asText());
        body.put("plannedStart", LocalDate.now().minusDays(30).toString());
        body.put("plannedEnd", LocalDate.now().plusDays(60).toString());
        var response = hr.post("/api/v1/projects", body);
        assertThat(response.status()).isEqualTo(201);
        return response.json().path("id").asText();
    }
}
