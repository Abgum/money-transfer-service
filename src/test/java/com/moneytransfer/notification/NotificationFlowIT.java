package com.moneytransfer.notification;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import com.github.tomakehurst.wiremock.matching.RequestPatternBuilder;
import com.moneytransfer.support.IntegrationTest;
import com.moneytransfer.support.TestBank.TestAccount;
import com.moneytransfer.support.TestTokens;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.kafka.core.KafkaTemplate;

/** End to end: HTTP request, outbox, Kafka, consumer, provider. */
class NotificationFlowIT extends IntegrationTest {

    private static final Duration PATIENCE = Duration.ofSeconds(40);

    @Autowired
    private CircuitBreakerRegistry circuitBreakers;
    @Autowired
    private KafkaTemplate<String, String> kafka;

    private TestAccount from;
    private TestAccount to;

    @BeforeEach
    void setUp() {
        circuitBreaker().reset();
        providerAnswers(202);
        from = bank.open("100.00");
        to = bank.open("0");
    }

    @AfterEach
    void providerRecovers() {
        providerAnswers(202);
    }

    @Test
    void bothPartiesGetSmsAndEmail() {
        String transferId = send("10");

        awaitStatuses(transferId, "SENT", 4);
        WIREMOCK.verify(1, messagesTo("sms", phoneOf(from)));
        WIREMOCK.verify(1, messagesTo("sms", phoneOf(to)));
    }

    @Test
    void transferSurvivesProviderOutageAndNotificationArrivesInTheEnd() {
        providerAnswers(503);

        String transferId = send("10");

        assertThat(bank.balance(from)).as("the provider does not affect the transfer").isEqualByComparingTo("90");
        await().atMost(PATIENCE).until(() -> attempts(transferId) >= 8); // four notifications, at least two rounds
        assertThat(statuses(transferId)).containsOnly("PENDING");

        providerAnswers(202);

        awaitStatuses(transferId, "SENT", 4);
    }

    @Test
    void exhaustedNotificationIsParkedAndCanBeRetriedByOperation() {
        providerAnswers(503);
        String transferId = send("10");
        awaitStatuses(transferId, "FAILED", 4);

        providerAnswers(202);
        circuitBreaker().reset();
        UUID failed = jdbc.sql("SELECT id FROM notifications WHERE transfer_id = ?::uuid LIMIT 1").param(transferId)
                .query(UUID.class).single();
        String path = "/api/v1/ops/notifications/" + failed + "/retry";

        assertThat(exchange(HttpMethod.POST, path, from.token(), null, null).getStatusCode().value())
                .as("customers may not do this").isEqualTo(403);
        assertThat(exchange(HttpMethod.POST, path, TestTokens.operation(), null, null).getStatusCode().value())
                .isEqualTo(202);

        awaitStatuses(transferId, "SENT", 4);
        assertThat(code(exchange(HttpMethod.POST, path, TestTokens.operation(), null, null)))
                .isEqualTo("NOTIFICATION_NOT_RETRYABLE");
    }

    @Test
    void sameEventDeliveredTwiceNotifiesOnce() {
        String transferId = send("10");
        awaitStatuses(transferId, "SENT", 4);

        // The relay crashing after writing to Kafka but before marking the row: the same event is published again.
        jdbc.sql("UPDATE outbox_events SET published_at = NULL WHERE payload ->> 'transferId' = ?")
                .param(transferId).update();
        await().atMost(PATIENCE).until(() -> jdbc.sql(
                        "SELECT count(*) FROM outbox_events WHERE payload ->> 'transferId' = ? AND published_at IS NOT NULL")
                .param(transferId).query(Long.class).single() == 1);
        String marker = send("1"); // same key, same partition: once this is processed, so is everything before it
        awaitStatuses(marker, "SENT", 4);

        WIREMOCK.verify(2, messagesTo("sms", phoneOf(from))); // one for the first transfer, one for the marker
    }

    @Test
    void unreadableMessageDoesNotBlockTheQueue() {
        kafka.send("transfer.completed", from.customerId().toString(), "{broken json");

        awaitStatuses(send("10"), "SENT", 4);
    }

    @Test
    void openCircuitStopsCallingTheProvider() {
        circuitBreaker().transitionToForcedOpenState();
        WIREMOCK.resetRequests();

        String transferId = send("10");
        await().atMost(PATIENCE).until(() -> attempts(transferId) >= 4);

        WIREMOCK.verify(0, postRequestedFor(urlPathMatching("/messages/.*"))
                .withRequestBody(matchingJsonPath("$.to", equalTo(phoneOf(from)))));
        circuitBreaker().reset();
        awaitStatuses(transferId, "SENT", 4);
    }

    private String send(String amount) {
        return transfer(from, to, amount).getBody().path("id").asText();
    }

    private static void providerAnswers(int status) {
        WIREMOCK.stubFor(post(urlPathMatching("/messages/.*")).willReturn(aResponse().withStatus(status)));
    }

    private CircuitBreaker circuitBreaker() {
        return circuitBreakers.circuitBreaker("notification-provider");
    }

    private void awaitStatuses(String transferId, String status, int count) {
        await().atMost(PATIENCE).untilAsserted(() ->
                assertThat(statuses(transferId)).hasSize(count).containsOnly(status));
    }

    private List<String> statuses(String transferId) {
        return jdbc.sql("SELECT status FROM notifications WHERE transfer_id = ?::uuid").param(transferId)
                .query(String.class).list();
    }

    private long attempts(String transferId) {
        return jdbc.sql("SELECT COALESCE(SUM(attempts), 0) FROM notifications WHERE transfer_id = ?::uuid")
                .param(transferId).query(Long.class).single();
    }

    private String phoneOf(TestAccount account) {
        return jdbc.sql("SELECT phone FROM customers WHERE id = ?").param(account.customerId())
                .query(String.class).single();
    }

    private static RequestPatternBuilder messagesTo(String channel, String address) {
        return postRequestedFor(urlPathMatching("/messages/" + channel))
                .withRequestBody(matchingJsonPath("$.to", equalTo(address)));
    }
}
