package com.moneytransfer.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.moneytransfer.support.IntegrationTest;
import com.moneytransfer.support.TestBank.TestAccount;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class LedgerIT extends IntegrationTest {

    @Autowired
    private EntityManagerFactory entityManagerFactory;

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
    void statementPageDoesNotCauseNPlusOneQueries() {
        TestAccount account = bank.open("1000.00");
        for (int i = 0; i < 15; i++) {
            transfer(account, bank.open("0"), "1.00");
        }
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        JsonNode page = get("/api/v1/accounts/" + account.id() + "/entries?size=10", account.token()).getBody();

        long queries = statistics.getQueryExecutionCount();
        statistics.setStatisticsEnabled(false);
        assertThat(page.path("items")).hasSize(10);
        assertThat(page.path("totalItems").asInt()).isEqualTo(16);
        assertThat(page.path("items").get(0).path("counterpartyIban").asText()).startsWith("TR** ****");
        // The account, the entries and the total count. No extra query for each of the 10 rows.
        assertThat(queries).isLessThanOrEqualTo(3);
        assertThat(statistics.getEntityFetchCount()).as("extra loads per row").isZero();
    }

    @Test
    void unknownAccountIsNotFound() {
        assertThat(get("/api/v1/accounts/" + UUID.randomUUID(), bank.open("0").token()).getStatusCode().value())
                .isEqualTo(404);
    }
}
