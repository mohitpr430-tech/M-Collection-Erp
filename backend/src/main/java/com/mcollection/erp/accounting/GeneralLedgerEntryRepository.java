package com.mcollection.erp.accounting;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/**
 * Inserts happen through JPA; every read/report uses JdbcTemplate aggregates
 * in AccountingReportService. Updates and deletes are forbidden by the V17
 * database trigger.
 */
public interface GeneralLedgerEntryRepository extends JpaRepository<GeneralLedgerEntry, UUID> {
}
