package com.keepsense.imports.repo;

import com.keepsense.imports.domain.ImportJob;
import com.keepsense.imports.domain.ImportJobStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ImportJobRepository extends JpaRepository<ImportJob, UUID> {

    Optional<ImportJob> findByIdAndOrganizationId(UUID id, UUID organizationId);

    Page<ImportJob> findByOrganizationIdOrderByCreatedAtDesc(UUID organizationId, Pageable pageable);

    List<ImportJob> findByOrganizationIdOrderByCreatedAtDesc(UUID organizationId);

    java.util.Optional<ImportJob> findFirstByOrganizationIdOrderByCreatedAtDesc(UUID organizationId);

    List<ImportJob> findByStatusIn(Collection<ImportJobStatus> statuses);
}
