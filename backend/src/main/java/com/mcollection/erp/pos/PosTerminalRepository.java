package com.mcollection.erp.pos;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PosTerminalRepository extends JpaRepository<PosTerminal, UUID> {
    List<PosTerminal> findByCompanyIdOrderByCodeAsc(UUID companyId);
    Optional<PosTerminal> findByIdAndCompanyId(UUID id, UUID companyId);
}
