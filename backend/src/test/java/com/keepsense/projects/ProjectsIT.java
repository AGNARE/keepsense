package com.keepsense.projects;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.keepsense.support.AbstractIntegrationTest;
import com.keepsense.support.ApiClient;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Проекты и задачи через HTTP (FR-PRJ-1…FR-PRJ-9): доска, переоткрытие, права, версии.
 *
 * <p>Тесты работают на общей организации прогона, поэтому каждый создаёт свой проект с уникальным именем.
 */
class ProjectsIT extends AbstractIntegrationTest {

    @Test
    void boardShowsColumnsWithTasksAndCounters_FR_PRJ_5() {
        ApiClient hr = hrClient();
        UUID assignee = employeeIdOf(EMPLOYEE_EMAIL);
        UUID projectId = createProject(hr, "Доска " + UUID.randomUUID(), assignee);
        String uniqueTitle = "Отчёт " + UUID.randomUUID();

        assertThat(createTask(hr, projectId, uniqueTitle, assignee, "TODO", null)).isNotNull();
        assertThat(createTask(hr, projectId, "Согласование " + UUID.randomUUID(), assignee, "IN_PROGRESS",
                        LocalDate.now().plusDays(3)))
                .isNotNull();

        var board = hr.get("/api/v1/projects/" + projectId + "/board");
        assertThat(board.status()).isEqualTo(200);
        assertThat(board.json().path("total").asInt()).isEqualTo(2);
        assertThat(board.json().path("columns")).hasSize(4);

        JsonNode todo = column(board.json(), "TODO");
        assertThat(todo.path("count").asInt()).isEqualTo(1);
        assertThat(todo.path("tasks").get(0).path("title").asText()).isEqualTo(uniqueTitle);
        assertThat(todo.path("tasks").get(0).path("assigneeName").asText()).isNotBlank();
        assertThat(column(board.json(), "IN_PROGRESS").path("count").asInt()).isEqualTo(1);
        assertThat(column(board.json(), "DONE").path("count").asInt()).isZero();

        // фильтры доски: приоритет и поиск по названию
        var critical = hr.get("/api/v1/projects/" + projectId + "/board?priority=CRITICAL");
        assertThat(critical.status()).isEqualTo(200);
        assertThat(critical.json().path("total").asInt()).isZero();

        var search = hr.get("/api/v1/projects/" + projectId + "/board?query=" + encode(uniqueTitle));
        assertThat(search.status()).isEqualTo(200);
        assertThat(search.json().path("total").asInt()).isEqualTo(1);

        // план-график: задача со сроком попадает в полосы
        var timeline = hr.get("/api/v1/projects/" + projectId + "/timeline");
        assertThat(timeline.status()).isEqualTo(200);
        assertThat(timeline.json().path("groups")).isNotEmpty();
        assertThat(timeline.json().path("groups").get(0).path("tasks")).isNotEmpty();
    }

    @Test
    void reopeningDoneTaskIncrementsCounterAndWritesEvent_FR_PRJ_3() {
        ApiClient hr = hrClient();
        UUID assignee = employeeIdOf(EMPLOYEE_EMAIL);
        UUID projectId = createProject(hr, "Переоткрытие " + UUID.randomUUID(), assignee);
        JsonNode created = createTask(hr, projectId, "Задача " + UUID.randomUUID(), assignee, "TODO", LocalDate.now().plusDays(2));
        UUID taskId = UUID.fromString(created.path("id").asText());

        var done = hr.post("/api/v1/tasks/" + taskId + "/status", Map.of("status", "DONE"));
        assertThat(done.status()).isEqualTo(200);
        assertThat(done.json().path("status").asText()).isEqualTo("DONE");
        assertThat(done.json().hasNonNull("completedAt")).isTrue();

        var reopened = hr.post("/api/v1/tasks/" + taskId + "/status", Map.of("status", "IN_PROGRESS"));
        assertThat(reopened.status()).isEqualTo(200);
        assertThat(reopened.json().path("reopenCount").asInt()).isEqualTo(1);
        assertThat(reopened.json().hasNonNull("completedAt")).isFalse();

        var detail = hr.get("/api/v1/tasks/" + taskId);
        assertThat(detail.status()).isEqualTo(200);
        List<String> types = new ArrayList<>();
        for (JsonNode event : detail.json().path("history")) {
            types.add(event.path("type").asText());
        }
        assertThat(types).contains("CREATED", "STATUS_CHANGED", "REOPENED");
        assertThat(detail.json().path("task").path("reopenCount").asInt()).isEqualTo(1);

        // повторное завершение не считается переоткрытием
        var doneAgain = hr.post("/api/v1/tasks/" + taskId + "/status", Map.of("status", "DONE"));
        assertThat(doneAgain.json().path("reopenCount").asInt()).isEqualTo(1);
    }

    @Test
    void employeeChangesOwnTaskStatusButNotForeignTask_FR_PRJ_7() {
        ApiClient hr = hrClient();
        ApiClient employee = employeeClient();
        UUID employeeId = employeeIdOf(EMPLOYEE_EMAIL);
        UUID foreignAssignee = currentEmployeeId(hr);
        UUID projectId = createProject(hr, "Права " + UUID.randomUUID(), employeeId);

        UUID ownTask = UUID.fromString(
                createTask(hr, projectId, "Своя " + UUID.randomUUID(), employeeId, "TODO", null)
                        .path("id")
                        .asText());
        UUID foreignTask = UUID.fromString(
                createTask(hr, projectId, "Чужая " + UUID.randomUUID(), foreignAssignee, "TODO", null)
                        .path("id")
                        .asText());

        var own = employee.post("/api/v1/tasks/" + ownTask + "/status", Map.of("status", "IN_PROGRESS"));
        assertThat(own.status()).isEqualTo(200);
        assertThat(own.json().path("status").asText()).isEqualTo("IN_PROGRESS");

        var foreign = employee.post("/api/v1/tasks/" + foreignTask + "/status", Map.of("status", "IN_PROGRESS"));
        assertThat(foreign.status()).isEqualTo(403);
        assertThat(foreign.json().path("code").asText()).isEqualTo("ACCESS_DENIED");

        // создавать задачи сотрудник не может (FR-PRJ-7)
        var create = employee.post("/api/v1/projects/" + projectId + "/tasks", Map.of("title", "Нельзя"));
        assertThat(create.status()).isEqualTo(403);
    }

    @Test
    void managerManagesTeamProjectAndEmployeeCannotManage_FR_PRJ_1() {
        ApiClient manager = managerClient();
        ApiClient employee = employeeClient();
        UUID employeeId = employeeIdOf(EMPLOYEE_EMAIL);

        Map<String, Object> body = new HashMap<>();
        body.put("name", "Проект руководителя " + UUID.randomUUID());
        body.put("memberIds", List.of(employeeId.toString()));
        var created = manager.post("/api/v1/projects", body);
        assertThat(created.status()).isEqualTo(201);
        UUID projectId = UUID.fromString(created.json().path("id").asText());
        assertThat(created.json().path("status").asText()).isEqualTo("ACTIVE");
        assertThat(created.json().path("members")).hasSize(1);

        // участник видит доску, но не управляет проектом
        assertThat(manager.get("/api/v1/projects/" + projectId + "/board").status()).isEqualTo(200);
        assertThat(employee.get("/api/v1/projects/" + projectId + "/board").status()).isEqualTo(200);
        assertThat(employee.post("/api/v1/projects", Map.of("name", "Нельзя " + UUID.randomUUID())).status())
                .isEqualTo(403);

        var archived = manager.post("/api/v1/projects/" + projectId + "/archive", null);
        assertThat(archived.status()).isEqualTo(200);
        assertThat(archived.json().path("status").asText()).isEqualTo("ARCHIVED");
    }

    @Test
    void staleVersionIsRejectedWithConflictVersion_FR_PRJ_2() {
        ApiClient hr = hrClient();
        UUID assignee = employeeIdOf(EMPLOYEE_EMAIL);
        UUID projectId = createProject(hr, "Версии " + UUID.randomUUID(), assignee);
        JsonNode created = createTask(hr, projectId, "Версия " + UUID.randomUUID(), assignee, "TODO", null);
        UUID taskId = UUID.fromString(created.path("id").asText());
        long version = created.path("version").asLong();

        var first = hr.patch(
                "/api/v1/tasks/" + taskId,
                Map.of("title", "Обновлено " + UUID.randomUUID(), "version", version));
        assertThat(first.status()).isEqualTo(200);

        var stale = hr.patch("/api/v1/tasks/" + taskId, Map.of("title", "Устаревшая правка", "version", version));
        assertThat(stale.status()).isEqualTo(409);
        assertThat(stale.json().path("code").asText()).isEqualTo("CONFLICT_VERSION");
    }

    // ------------------------------------------------------------------

    private UUID createProject(ApiClient client, String name, UUID memberId) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("description", "Тестовый проект");
        body.put("memberIds", List.of(memberId.toString()));
        var response = client.post("/api/v1/projects", body);
        assertThat(response.status()).isEqualTo(201);
        return UUID.fromString(response.json().path("id").asText());
    }

    private JsonNode createTask(
            ApiClient client, UUID projectId, String title, UUID assigneeId, String status, LocalDate dueDate) {
        Map<String, Object> body = new HashMap<>();
        body.put("title", title);
        body.put("assigneeId", assigneeId.toString());
        body.put("priority", "NORMAL");
        body.put("estimateHours", 8);
        body.put("status", status);
        if (dueDate != null) {
            body.put("dueDate", dueDate.toString());
        }
        var response = client.post("/api/v1/projects/" + projectId + "/tasks", body);
        assertThat(response.status()).isEqualTo(201);
        return response.json();
    }

    private JsonNode column(JsonNode board, String status) {
        for (JsonNode column : board.path("columns")) {
            if (status.equals(column.path("status").asText())) {
                return column;
            }
        }
        throw new AssertionError("Колонка " + status + " не найдена на доске");
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
