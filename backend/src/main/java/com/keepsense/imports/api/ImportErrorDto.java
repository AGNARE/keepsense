package com.keepsense.imports.api;

/** Ошибка строки импорта: номер строки в файле, колонка и причина (FR-IMP-2). */
public record ImportErrorDto(int row, String column, String message) {}
