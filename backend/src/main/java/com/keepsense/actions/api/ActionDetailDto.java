package com.keepsense.actions.api;

import java.util.List;

/** Карточка действия и его журнал (FR-ACT-12). */
public record ActionDetailDto(ActionDto action, List<ActionEventDto> events) {}