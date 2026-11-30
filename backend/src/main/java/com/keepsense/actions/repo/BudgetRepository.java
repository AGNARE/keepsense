package com.keepsense.actions.repo;

import com.keepsense.actions.domain.Budget;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BudgetRepository extends JpaRepository<Budget, UUID> {

    List<Budget> findByOrganizationIdOrderByPeriodStartDesc(UUID organizationId);

    Optional<Budget> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /** Бюджеты, чей период накрывает дату; подходящий по подразделению выбирает сервис (FR-BUD-1). */
    List<Budget> findByOrganizationIdAndPeriodStartLessThanEqualAndPeriodEndGreaterThanEqual(
            UUID organizationId, LocalDate start, LocalDate end);
}