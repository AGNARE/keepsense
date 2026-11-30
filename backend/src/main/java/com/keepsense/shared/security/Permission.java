package com.keepsense.shared.security;

/** Полный перечень permission-кодов (раздел 3.2 ТЗ). Authorities Spring Security = эти коды. */
public enum Permission {
    ORG_SETTINGS_MANAGE("org.settings.manage"),
    USER_MANAGE("user.manage"),
    EMPLOYEE_READ("employee.read"),
    EMPLOYEE_WRITE("employee.write"),
    SALARY_READ("salary.read"),
    RISK_READ("risk.read"),
    RISK_RECALCULATE("risk.recalculate"),
    MODEL_SELECT("model.select"),
    RECO_READ("reco.read"),
    ACTION_READ("action.read"),
    ACTION_PROPOSE("action.propose"),
    ACTION_APPROVE("action.approve"),
    ACTION_EXECUTE("action.execute"),
    BUDGET_READ("budget.read"),
    BUDGET_MANAGE("budget.manage"),
    PROJECT_READ("project.read"),
    PROJECT_MANAGE("project.manage"),
    TASK_READ("task.read"),
    TASK_WRITE("task.write"),
    TIMEENTRY_WRITE("timeentry.write"),
    ABSENCE_WRITE("absence.write"),
    RATING_WRITE("rating.write"),
    SURVEY_MANAGE("survey.manage"),
    SURVEY_TAKE("survey.take"),
    SURVEY_RESULTS_READ("survey.results.read"),
    ONEONONE_MANAGE("oneonone.manage"),
    ONEONONE_READ("oneonone.read"),
    IMPORT_RUN("import.run"),
    EXIT_RECORD("exit.record"),
    METRICS_READ("metrics.read"),
    AUDIT_READ("audit.read");

    private final String code;

    Permission(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }

    public static Permission fromCode(String code) {
        for (Permission permission : values()) {
            if (permission.code.equals(code)) {
                return permission;
            }
        }
        throw new IllegalArgumentException("Неизвестный permission: " + code);
    }
}
