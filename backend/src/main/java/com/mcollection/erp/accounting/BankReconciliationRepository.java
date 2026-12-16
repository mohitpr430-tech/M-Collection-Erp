package com.mcollection.erp.accounting;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BankReconciliationRepository extends JpaRepository<BankReconciliation, UUID> {

    Optional<BankReconciliation> findByStatementLineId(UUID statementLineId);

    List<BankReconciliation> findByBankAccountIdOrderByMatchedAtDesc(UUID bankAccountId);
}
