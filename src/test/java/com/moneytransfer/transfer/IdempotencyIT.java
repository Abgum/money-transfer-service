package com.moneytransfer.transfer;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.moneytransfer.support.Concurrently;
import com.moneytransfer.support.IntegrationTest;
import com.moneytransfer.support.TestBank.TestAccount;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

class IdempotencyIT extends IntegrationTest {

    private final String key = UUID.randomUUID().toString();
    private TestAccount from;
    private TestAccount to;

    @BeforeEach
    void openAccounts() {
        from = bank.open("100.00");
        to = bank.open("0");
    }

    @Test
    void repeatedRequestReturnsTheFirstResultWithoutMovingMoneyAgain() {
        ResponseEntity<JsonNode> first = transfer(from, to, "40", key);
        ResponseEntity<JsonNode> second = transfer(from, to, "40.00", key);

        assertThat(second.getStatusCode().value()).isEqualTo(201);
        assertThat(second.getBody()).isEqualTo(first.getBody());
        assertThat(first.getHeaders().getFirst("Idempotency-Replayed")).isEqualTo("false");
        assertThat(second.getHeaders().getFirst("Idempotency-Replayed")).isEqualTo("true");
        assertThat(bank.balance(from)).isEqualByComparingTo("60");
        assertThat(bank.transfersFrom(from)).isEqualTo(1);
    }

    @Test
    void simultaneousDuplicatesMoveMoneyOnce() throws Exception {
        List<ResponseEntity<JsonNode>> responses = Concurrently.run(20, i -> transfer(from, to, "40", key));

        assertThat(responses).allMatch(response -> response.getStatusCode().value() == 201);
        assertThat(responses).extracting(response -> response.getBody().path("id").asText())
                .containsOnly(responses.getFirst().getBody().path("id").asText());
        assertThat(responses).filteredOn(response -> "false".equals(response.getHeaders().getFirst("Idempotency-Replayed")))
                .as("only one was actually processed").hasSize(1);
        assertThat(bank.balance(from)).isEqualByComparingTo("60");
        assertThat(bank.balance(to)).isEqualByComparingTo("40");
        assertThat(bank.transfersFrom(from)).isEqualTo(1);
    }

    @Test
    void sameKeyWithDifferentRequestIsRejected() {
        transfer(from, to, "40", key);

        assertThat(code(transfer(from, to, "50", key))).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(bank.balance(from)).isEqualByComparingTo("60");
    }

    @Test
    void rejectedRequestDoesNotBurnTheKey() {
        assertThat(code(transfer(from, to, "150", key))).isEqualTo("INSUFFICIENT_FUNDS");

        TestAccount friend = bank.open("100.00");
        transfer(friend, from, "100");

        assertThat(transfer(from, to, "150", key).getStatusCode().value()).isEqualTo(201);
        assertThat(bank.balance(from)).isEqualByComparingTo("50");
    }

    @Test
    void keysOfDifferentCustomersDoNotCollide() {
        TestAccount other = bank.open("100.00");

        String first = transfer(from, to, "10", key).getBody().path("id").asText();
        String second = transfer(other, to, "10", key).getBody().path("id").asText();

        assertThat(second).isNotEqualTo(first);
        assertThat(bank.balance(to)).isEqualByComparingTo("20");
    }
}
