package com.moneytransfer.ledger;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Compares the summary balance on each account with the balance recalculated from the ledger. */
@RestController
@RequestMapping("/api/v1/ops/reconciliation")
@Tag(name = "Operations")
class ReconciliationController {

    private final JdbcClient jdbc;

    ReconciliationController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * It has to be a single query: PostgreSQL runs a whole statement against one snapshot. If balances and
     * ledger were read separately, a transfer committing in between would show up as a false mismatch.
     */
    @GetMapping
    @Operation(summary = "Lists accounts whose balance does not match the ledger")
    ReconciliationReport reconcile() {
        List<Mismatch> mismatches = jdbc.sql("""
                SELECT a.id AS account_id, a.balance, COALESCE(l.total, 0) AS ledger_balance
                FROM accounts a
                LEFT JOIN (SELECT account_id,
                                  SUM(CASE direction WHEN 'CREDIT' THEN amount ELSE -amount END) AS total
                           FROM ledger_entries
                           GROUP BY account_id) l ON l.account_id = a.id
                WHERE a.balance <> COALESCE(l.total, 0)
                """).query(Mismatch.class).list();
        return new ReconciliationReport(mismatches.isEmpty(), mismatches);
    }

    record ReconciliationReport(boolean consistent, List<Mismatch> mismatches) {
    }

    record Mismatch(UUID accountId, BigDecimal balance, BigDecimal ledgerBalance) {
    }
}
