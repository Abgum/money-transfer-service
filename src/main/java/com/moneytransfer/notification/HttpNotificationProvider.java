package com.moneytransfer.notification;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;

import com.moneytransfer.common.correlation.CorrelationId;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
class HttpNotificationProvider implements NotificationProvider {

    private final RestClient client;

    HttpNotificationProvider(RestClient.Builder builder,
                             @Value("${app.notification.provider.url}") String url,
                             @Value("${app.notification.provider.connect-timeout}") Duration connectTimeout,
                             @Value("${app.notification.provider.read-timeout}") Duration readTimeout) {
        // Without timeouts, a provider that never answers would hold the consumer thread forever.
        ClientHttpRequestFactorySettings timeouts = ClientHttpRequestFactorySettings.defaults()
                .withConnectTimeout(connectTimeout)
                .withReadTimeout(readTimeout);
        this.client = builder.baseUrl(url)
                // The JDK client tries an HTTP/2 upgrade over plain HTTP; servers that do not expect it drop the call.
                .requestFactory(ClientHttpRequestFactoryBuilder.jdk()
                        .withHttpClientCustomizer(http -> http.version(HttpClient.Version.HTTP_1_1))
                        .build(timeouts))
                .build();
    }

    /**
     * When the provider is down the circuit opens: calls fail immediately instead of waiting for a 2-second timeout,
     * and a struggling provider gets no extra load. The notification is not lost; the retry topic brings it back.
     */
    @Override
    @CircuitBreaker(name = "notification-provider")
    public void send(UUID id, NotificationChannel channel, String address, String text) {
        client.post()
                .uri("/messages/{channel}", channel.name().toLowerCase(Locale.ROOT))
                .header("Idempotency-Key", id.toString())
                .headers(headers -> {
                    if (CorrelationId.current() != null) {
                        headers.set(CorrelationId.HEADER, CorrelationId.current());
                    }
                })
                .body(new Message(address, text))
                .retrieve()
                .toBodilessEntity(); // throws on 4xx and 5xx
    }

    record Message(String to, String text) {
    }
}
