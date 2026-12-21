package com.moneytransfer.ledger;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    // The counterparty IBAN is shown too. Without the graph a 20-row page would run close to 40 extra queries.
    @EntityGraph(attributePaths = {"transfer", "transfer.fromAccount", "transfer.toAccount"})
    Page<LedgerEntry> findByAccountIdOrderByIdDesc(UUID accountId, Pageable pageable);
}
