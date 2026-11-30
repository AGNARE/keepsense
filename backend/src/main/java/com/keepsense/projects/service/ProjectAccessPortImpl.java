package com.keepsense.projects.service;

import com.keepsense.projects.repo.ProjectRepository;
import com.keepsense.shared.security.ProjectAccessPort;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Реализация {@link ProjectAccessPort} для {@code AccessPolicy.canAccessProject} (FR-PRJ-7).
 *
 * <p>Без этого бина единая политика доступа не может ответить на вопрос «видит ли сотрудник проект»,
 * и {@code AccessPolicyImpl} молча возвращает {@code false} — поэтому бин обязателен.
 */
@Service
@Transactional(readOnly = true)
public class ProjectAccessPortImpl implements ProjectAccessPort {

    private final ProjectRepository projectRepository;

    public ProjectAccessPortImpl(ProjectRepository projectRepository) {
        this.projectRepository = projectRepository;
    }

    @Override
    public boolean isOwner(UUID employeeId, UUID projectId) {
        if (employeeId == null || projectId == null) {
            return false;
        }
        return projectRepository.existsByIdAndOwnerId(projectId, employeeId);
    }

    @Override
    public boolean isMember(UUID employeeId, UUID projectId) {
        if (employeeId == null || projectId == null) {
            return false;
        }
        return projectRepository.countMembers(projectId, Set.of(employeeId)) > 0;
    }

    @Override
    public boolean hasAnyMember(UUID projectId, Set<UUID> employeeIds) {
        if (projectId == null || employeeIds == null || employeeIds.isEmpty()) {
            return false;
        }
        return projectRepository.countMembers(projectId, employeeIds) > 0;
    }
}
