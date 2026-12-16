package com.mcollection.erp.accounting;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BankAccountRepository extends JpaRepository<BankAccount, UUID> {

    Optional<BankAccount> findByIdAndCompanyId(UUID id, UUID companyId);

    List<BankAccount> findByCompanyIdAndActiveTrueOrderByKindAsc(UUID companyId);

    List<BankAccount> findByCompanyIdOrderByKindAsc(UUID companyId);
}
