package com.keepsense.notifications;

/**
 * Перечень уведомлений (D-102, FR-NTF-2). Каждый тип <b>реально отправляется</b>: у него есть производитель
 * (см. {@link NotificationCatalog}) и постоянная ссылка на сущность (FR-NTF-3, UX-6).
 */
public enum NotificationType {
    ACTION_TO_APPROVE(Recipient.APPROVER, "/actions/{id}", "Действие ждёт согласования"),
    ACTION_APPROVED(Recipient.AUTHOR, "/actions/{id}", "Действие утверждено"),
    ACTION_REJECTED(Recipient.AUTHOR, "/actions/{id}", "Действие отклонено"),
    ACTION_OVERDUE(Recipient.RESPONSIBLE_AND_HR, "/actions/{id}", "Просрочен срок действия"),
    ACTION_SLA_ESCALATION(Recipient.OWNER, "/actions/{id}", "Действие не согласовано"),
    ACTION_DONE(Recipient.AUTHOR_AND_HR, "/actions/{id}", "Действие выполнено"),
    PULSE_ROUND_OPENED(Recipient.ALL_ACTIVE, "/surveys/{id}", "Открыт пульс-опрос"),
    PULSE_REMINDER(Recipient.NON_RESPONDERS, "/surveys/{id}", "Напоминание о пульс-опросе"),
    ONE_ON_ONE_SCHEDULED(Recipient.EMPLOYEE, "/one-on-ones?highlight={id}", "Назначена встреча 1:1"),
    ONE_ON_ONE_REMINDER(Recipient.ORGANIZER, "/one-on-ones?highlight={id}", "Напоминание о встрече 1:1"),
    ONE_ON_ONE_MISSED(Recipient.ORGANIZER, "/one-on-ones?highlight={id}", "Встреча 1:1 не состоялась"),
    RATING_REQUIRED(Recipient.MANAGER, "/ratings?period={period}", "Нужна оценка за месяц"),
    IMPORT_FINISHED(Recipient.INITIATOR, "/system/import?job={id}", "Импорт завершён"),
    BUDGET_EXCEEDED(Recipient.OWNER, "/system/budget", "Превышение бюджета"),
    INVITATION_CREATED(Recipient.HR, "/system/users", "Создано приглашение");

    /** Кому предназначен тип — правило из D-102; используется для документации и тестов. */
    public enum Recipient {
        APPROVER("утверждающий (HR или владелец)"),
        AUTHOR("автор предложения"),
        AUTHOR_AND_HR("автор и HR"),
        RESPONSIBLE_AND_HR("ответственный и HR"),
        OWNER("владелец"),
        ALL_ACTIVE("все активные пользователи"),
        NON_RESPONDERS("не ответившие на раунд"),
        EMPLOYEE("сотрудник встречи"),
        ORGANIZER("организатор встречи"),
        MANAGER("руководитель"),
        INITIATOR("инициатор импорта"),
        HR("HR");

        private final String titleRu;

        Recipient(String titleRu) {
            this.titleRu = titleRu;
        }

        public String titleRu() {
            return titleRu;
        }
    }

    private final Recipient recipient;
    private final String linkTemplate;
    private final String defaultTitle;

    NotificationType(Recipient recipient, String linkTemplate, String defaultTitle) {
        this.recipient = recipient;
        this.linkTemplate = linkTemplate;
        this.defaultTitle = defaultTitle;
    }

    public Recipient recipient() {
        return recipient;
    }

    /** Постоянная ссылка на сущность (UX-6): плейсхолдеры заменяются сервисом-производителем. */
    public String linkTemplate() {
        return linkTemplate;
    }

    public String defaultTitle() {
        return defaultTitle;
    }

    /** Ссылка с подставленными значениями; порядок — как в шаблоне ({@code {id}}, {@code {period}}, …). */
    public String link(Object... values) {
        String result = linkTemplate;
        for (Object value : values) {
            result = result.replaceFirst(
                    "\\{[A-Za-z]+}", java.util.regex.Matcher.quoteReplacement(String.valueOf(value)));
        }
        return result;
    }

    /** Разбор имени типа; неизвестное имя — пусто (совместимость с {@code NotificationPort}). */
    public static NotificationType parse(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        for (NotificationType type : values()) {
            if (type.name().equals(name)) {
                return type;
            }
        }
        return null;
    }
}
