package com.mcollection.erp.accounting;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FixedAssetRepository extends JpaRepository<FixedAsset, UUID> {

    Optional<FixedAsset> findByIdAndCompanyId(UUID id, UUID companyId);

    Optional<FixedAsset> findByCompanyIdAndAssetCode(UUID companyId, String assetCode);

    List<FixedAsset> findByCompanyIdAndStatusOrderByAssetCodeAsc(UUID companyId, String status);
}
