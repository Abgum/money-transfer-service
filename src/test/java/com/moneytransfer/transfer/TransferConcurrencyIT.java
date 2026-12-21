package com.moneytransfer.transfer;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.moneytransfer.support.Concurrently;
import com.moneytransfer.support.IntegrationTest;
import com.moneytransfer.support.TestBank.TestAccount;
import org.junit.jupiter.api.Test;

class TransferConcurrencyIT extends IntegrationTest {

    @Test
    void hundredSimultaneousTransfersNeverOverdrawTheAccount() throws Exception {
        TestAccount from = bank.open("500.00");
        TestAccount to = bank.open("0");

        // 100 requests x 10 TRY = 1000 TRY, but the account holds 500: exactly 50 must succeed.
        List<String> outcomes = Concurrently.run(100, i -> {
            var response = transfer(from, to, "10.00");
            return response.getStatusCode().is2xxSuccessful() ? "CREATED" : code(response);
        });

        assertThat(outcomes).filteredOn("CREATED"::equals).hasSize(50);
        assertThat(outcomes).filteredOn("INSUFFICIENT_FUNDS"::equals).hasSize(50);
        assertThat(bank.balance(from)).isEqualByComparingTo("0").isEqualByComparingTo(bank.ledgerBalance(from));
        assertThat(bank.balance(to)).isEqualByComparingTo("500").isEqualByComparingTo(bank.ledgerBalance(to));
        assertThat(bank.transfersFrom(from)).isEqualTo(50);
    }

    @Test
    void transfersInOppositeDirectionsDoNotDeadlock() throws Exception {
        TestAccount a = bank.open("1000.00");
        TestAccount b = bank.open("1000.00");

        List<Integer> statuses = Concurrently.run(100, i ->
                (i % 2 == 0 ? transfer(a, b, "7.00") : transfer(b, a, "3.00")).getStatusCode().value());

        assertThat(statuses).containsOnly(201);
        assertThat(bank.balance(a)).isEqualByComparingTo("800").isEqualByComparingTo(bank.ledgerBalance(a));
        assertThat(bank.balance(b)).isEqualByComparingTo("1200").isEqualByComparingTo(bank.ledgerBalance(b));
    }
}
