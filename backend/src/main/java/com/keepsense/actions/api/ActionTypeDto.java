package com.keepsense.actions.api;

import java.util.UUID;

/** Типовая мера удержания из справочника (FR-ACT-1). */
public record ActionTypeDto(UUID id, String code, String title, boolean active, int sort) {}