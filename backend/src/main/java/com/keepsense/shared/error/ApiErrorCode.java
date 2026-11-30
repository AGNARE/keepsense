package com.keepsense.shared.error;

import org.springframework.http.HttpStatus;

/** Машиночитаемые коды ошибок API (раздел 6.6 ТЗ). Русская формулировка — в messages_ru.properties. */
public enum ApiErrorCode {
    ACCESS_DENIED(HttpStatus.FORBIDDEN),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED),
    NOT_FOUND(HttpStatus.NOT_FOUND),
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST),
    INVALID_TRANSITION(HttpStatus.CONFLICT),
    DUPLICATE_ACTION(HttpStatus.CONFLICT),
    BUDGET_EXCEEDED(HttpStatus.CONFLICT),
    BUDGET_NOT_SET(HttpStatus.CONFLICT),
    ORG_CYCLE(HttpStatus.CONFLICT),
    ALREADY_ANSWERED(HttpStatus.CONFLICT),
    LAST_ADMIN(HttpStatus.CONFLICT),
    SELF_ACTION_FORBIDDEN(HttpStatus.CONFLICT),
    CONFLICT_VERSION(HttpStatus.CONFLICT),
    IMPORT_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE),
    IMPORT_INVALID_FORMAT(HttpStatus.BAD_REQUEST),
    ML_UNAVAILABLE_FALLBACK(HttpStatus.OK),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR),
    SETUP_ALREADY_DONE(HttpStatus.NOT_FOUND),
    INVALID_TOKEN(HttpStatus.BAD_REQUEST),
    ACCOUNT_LOCKED(HttpStatus.LOCKED),
    ACCOUNT_BLOCKED(HttpStatus.FORBIDDEN),
    ACTION_NOT_AVAILABLE(HttpStatus.CONFLICT),
    BUDGET_REQUIRED(HttpStatus.CONFLICT);

    private final HttpStatus status;

    ApiErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
