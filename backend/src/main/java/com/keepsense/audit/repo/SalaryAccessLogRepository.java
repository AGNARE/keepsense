package com.keepsense.audit.repo;

import com.keepsense.audit.domain.SalaryAccessLog;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalaryAccessLogRepository extends JpaRepository<SalaryAccessLog, UUID> {}
