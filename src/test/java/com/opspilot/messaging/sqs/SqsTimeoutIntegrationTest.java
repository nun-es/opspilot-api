package com.opspilot.messaging.sqs;

import com.opspilot.messaging.config.SqsTimeouts;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.ApiCallTimeoutException;
import software.amazon.awssdk.http.apache5.Apache5HttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.retries.StandardRetryStrategy;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.*;

import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;

/** Real SDK against loopback only: no AWS credentials or external endpoints. */
class SqsTimeoutIntegrationTest {
    @Test
    void sendMessageTimesOutIncludingInternalRetries() throws Exception {
        try (var endpoint = new Endpoint(30_000)) {
            long started = System.nanoTime();
            assertThatThrownBy(() -> endpoint.client.sendMessage(SendMessageRequest.builder()
                    .queueUrl(endpoint.queueUrl()).messageBody("test")
                    .overrideConfiguration(SqsTimeouts.SEND.override()).build()))
                    .isInstanceOfAny(ApiCallTimeoutException.class,
                            software.amazon.awssdk.core.exception.ApiCallAttemptTimeoutException.class);
            assertThat(elapsed(started)).isBetween(Duration.ofSeconds(13), Duration.ofSeconds(22));
            assertThat(endpoint.requests.get()).isGreaterThan(1);
        }
    }

    @Test
    void changeVisibilityTimesOutBeforeRenewalMarginIsConsumed() throws Exception {
        try (var endpoint = new Endpoint(30_000)) {
            long started = System.nanoTime();
            assertThatThrownBy(() -> endpoint.client.changeMessageVisibility(ChangeMessageVisibilityRequest.builder()
                    .queueUrl(endpoint.queueUrl()).receiptHandle("receipt").visibilityTimeout(120)
                    .overrideConfiguration(SqsTimeouts.VISIBILITY.override()).build()))
                    .isInstanceOfAny(ApiCallTimeoutException.class,
                            software.amazon.awssdk.core.exception.ApiCallAttemptTimeoutException.class);
            assertThat(elapsed(started)).isBetween(Duration.ofSeconds(8), Duration.ofSeconds(17));
            assertThat(endpoint.requests.get()).isGreaterThan(1);
        }
    }

    @Test
    void receiveMessageAllowsFullTwentySecondLongPoll() throws Exception {
        try (var endpoint = new Endpoint(20_100)) {
            long started = System.nanoTime();
            var response = endpoint.client.receiveMessage(ReceiveMessageRequest.builder()
                    .queueUrl(endpoint.queueUrl()).waitTimeSeconds(20)
                    .overrideConfiguration(SqsTimeouts.RECEIVE.override()).build());
            assertThat(response.messages()).isEmpty();
            assertThat(elapsed(started)).isGreaterThanOrEqualTo(Duration.ofSeconds(20));
            assertThat(endpoint.requests.get()).isEqualTo(1);
        }
    }

    private static Duration elapsed(long started) {
        return Duration.ofNanos(System.nanoTime() - started);
    }

    private static final class Endpoint implements AutoCloseable {
        private final HttpServer server;
        private final java.util.concurrent.ExecutorService executor = Executors.newCachedThreadPool();
        private final AtomicInteger requests = new AtomicInteger();
        private final SqsClient client;

        private Endpoint(long delayMillis) throws Exception {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.setExecutor(executor);
            server.createContext("/", exchange -> {
                requests.incrementAndGet();
                try {
                    exchange.getRequestBody().readAllBytes();
                    Thread.sleep(delayMillis);
                    byte[] body = "{\"Messages\":[]}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/x-amz-json-1.0");
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                } catch (InterruptedException failure) {
                    Thread.currentThread().interrupt();
                } finally {
                    exchange.close();
                }
            });
            server.start();
            client = SqsClient.builder().region(Region.US_EAST_1)
                    .endpointOverride(URI.create("http://127.0.0.1:" + server.getAddress().getPort()))
                    .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                    .httpClientBuilder(Apache5HttpClient.builder().connectionTimeout(Duration.ofSeconds(2))
                            .connectionAcquisitionTimeout(Duration.ofSeconds(2)).socketTimeout(Duration.ofSeconds(25)))
                    .overrideConfiguration(config -> config.retryStrategy(StandardRetryStrategy.builder().maxAttempts(3).build()))
                    .build();
        }

        private String queueUrl() {
            return "http://127.0.0.1:" + server.getAddress().getPort() + "/123456789012/test";
        }

        @Override
        public void close() {
            client.close();
            server.stop(0);
            executor.shutdownNow();
        }
    }
}
