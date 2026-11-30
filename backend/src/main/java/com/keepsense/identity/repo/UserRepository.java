package com.keepsense.identity.repo;

import com.keepsense.identity.domain.User;
import com.keepsense.identity.domain.UserStatus;
import com.keepsense.shared.security.Role;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByOrganizationIdAndEmailIgnoreCase(UUID organizationId, String email);

    Optional<User> findFirstByEmailIgnoreCase(String email);

    Optional<User> findByIdAndOrganizationId(UUID id, UUID organizationId);

    Optional<User> findByEmployeeId(UUID employeeId);

    List<User> findByOrganizationIdAndRoleInAndStatus(UUID organizationId, List<Role> roles, UserStatus status);

    List<User> findByOrganizationIdOrderByEmailAsc(UUID organizationId);

    long countByOrganizationIdAndRoleInAndStatus(UUID organizationId, List<Role> roles, UserStatus status);

    long countByOrganizationIdAndRoleAndStatusAndIdNot(UUID organizationId, Role role, UserStatus status, UUID id);

    List<User> findByOrganizationIdAndStatus(UUID organizationId, UserStatus status);
}
