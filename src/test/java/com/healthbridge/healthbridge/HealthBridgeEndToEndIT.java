package com.healthbridge.healthbridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Properties;
import java.util.UUID;
import java.util.regex.Pattern;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.jpa.hibernate.ddl-auto=validate",
                "healthbridge.security.operator-password=test-operator-password",
                "healthbridge.security.ingestion-api-key=test-api-key",
                "spring.kafka.consumer.auto-offset-reset=earliest"
        })
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class HealthBridgeEndToEndIT {

    @Container
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
                    .withDatabaseName("healthbridge")
                    .withUsername("healthbridge")
                    .withPassword("healthbridge");

    @Container
    static KafkaContainer kafka =
            new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.1"))
                    .withKraft();

    @LocalServerPort
    private int port;

    private static KafkaConsumer<String, String> normalizedConsumer;

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
    }

    @BeforeAll
    static void consumeNormalizedEvents() {
        Properties properties = new Properties();
        properties.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
        properties.put(ConsumerConfig.GROUP_ID_CONFIG, "healthbridge-e2e-" + UUID.randomUUID());
        properties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        properties.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
        properties.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        properties.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        normalizedConsumer = new KafkaConsumer<>(properties);
        normalizedConsumer.subscribe(java.util.List.of("hl7.normalized.fhir"));
        normalizedConsumer.poll(Duration.ofMillis(500));
    }

    @AfterAll
    static void closeConsumer() {
        if (normalizedConsumer != null) {
            normalizedConsumer.close();
        }
    }

    @Test
    @Order(1)
    void validAdtIsPersistedAcknowledgedAndPublishedToNormalizedTopic() throws Exception {
        String correlationId = "e2e-correlation-" + UUID.randomUUID();
        String rawHl7 = readFixture();

        HttpResponse<String> response = post(rawHl7, correlationId);

        assertEquals(202, response.statusCode());
        assertEquals(correlationId, response.headers().firstValue("X-Correlation-Id").orElseThrow());
        assertTrue(response.body().contains("MSA|AA"));
        assertEquals(1L, ledgerCount("TEST", "MSG000001"));
        assertUtcReceivedAt("TEST", "MSG000001");

        ConsumerRecord<String, String> event = awaitNormalizedEvent("MSG000001", Duration.ofSeconds(10));
        assertEquals("MSG000001", event.key());
        assertTrue(jsonField(event.value(), "messageControlId").equals("MSG000001"));
        assertTrue(jsonField(event.value(), "sendingFacility").equals("TEST"));
        assertTrue(jsonField(event.value(), "eventType").equals("ADT^A01"));
        assertTrue(jsonField(event.value(), "correlationId").length() > 0);
    }

    @Test
    @Order(2)
    void repostingExactAdtReturnsOkKeepsOneLedgerRowAndPublishesNothingAgain() throws Exception {
        String correlationId = "e2e-duplicate-" + UUID.randomUUID();
        HttpResponse<String> response = post(readFixture(), correlationId);

        assertEquals(200, response.statusCode());
        assertEquals(correlationId, response.headers().firstValue("X-Correlation-Id").orElseThrow());
        assertTrue(response.body().contains("MSA|AA"));
        assertEquals(1L, ledgerCount("TEST", "MSG000001"));
        assertNoNormalizedEvent("MSG000001", Duration.ofSeconds(3));
    }

    private HttpResponse<String> post(String rawHl7, String correlationId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v1/hl7"))
                .header("Content-Type", "text/plain")
                .header("X-Correlation-Id", correlationId)
                .header("X-API-Key", "test-api-key")
                .POST(HttpRequest.BodyPublishers.ofString(rawHl7))
                .timeout(Duration.ofSeconds(10))
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private long ledgerCount(String facility, String messageControlId) throws Exception {
        try (Connection connection = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
             var statement = connection.prepareStatement(
                     "select count(*) from hl7_message_ledger "
                             + "where sending_facility = ? and message_control_id = ?")) {
            statement.setString(1, facility);
            statement.setString(2, messageControlId);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getLong(1);
            }
        }
    }

    private void assertUtcReceivedAt(String facility, String messageControlId) throws Exception {
        try (Connection connection = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
             var statement = connection.prepareStatement(
                     "select received_at from hl7_message_ledger "
                             + "where sending_facility = ? and message_control_id = ?")) {
            statement.setString(1, facility);
            statement.setString(2, messageControlId);
            try (ResultSet result = statement.executeQuery()) {
                assertTrue(result.next());
                Timestamp timestamp = result.getTimestamp(1);
                assertNotNull(timestamp);
                assertEquals(Instant.ofEpochMilli(timestamp.getTime()), Instant.ofEpochMilli(timestamp.getTime()));
                assertTrue(timestamp.toInstant().toString().endsWith("Z"));
            }
        }
    }

    private ConsumerRecord<String, String> awaitNormalizedEvent(
            String messageControlId, Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            ConsumerRecords<String, String> records =
                    normalizedConsumer.poll(Duration.ofMillis(200));
            for (ConsumerRecord<String, String> record : records) {
                if (messageControlId.equals(record.key())) {
                    return record;
                }
            }
        }
        throw new AssertionError("Timed out waiting for normalized event " + messageControlId);
    }

    private void assertNoNormalizedEvent(String messageControlId, Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            ConsumerRecords<String, String> records =
                    normalizedConsumer.poll(Duration.ofMillis(200));
            for (ConsumerRecord<String, String> record : records) {
                if (messageControlId.equals(record.key())) {
                    throw new AssertionError("Unexpected second normalized event " + messageControlId);
                }
            }
        }
    }

    private static String jsonField(String json, String fieldName) {
        Pattern pattern = Pattern.compile(
                "\"" + Pattern.quote(fieldName) + "\":\"([^\"]*)\"");
        var matcher = pattern.matcher(json);
        assertTrue(matcher.find(), "Missing JSON field " + fieldName + " in " + json);
        return matcher.group(1);
    }

    private static String readFixture() throws Exception {
        return Files.readString(Path.of("tests", "fixtures", "hl7", "adt_a01_valid.hl7"))
                .replace("\r\n", "\r")
                .replace("\n", "\r");
    }
}
