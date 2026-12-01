package com.keepsense.shared.error;

import com.keepsense.shared.web.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Единая точка превращения исключений в RFC 7807 Problem JSON (раздел 6.6). */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ProblemDetail> handleApi(ApiException ex, HttpServletRequest request) {
        ProblemDetail problem = problem(ex.code(), ex.getMessage(), request);
        if (!ex.errors().isEmpty()) {
            problem.setProperty(
                    "errors",
                    ex.errors().stream()
                            .map(e -> Map.of("field", e.field(), "code", e.code(), "message", e.message()))
                            .toList());
        }
        return ResponseEntity.status(ex.code().status()).body(problem);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(this::fieldError)
                .toList();
        ProblemDetail problem = problem(ApiErrorCode.VALIDATION_FAILED, "Проверьте заполнение полей", request);
        problem.setProperty("errors", errors);
        return ResponseEntity.badRequest().body(problem);
    }

    private Map<String, String> fieldError(FieldError error) {
        String message = error.getDefaultMessage() == null ? "Некорректное значение" : error.getDefaultMessage();
        return Map.of("field", error.getField(), "code", "VALIDATION_FAILED", "message", message);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class})
    public ResponseEntity<ProblemDetail> handleMalformed(Exception ex, HttpServletRequest request) {
        log.debug("Malformed request: {}", ex.getMessage());
        return ResponseEntity.badRequest()
                .body(problem(ApiErrorCode.VALIDATION_FAILED, "Некорректный формат запроса", request));
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ProblemDetail> handleOptimisticLock(
            ObjectOptimisticLockingFailureException ex, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(problem(ApiErrorCode.CONFLICT_VERSION, "Данные уже изменились. Обновите страницу и повторите", request));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(problem(ApiErrorCode.ACCESS_DENIED, "Недостаточно прав для этого действия", request));
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(problem(ApiErrorCode.UNAUTHENTICATED, "Требуется вход в систему", request));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ProblemDetail> handleNoResource(NoResourceFoundException ex, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(problem(ApiErrorCode.NOT_FOUND, "Не найдено", request));
    }

    /**
     * Лимит multipart (FR-IMP-4): Tomcat/Spring обрывают разбор раньше контроллера.
     * Без этого обработчика клиент получил бы 500 вместо 413 {@code IMPORT_TOO_LARGE}.
     */
    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<ProblemDetail> handleTooLarge(
            org.springframework.web.multipart.MaxUploadSizeExceededException ex, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(problem(
                        ApiErrorCode.IMPORT_TOO_LARGE,
                        "Файл больше 10 МБ. Разделите его на части — импорт ограничен 10 МБ и 50 000 строк",
                        request));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unexpected error", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(problem(ApiErrorCode.INTERNAL_ERROR, "Внутренняя ошибка. Попробуйте позже", request));
    }

    private ProblemDetail problem(ApiErrorCode code, String detail, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        problem.setType(URI.create("urn:keepsense:error:" + code.name().toLowerCase().replace('_', '-')));
        problem.setTitle(title(code));
        problem.setProperty("code", code.name());
        problem.setProperty("requestId", RequestIdFilter.currentRequestId());
        problem.setProperty("path", request.getRequestURI());
        problem.setProperty("timestamp", java.time.Instant.now().toString());
        return problem;
    }

    private String title(ApiErrorCode code) {
        return switch (code) {
            case ACCESS_DENIED -> "Доступ запрещён";
            case UNAUTHENTICATED -> "Требуется вход";
            case NOT_FOUND -> "Не найдено";
            case VALIDATION_FAILED -> "Ошибка проверки данных";
            case INVALID_TRANSITION -> "Недопустимый переход статуса";
            case DUPLICATE_ACTION -> "Действие уже существует";
            case BUDGET_EXCEEDED -> "Бюджет превышен";
            case BUDGET_NOT_SET -> "Бюджет не задан";
            case ORG_CYCLE -> "Цикл в оргструктуре";
            case ALREADY_ANSWERED -> "Ответ уже отправлен";
            case LAST_ADMIN -> "Последний администратор";
            case SELF_ACTION_FORBIDDEN -> "Нельзя утвердить своё предложение";
            case CONFLICT_VERSION -> "Конфликт версий";
            case IMPORT_TOO_LARGE -> "Файл слишком большой";
            case IMPORT_INVALID_FORMAT -> "Ошибка формата файла";
            case RATE_LIMITED -> "Слишком много запросов";
            case SETUP_ALREADY_DONE -> "Настройка уже выполнена";
            case INVALID_TOKEN -> "Ссылка недействительна";
            case ACCOUNT_LOCKED -> "Учётная запись заблокирована";
            case ACCOUNT_BLOCKED -> "Доступ заблокирован";
            case ACTION_NOT_AVAILABLE -> "Действие недоступно";
            case BUDGET_REQUIRED -> "Нужен бюджет";
            case ML_UNAVAILABLE_FALLBACK -> "Расчёт выполнен упрощённым способом";
            default -> "Ошибка";
        };
    }
}
