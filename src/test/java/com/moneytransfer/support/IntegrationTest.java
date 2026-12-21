package com.moneytransfer.support;

import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.moneytransfer.support.TestBank.TestAccount;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.kafka.KafkaContainer;

/**
 * Base for tests that call the application over HTTP on real PostgreSQL and Kafka. The containers and the Spring
 * context are shared by all test classes; Testcontainers removes the containers when the JVM exits.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import({TestBank.class, SqlRecorder.class})
public abstract class IntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17.12-alpine");

    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:3.9.2");

    /** Serves as both the JWKS endpoint and the fake notification provider. */
    protected static final WireMockServer WIREMOCK = new WireMockServer(wireMockConfig().dynamicPort());

    static {
        POSTGRES.start();
        KAFKA.start();
        WIREMOCK.start();
        WIREMOCK.stubFor(WireMock.get("/certs").willReturn(okJson(TestTokens.jwks())));
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> TestTokens.ISSUER);
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri", () -> WIREMOCK.baseUrl() + "/certs");
        registry.add("wiremock.url", WIREMOCK::baseUrl);
    }

    @Autowired
    protected TestRestTemplate http;
    @Autowired
    protected TestBank bank;
    @Autowired
    protected JdbcClient jdbc;

    protected ResponseEntity<JsonNode> get(String path, String token) {
        return exchange(HttpMethod.GET, path, token, null, null);
    }

    protected ResponseEntity<JsonNode> transfer(TestAccount from, TestAccount to, String amount) {
        return transfer(from, to, amount, UUID.randomUUID().toString());
    }

    protected ResponseEntity<JsonNode> transfer(TestAccount from, TestAccount to, String amount, String key) {
        return exchange(HttpMethod.POST, "/api/v1/transfers", from.token(), key, body(from, to, amount));
    }

    protected ResponseEntity<JsonNode> exchange(HttpMethod method, String path, String token, String key, Object body) {
        HttpHeaders headers = new HttpHeaders();
        if (token != null) {
            headers.setBearerAuth(token);
        }
        if (key != null) {
            headers.set("Idempotency-Key", key);
        }
        return http.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
    }

    protected static Map<String, Object> body(TestAccount from, TestAccount to, String amount) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("fromAccountId", from.id());
        body.put("toIban", to.iban());
        body.put("amount", amount);
        body.put("currency", "TRY");
        body.put("description", "test");
        return body;
    }

    protected static String code(ResponseEntity<JsonNode> response) {
        return response.getBody().path("code").asText();
    }
}
