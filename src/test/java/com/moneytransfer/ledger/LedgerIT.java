package com.moneytransfer.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import com.fasterxml.jackson.databind.JsonNode;
import com.moneytransfer.account.AccountService;
import com.moneytransfer.account.LedgerEntryResponse;
import com.moneytransfer.common.web.PageResponse;
import com.moneytransfer.security.CurrentUser;
import com.moneytransfer.support.IntegrationTest;
import com.moneytransfer.support.SqlRecorder;
import com.moneytransfer.support.TestBank.TestAccount;
import com.moneytransfer.support.TestTokens;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;

class LedgerIT extends IntegrationTest {

    @Autowired
    private AccountService accountService;

    @Test
    void databaseItselfRefusesToChangeHistory() {
        TestAccount account = bank.open("100.00");

        assertThatThrownBy(() -> jdbc.sql("UPDATE ledger_entries SET amount = 1 WHERE account_id = ?")
                .param(account.id()).update()).hasMessageContaining("is append-only");
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM ledger_entries WHERE account_id = ?")
                .param(account.id()).update()).hasMessageContaining("is append-only");
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM audit_logs").update())
                .hasMessageContaining("is append-only");
    }

    @Test
    void databaseItselfRefusesNegativeCustomerBalance() {
        TestAccount account = bank.open("100.00");

        assertThatThrownBy(() -> jdbc.sql("UPDATE accounts SET balance = -1 WHERE id = ?")
                .param(account.id()).update()).hasMessageContaining("ck_accounts_balance");
    }

    @Test
    void debitsAndCreditsOfTheWholeBankCancelOut() {
        transfer(bank.open("100.00"), bank.open("0"), "33.33");

        assertThat(jdbc.sql("SELECT SUM(CASE direction WHEN 'CREDIT' THEN amount ELSE -amount END) FROM ledger_entries")
                .query(BigDecimal.class).single()).isEqualByComparingTo("0");
    }

    @Test
    void reconciliationFindsAccountWhoseBalanceWasChangedBehindTheLedger() {
        TestAccount account = bank.open("100.00");
        transfer(account, bank.open("0"), "40.00");
        assertThat(reconcile().path("consistent").asBoolean()).isTrue();

        jdbc.sql("UPDATE accounts SET balance = 61 WHERE id = ?").param(account.id()).update();
        JsonNode report = reconcile();
        jdbc.sql("UPDATE accounts SET balance = 60 WHERE id = ?").param(account.id()).update();

        assertThat(report.path("consistent").asBoolean()).isFalse();
        assertThat(report.path("mismatches")).hasSize(1);
        assertThat(report.path("mismatches").get(0).path("accountId").asText()).isEqualTo(account.id().toString());
        assertThat(report.path("mismatches").get(0).path("ledgerBalance").decimalValue()).isEqualByComparingTo("60");
    }

    @Test
    void statementPageDoesNotCauseNPlusOneQueries() {
        TestAccount account = bank.open("1000.00");
        for (int i = 0; i < 15; i++) {
            transfer(account, bank.open("0"), "1.00");
        }
        CurrentUser owner = new CurrentUser(account.subject(), Set.of(CurrentUser.ROLE_CUSTOMER));
        AtomicReference<PageResponse<LedgerEntryResponse>> page = new AtomicReference<>();

        List<String> queries = SqlRecorder.record(() ->
                page.set(accountService.entries(owner, account.id(), PageRequest.of(0, 10))));

        assertThat(page.get().items()).hasSize(10);
        assertThat(page.get().totalItems()).isEqualTo(16);
        assertThat(page.get().items().getFirst().counterpartyIban()).startsWith("TR** ****");
        // The account, the entries and the total count. No extra queries for the counterparties of the 10 rows.
        assertThat(queries).filteredOn(sql -> sql.startsWith("select")).hasSize(3);
    }

    @Test
    void unknownAccountIsNotFound() {
        assertThat(get("/api/v1/accounts/" + UUID.randomUUID(), bank.open("0").token()).getStatusCode().value())
                .isEqualTo(404);
    }

    private JsonNode reconcile() {
        return get("/api/v1/ops/reconciliation", TestTokens.operation()).getBody();
    }
}
