package com.keepsense.imports.repo;

import com.keepsense.imports.domain.ImportError;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ImportErrorRepository extends JpaRepository<ImportError, UUID> {

    List<ImportError> findByImportJobIdOrderByRowNumberAscIdAsc(UUID importJobId);

    List<ImportError> findTop50ByImportJobIdOrderByRowNumberAscIdAsc(UUID importJobId);

    long countByImportJobId(UUID importJobId);

    void deleteByImportJobId(UUID importJobId);
}
