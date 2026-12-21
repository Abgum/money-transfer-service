package com.moneytransfer.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.moneytransfer.support.IntegrationTest;
import com.moneytransfer.support.TestBank.TestAccount;
import com.moneytransfer.support.TestTokens;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

class SecurityIT extends IntegrationTest {

    @Test
    void invalidTokensAreRejected() {
        String subject = bank.open("0").subject();

        assertUnauthenticated("no token", null);
        assertUnauthenticated("signed with another key", TestTokens.forged(subject));
        assertUnauthenticated("expired", TestTokens.token(subject, "CUSTOMER",
                claims -> claims.expirationTime(Date.from(Instant.now().minusSeconds(120)))));
        assertUnauthenticated("another issuer", TestTokens.token(subject, "CUSTOMER",
                claims -> claims.issuer("http://other.test")));
        assertUnauthenticated("issued for another application", TestTokens.token(subject, "CUSTOMER",
                claims -> claims.audience("other-api")));
    }

    @Test
    void customerSeesOnlyOwnAccounts() {
        TestAccount mine = bank.open("10.00");
        TestAccount alsoMine = bank.openFor(mine.customerId(), mine.subject(), "0");
        TestAccount theirs = bank.open("0");

        JsonNode list = get("/api/v1/accounts", mine.token()).getBody().path("items");

        assertThat(list.findValuesAsText("id")).containsExactlyInAnyOrder(mine.id().toString(), alsoMine.id().toString());
        assertThat(get("/api/v1/accounts/" + theirs.id(), mine.token()).getStatusCode().value()).isEqualTo(404);
        assertThat(get("/api/v1/accounts/" + theirs.id() + "/entries", mine.token()).getStatusCode().value())
                .isEqualTo(404);
        assertThat(auditOutcomes(theirs.id())).containsExactly("ACCOUNT_VIEW DENIED", "ACCOUNT_ENTRIES_VIEW DENIED");
    }

    @Test
    void operationSeesEveryAccountAndTheAccessIsAudited() {
        TestAccount account = bank.open("10.00");
        String token = TestTokens.operation();

        assertThat(get("/api/v1/accounts/" + account.id(), token).getStatusCode().value()).isEqualTo(200);
        assertThat(get("/api/v1/accounts?size=1", token).getBody().path("totalItems").asInt()).isGreaterThan(0);

        JsonNode logs = get("/api/v1/ops/audit-logs?resourceId=" + account.id(), token).getBody().path("items");
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).path("actor").asText()).isEqualTo("operator");
        assertThat(logs.get(0).path("actorRoles").asText()).isEqualTo("ROLE_OPERATION");
    }

    @Test
    void rolesAreNotInterchangeable() {
        TestAccount account = bank.open("10.00");

        ResponseEntity<JsonNode> customerOnOps = get("/api/v1/ops/audit-logs", account.token());
        assertThat(customerOnOps.getStatusCode().value()).isEqualTo(403);
        assertThat(code(customerOnOps)).isEqualTo("ACCESS_DENIED");
        assertThat(jdbc.sql("SELECT detail FROM audit_logs WHERE actor = ? AND outcome = 'DENIED'")
                .param(account.subject()).query(String.class).list()).containsExactly("GET /api/v1/ops/audit-logs");

        ResponseEntity<JsonNode> operatorSendsMoney = exchange(HttpMethod.POST, "/api/v1/transfers",
                TestTokens.operation(), UUID.randomUUID().toString(), body(account, bank.open("0"), "1"));
        assertThat(operatorSendsMoney.getStatusCode().value()).isEqualTo(403);
    }

    @Test
    void unlistedPathsAreClosed() {
        assertThat(get("/some-other-path", TestTokens.operation()).getStatusCode().value()).isEqualTo(403);
    }

    private void assertUnauthenticated(String reason, String token) {
        ResponseEntity<JsonNode> response = get("/api/v1/accounts", token);
        assertThat(response.getStatusCode().value()).as(reason).isEqualTo(401);
        assertThat(code(response)).as(reason).isEqualTo("UNAUTHENTICATED");
    }

    private List<String> auditOutcomes(UUID resourceId) {
        return jdbc.sql("SELECT action || ' ' || outcome FROM audit_logs WHERE resource_id = ? ORDER BY id")
                .param(resourceId.toString()).query(String.class).list();
    }
}
