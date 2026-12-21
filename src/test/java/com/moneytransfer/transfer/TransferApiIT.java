package com.moneytransfer.transfer;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.moneytransfer.support.IntegrationTest;
import com.moneytransfer.support.TestBank;
import com.moneytransfer.support.TestBank.TestAccount;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class TransferApiIT extends IntegrationTest {

    @Test
    void movesMoneyAndWritesLedgerOutboxAndAuditTogether() {
        TestAccount from = bank.open("1000.00");
        TestAccount to = bank.open("0");

        ResponseEntity<JsonNode> response = transfer(from, to, "250.5");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String id = response.getBody().path("id").asText();
        assertThat(response.getHeaders().getLocation()).hasPath("/api/v1/transfers/" + id);
        assertThat(response.getBody().path("toIban").asText()).startsWith("TR** ****").doesNotContain(to.iban());

        assertThat(bank.balance(from)).isEqualByComparingTo("749.50").isEqualByComparingTo(bank.ledgerBalance(from));
        assertThat(bank.balance(to)).isEqualByComparingTo("250.50").isEqualByComparingTo(bank.ledgerBalance(to));

        UUID transferId = UUID.fromString(id);
        assertThat(jdbc.sql("SELECT direction || ' ' || amount || ' ' || balance_after FROM ledger_entries "
                + "WHERE transfer_id = ? ORDER BY direction DESC").param(transferId).query(String.class).list())
                .containsExactly("DEBIT 250.50 749.50", "CREDIT 250.50 250.50");
        assertThat(outboxPayloads(transferId)).singleElement().asString()
                .doesNotContain(from.iban(), to.iban(), "+90555", "example.com");
        assertThat(jdbc.sql("SELECT action || ' ' || outcome FROM audit_logs WHERE resource_id = ?")
                .param(id).query(String.class).list()).containsExactly("TRANSFER_CREATE SUCCESS");
    }

    @Test
    void rejectedTransferLeavesNoTraceExceptAudit() {
        TestAccount from = bank.open("100.00");
        TestAccount to = bank.open("0");
        String key = UUID.randomUUID().toString();

        ResponseEntity<JsonNode> response = transfer(from, to, "100.01", key);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(code(response)).isEqualTo("INSUFFICIENT_FUNDS");
        assertThat(response.getBody().path("correlationId").asText())
                .isEqualTo(response.getHeaders().getFirst("X-Correlation-Id"));
        assertThat(bank.balance(from)).isEqualByComparingTo("100.00");
        assertThat(bank.transfersFrom(from)).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM idempotency_keys WHERE idempotency_key = ?").param(key)
                .query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT outcome || ' ' || detail FROM audit_logs WHERE resource_id = ?")
                .param(from.id().toString()).query(String.class).list())
                .containsExactly("REJECTED INSUFFICIENT_FUNDS");
    }

    @Test
    void customerCannotSendFromSomeoneElsesAccount() {
        TestAccount victim = bank.open("1000.00");
        TestAccount attacker = bank.open("0");

        ResponseEntity<JsonNode> response = exchange(HttpMethod.POST, "/api/v1/transfers", attacker.token(),
                UUID.randomUUID().toString(), body(victim, attacker, "500"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(code(response)).isEqualTo("ACCOUNT_NOT_FOUND");
        assertThat(bank.balance(victim)).isEqualByComparingTo("1000.00");
    }

    @Test
    void businessRulesAreReportedWithStableCodes() {
        TestAccount from = bank.open("100.00");
        TestAccount blocked = bank.open("0");
        bank.setStatus(blocked, "BLOCKED");
        TestAccount unknown = new TestAccount(UUID.randomUUID(), TestBank.randomIban(), "x", UUID.randomUUID());

        assertThat(code(transfer(from, from, "1"))).isEqualTo("SAME_ACCOUNT");
        assertThat(code(transfer(from, blocked, "1"))).isEqualTo("ACCOUNT_NOT_ACTIVE");
        assertThat(code(transfer(from, unknown, "1"))).isEqualTo("RECIPIENT_NOT_FOUND");

        Map<String, Object> usd = body(from, bank.open("0"), "1");
        usd.put("currency", "USD");
        assertThat(code(exchange(HttpMethod.POST, "/api/v1/transfers", from.token(), "key-usd-0001", usd)))
                .isEqualTo("CURRENCY_MISMATCH");
    }

    @Test
    void invalidRequestsAreRejectedBeforeTouchingTheDatabase() {
        TestAccount from = bank.open("100.00");
        TestAccount to = bank.open("0");

        ResponseEntity<JsonNode> negative = transfer(from, to, "-5");
        assertThat(negative.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(negative.getBody().path("violations").get(0).path("field").asText()).isEqualTo("amount");

        assertThat(code(transfer(from, to, "1.001"))).isEqualTo("VALIDATION_FAILED");
        assertThat(code(transfer(from, to, "1", "short"))).isEqualTo("VALIDATION_FAILED");
        assertThat(code(exchange(HttpMethod.POST, "/api/v1/transfers", from.token(), null, body(from, to, "1"))))
                .as("Idempotency-Key is required").isEqualTo("VALIDATION_FAILED");

        Map<String, Object> badIban = body(from, to, "1");
        badIban.put("toIban", "TR000000000000000000000000");
        assertThat(code(exchange(HttpMethod.POST, "/api/v1/transfers", from.token(), "key-iban-0001", badIban)))
                .isEqualTo("VALIDATION_FAILED");
    }

    @Test
    void bothPartiesSeeTheTransferButThirdPartiesDoNot() {
        TestAccount from = bank.open("100.00");
        TestAccount to = bank.open("0");
        TestAccount stranger = bank.open("0");
        String path = "/api/v1/transfers/" + transfer(from, to, "10").getBody().path("id").asText();

        assertThat(get(path, from.token()).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(get(path, to.token()).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(get(path, stranger.token()).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private List<String> outboxPayloads(UUID transferId) {
        return jdbc.sql("SELECT payload::text FROM outbox_events WHERE payload ->> 'transferId' = ?")
                .param(transferId.toString()).query(String.class).list();
    }
}
