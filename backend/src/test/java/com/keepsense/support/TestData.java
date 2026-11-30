package com.keepsense.support;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Подготовка тестовых данных через реальный API: сотрудник с окладом, проектом, задачами и часами.
 * Используется интеграционными тестами риска, действий и метрик.
 */
public final class TestData {

    private TestData() {}

    public record EmployeeActivity(UUID employeeId, UUID projectId, List<UUID> taskIds) {}

    /**
     * Создаёт сотрудника (приглашением через HR, с окладом и грейдом), проект, две задачи и 10 дней по 10 часов —
     * этого достаточно, чтобы признаков «по факту» стало не меньше порога покрытия (salary, workload, tenure, overtime).
     */
    public static EmployeeActivity seedEmployeeWithActivity(
            AbstractIntegrationTest test, ApiClient hr, String email, String fullName) {
        UUID hrEmployeeId = UUID.fromString(hr.get("/api/v1/me").json().path("user").path("employeeId").asText());

        ApiClient.ApiResponse invited = hr.post(
                "/api/v1/users/invite",
                Map.of(
                        "fullName", fullName,
                        "email", email,
                        "role", "EMPLOYEE",
                        "managerId", hrEmployeeId.toString(),
                        "position", "Инженер",
                        "grade", "MIDDLE",
                        "salary", 60000,
                        "hireDate", LocalDate.now().minusMonths(20).toString()));
        if (invited.status() == 409 || invited.status() == 400) {
            UUID existing = test.employeeIdOf(email);
            return activityFor(test, hr, existing);
        }
        if (invited.status() != 201) {
            throw new IllegalStateException("Не удалось пригласить сотрудника: " + invited.status() + " " + invited.body());
        }
        UUID employeeId = UUID.fromString(invited.json().path("employeeId").asText());
        return activityFor(test, hr, employeeId);
    }

    private static EmployeeActivity activityFor(AbstractIntegrationTest test, ApiClient hr, UUID employeeId) {
        UUID hrEmployeeId = UUID.fromString(hr.get("/api/v1/me").json().path("user").path("employeeId").asText());

        ApiClient.ApiResponse project = hr.post(
                "/api/v1/projects",
                Map.of(
                        "name", "Проект " + employeeId.toString().substring(0, 8),
                        "description", "Тестовый проект для сигналов нагрузки",
                        "ownerId", hrEmployeeId.toString(),
                        "plannedStart", LocalDate.now().minusMonths(2).toString(),
                        "plannedEnd", LocalDate.now().plusMonths(1).toString()));
        if (project.status() != 201) {
            throw new IllegalStateException("Не удалось создать проект: " + project.status() + " " + project.body());
        }
        String projectId = project.json().path("id").asText();

        UUID firstTask = createTask(hr, projectId, employeeId, "Задача 1", 40, LocalDate.now().plusDays(10));
        UUID secondTask = createTask(hr, projectId, employeeId, "Задача 2", 24, LocalDate.now().plusDays(20));

        for (int day = 1; day <= 10; day++) {
            LocalDate date = LocalDate.now().minusDays(day);
            hr.post(
                    "/api/v1/time-entries",
                    Map.of(
                            "employeeId", employeeId.toString(),
                            "date", date.toString(),
                            "hours", 10,
                            "source", "MANUAL"));
        }
        return new EmployeeActivity(employeeId, UUID.fromString(projectId), List.of(firstTask, secondTask));
    }

    private static UUID createTask(ApiClient hr, String projectId, UUID employeeId, String title, int estimate, LocalDate due) {
        ApiClient.ApiResponse task = hr.post(
                "/api/v1/projects/" + projectId + "/tasks",
                Map.of(
                        "title", title,
                        "assigneeId", employeeId.toString(),
                        "priority", "HIGH",
                        "estimateHours", estimate,
                        "plannedStart", LocalDate.now().minusDays(5).toString(),
                        "dueDate", due.toString()));
        if (task.status() != 201) {
            throw new IllegalStateException("Не удалось создать задачу: " + task.status() + " " + task.body());
        }
        return UUID.fromString(task.json().path("id").asText());
    }
}
