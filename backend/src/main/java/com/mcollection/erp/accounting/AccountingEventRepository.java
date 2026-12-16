package com.mcollection.erp.accounting;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AccountingEventRepository extends JpaRepository<AccountingEvent, UUID> {

    List<AccountingEvent> findTop50ByStatusOrderByCreatedAtAsc(String status);

    List<AccountingEvent> findByStatusInOrderByCreatedAtDesc(List<String> statuses);

    boolean existsBySourceTypeAndSourceIdAndEventType(String sourceType, UUID sourceId, String eventType);
}
