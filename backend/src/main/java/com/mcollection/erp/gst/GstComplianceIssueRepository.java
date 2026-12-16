package com.mcollection.erp.gst;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GstComplianceIssueRepository extends JpaRepository<GstComplianceIssue, UUID> {
    List<GstComplianceIssue> findByCompanyIdAndStatusOrderByCreatedAtDesc(UUID companyId, String status);
    Optional<GstComplianceIssue> findByIdAndCompanyId(UUID id, UUID companyId);
}
