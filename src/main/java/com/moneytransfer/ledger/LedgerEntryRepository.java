package com.moneytransfer.ledger;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    // The counterparty IBAN is shown too; the graph loads everything in one query. Without it every row would need
    // extra queries (N+1). With open-in-view off, that shows up as an error rather than as slowness.
    @EntityGraph(attributePaths = {"transfer", "transfer.fromAccount", "transfer.toAccount"})
    Page<LedgerEntry> findByAccountIdOrderByIdDesc(UUID accountId, Pageable pageable);
}
