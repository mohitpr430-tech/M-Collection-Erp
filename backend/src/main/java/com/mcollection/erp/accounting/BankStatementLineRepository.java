package com.mcollection.erp.accounting;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface BankStatementLineRepository extends JpaRepository<BankStatementLine, UUID> {

    List<BankStatementLine> findByBankAccountIdAndStatusOrderByTxnDateAsc(UUID bankAccountId, String status);

    List<BankStatementLine> findByImportIdOrderByLineNoAsc(UUID importId);
}
