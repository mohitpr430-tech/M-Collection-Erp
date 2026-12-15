package com.mcollection.erp.inventory;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

public interface StockCountSessionRepository extends JpaRepository<StockCountSession, UUID> {

    Page<StockCountSession> findByCompanyIdOrderByCreatedAtDescIdDesc(UUID companyId, Pageable pageable);

    Page<StockCountSession> findByCompanyIdAndStatusOrderByCreatedAtDescIdDesc(UUID companyId, String status, Pageable pageable);
}
