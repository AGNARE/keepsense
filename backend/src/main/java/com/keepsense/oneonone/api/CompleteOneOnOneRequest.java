package com.keepsense.oneonone.api;

/** Отметка «состоялась»: заметки (до 2000 символов) пишет автор встречи. */
public record CompleteOneOnOneRequest(String notes) {}
