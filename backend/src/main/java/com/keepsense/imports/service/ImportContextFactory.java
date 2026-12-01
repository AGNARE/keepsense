package com.keepsense.imports.service;

import com.keepsense.org.OrgFacade;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Сборка состояния прогона импорта: снимок сотрудников и справочника подразделений.
 *
 * <p>Подразделения загружаются заранее: иначе повторная загрузка того же файла создавала бы отдел заново
 * (в CSV указано название, а не идентификатор).
 */
@Component
public class ImportContextFactory {

    private final OrgFacade orgFacade;

    public ImportContextFactory(OrgFacade orgFacade) {
        this.orgFacade = orgFacade;
    }

    public ImportContext create(
            UUID organizationId, UUID actorUserId, boolean dryRun, boolean canReadSalary) {
        OrgFacade.OrgInfo organization = orgFacade.organization(organizationId);
        ZoneId zone = ZoneId.of(organization.timezone());
        ImportContext context = new ImportContext(
                organizationId,
                actorUserId,
                dryRun,
                canReadSalary,
                LocalDate.now(zone),
                orgFacade.allEmployees(organizationId));
        for (OrgFacade.DepartmentInfo department : orgFacade.departments(organizationId)) {
            context.departmentId(ImportSchema.normalize(department.name()), department.id());
        }
        return context;
    }
}
