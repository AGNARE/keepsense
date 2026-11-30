package com.keepsense.shared.security;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Роль организации. Права выводятся только из матрицы 3.4, не из кода роли в компонентах. */
public enum Role {
    OWNER("Владелец"),
    HR("HR"),
    MANAGER("Руководитель"),
    EMPLOYEE("Сотрудник");

    private final String titleRu;

    Role(String titleRu) {
        this.titleRu = titleRu;
    }

    public String titleRu() {
        return titleRu;
    }

    /** Область видимости: ALL / TEAM / SELF (раздел 3.3). */
    public enum Scope {
        ALL,
        TEAM,
        SELF
    }

    private static final Map<Role, Map<Permission, Scope>> MATRIX = new EnumMap<>(Role.class);

    static {
        Map<Permission, Scope> owner = new EnumMap<>(Permission.class);
        // Решение D-012: владелец получает административные права HR на bootstrap —
        // иначе после первого запуска некому пригласить HR и настроить организацию.
        owner.put(Permission.ORG_SETTINGS_MANAGE, Scope.ALL);
        owner.put(Permission.USER_MANAGE, Scope.ALL);
        owner.put(Permission.MODEL_SELECT, Scope.ALL);
        owner.put(Permission.IMPORT_RUN, Scope.ALL);
        owner.put(Permission.EMPLOYEE_READ, Scope.ALL);
        owner.put(Permission.EMPLOYEE_WRITE, Scope.ALL);
        owner.put(Permission.SALARY_READ, Scope.ALL);
        owner.put(Permission.RISK_READ, Scope.ALL);
        owner.put(Permission.RISK_RECALCULATE, Scope.ALL);
        owner.put(Permission.RECO_READ, Scope.ALL);
        owner.put(Permission.ACTION_READ, Scope.ALL);
        owner.put(Permission.ACTION_PROPOSE, Scope.ALL);
        owner.put(Permission.ACTION_APPROVE, Scope.ALL);
        owner.put(Permission.ACTION_EXECUTE, Scope.ALL);
        owner.put(Permission.BUDGET_READ, Scope.ALL);
        owner.put(Permission.BUDGET_MANAGE, Scope.ALL);
        owner.put(Permission.PROJECT_READ, Scope.ALL);
        owner.put(Permission.TASK_READ, Scope.ALL);
        owner.put(Permission.SURVEY_TAKE, Scope.SELF);
        owner.put(Permission.SURVEY_RESULTS_READ, Scope.ALL);
        owner.put(Permission.METRICS_READ, Scope.ALL);
        owner.put(Permission.AUDIT_READ, Scope.ALL);
        owner.put(Permission.ONEONONE_READ, Scope.ALL);
        MATRIX.put(Role.OWNER, owner);

        Map<Permission, Scope> hr = new EnumMap<>(Permission.class);
        hr.put(Permission.ORG_SETTINGS_MANAGE, Scope.ALL);
        hr.put(Permission.USER_MANAGE, Scope.ALL);
        hr.put(Permission.EMPLOYEE_READ, Scope.ALL);
        hr.put(Permission.EMPLOYEE_WRITE, Scope.ALL);
        hr.put(Permission.SALARY_READ, Scope.ALL);
        hr.put(Permission.RISK_READ, Scope.ALL);
        hr.put(Permission.RISK_RECALCULATE, Scope.ALL);
        hr.put(Permission.MODEL_SELECT, Scope.ALL);
        hr.put(Permission.RECO_READ, Scope.ALL);
        hr.put(Permission.ACTION_READ, Scope.ALL);
        hr.put(Permission.ACTION_PROPOSE, Scope.ALL);
        hr.put(Permission.ACTION_APPROVE, Scope.ALL);
        hr.put(Permission.ACTION_EXECUTE, Scope.ALL);
        hr.put(Permission.BUDGET_READ, Scope.ALL);
        hr.put(Permission.PROJECT_READ, Scope.ALL);
        hr.put(Permission.PROJECT_MANAGE, Scope.ALL);
        hr.put(Permission.TASK_READ, Scope.ALL);
        hr.put(Permission.TASK_WRITE, Scope.ALL);
        hr.put(Permission.TIMEENTRY_WRITE, Scope.ALL);
        hr.put(Permission.ABSENCE_WRITE, Scope.ALL);
        hr.put(Permission.SURVEY_MANAGE, Scope.ALL);
        hr.put(Permission.SURVEY_TAKE, Scope.SELF);
        hr.put(Permission.SURVEY_RESULTS_READ, Scope.ALL);
        hr.put(Permission.ONEONONE_MANAGE, Scope.ALL);
        hr.put(Permission.ONEONONE_READ, Scope.ALL);
        hr.put(Permission.IMPORT_RUN, Scope.ALL);
        hr.put(Permission.EXIT_RECORD, Scope.ALL);
        hr.put(Permission.METRICS_READ, Scope.ALL);
        hr.put(Permission.AUDIT_READ, Scope.ALL);
        MATRIX.put(Role.HR, hr);

        Map<Permission, Scope> manager = new EnumMap<>(Permission.class);
        manager.put(Permission.EMPLOYEE_READ, Scope.TEAM);
        manager.put(Permission.RISK_READ, Scope.TEAM);
        manager.put(Permission.RECO_READ, Scope.TEAM);
        manager.put(Permission.ACTION_READ, Scope.TEAM);
        manager.put(Permission.ACTION_PROPOSE, Scope.TEAM);
        manager.put(Permission.ACTION_EXECUTE, Scope.TEAM);
        manager.put(Permission.PROJECT_READ, Scope.ALL);
        manager.put(Permission.PROJECT_MANAGE, Scope.ALL);
        manager.put(Permission.TASK_READ, Scope.ALL);
        manager.put(Permission.TASK_WRITE, Scope.ALL);
        manager.put(Permission.TIMEENTRY_WRITE, Scope.TEAM);
        manager.put(Permission.ABSENCE_WRITE, Scope.TEAM);
        manager.put(Permission.RATING_WRITE, Scope.TEAM);
        manager.put(Permission.SURVEY_TAKE, Scope.SELF);
        manager.put(Permission.SURVEY_RESULTS_READ, Scope.TEAM);
        manager.put(Permission.ONEONONE_MANAGE, Scope.TEAM);
        manager.put(Permission.ONEONONE_READ, Scope.TEAM);
        MATRIX.put(Role.MANAGER, manager);

        Map<Permission, Scope> employee = new EnumMap<>(Permission.class);
        employee.put(Permission.EMPLOYEE_READ, Scope.SELF);
        employee.put(Permission.ACTION_READ, Scope.SELF);
        employee.put(Permission.PROJECT_READ, Scope.SELF);
        employee.put(Permission.TASK_READ, Scope.SELF);
        employee.put(Permission.TASK_WRITE, Scope.SELF);
        employee.put(Permission.TIMEENTRY_WRITE, Scope.SELF);
        employee.put(Permission.ABSENCE_WRITE, Scope.SELF);
        employee.put(Permission.SURVEY_TAKE, Scope.SELF);
        employee.put(Permission.ONEONONE_READ, Scope.SELF);
        MATRIX.put(Role.EMPLOYEE, employee);
    }

    public Scope scopeOf(Permission permission) {
        return MATRIX.get(this).get(permission);
    }

    public boolean has(Permission permission) {
        return MATRIX.get(this).containsKey(permission);
    }

    public Map<Permission, Scope> permissions() {
        return new LinkedHashMap<>(MATRIX.get(this));
    }
}
