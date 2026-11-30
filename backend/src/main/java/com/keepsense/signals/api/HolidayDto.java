package com.keepsense.signals.api;

import java.time.LocalDate;
import java.util.UUID;

/** Праздничный день рабочего календаря (FR-SIG-5). */
public record HolidayDto(UUID id, LocalDate date, String name) {}
