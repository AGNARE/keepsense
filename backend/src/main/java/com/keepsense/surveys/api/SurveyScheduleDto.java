package com.keepsense.surveys.api;

/** Текущее расписание пульса. */
public record SurveyScheduleDto(String frequency, int weekday, int windowDays, boolean enabled) {}
