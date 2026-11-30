package com.keepsense.shared.error;

import java.util.List;

/** Доменное исключение с кодом из {@link ApiErrorCode}; трансформируется в Problem JSON обработчиком. */
public class ApiException extends RuntimeException {

    private final ApiErrorCode code;
    private final List<FieldError> errors;
    private final Object[] args;

    public ApiException(ApiErrorCode code, String messageRu, Object... args) {
        super(messageRu);
        this.code = code;
        this.errors = List.of();
        this.args = args;
    }

    public ApiException(ApiErrorCode code, List<FieldError> errors, String messageRu, Object... args) {
        super(messageRu);
        this.code = code;
        this.errors = errors;
        this.args = args;
    }

    public static ApiException notFound(String messageRu, Object... args) {
        return new ApiException(ApiErrorCode.NOT_FOUND, messageRu, args);
    }

    public static ApiException accessDenied(String messageRu, Object... args) {
        return new ApiException(ApiErrorCode.ACCESS_DENIED, messageRu, args);
    }

    public static ApiException validation(String field, String messageRu) {
        return new ApiException(
                ApiErrorCode.VALIDATION_FAILED, List.of(new FieldError(field, "VALIDATION_FAILED", messageRu)), messageRu);
    }

    public static ApiException conflict(ApiErrorCode code, String messageRu, Object... args) {
        return new ApiException(code, messageRu, args);
    }

    public ApiErrorCode code() {
        return code;
    }

    public List<FieldError> errors() {
        return errors;
    }

    public Object[] args() {
        return args;
    }

    public record FieldError(String field, String code, String message) {}
}
