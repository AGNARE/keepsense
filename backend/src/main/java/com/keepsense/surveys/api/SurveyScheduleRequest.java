package com.keepsense.surveys.api;

/** {@code PUT /surveys/schedule} (FR-SRV-2). Незаполненные поля не меняются. */
public record SurveyScheduleRequest(String frequency, Integer weekday, Integer windowDays, Boolean enabled) {}
