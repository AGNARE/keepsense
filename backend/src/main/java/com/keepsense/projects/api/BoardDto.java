package com.keepsense.projects.api;

import java.util.List;

/** Доска проекта: колонки по статусам со счётчиками (FR-PRJ-5, раздел 8.3). */
public record BoardDto(ProjectDto project, List<Column> columns, int total) {

    public record Column(String status, int count, List<TaskDto> tasks) {}
}
