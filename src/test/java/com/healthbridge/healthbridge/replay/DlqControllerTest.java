package com.healthbridge.healthbridge.replay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.healthbridge.healthbridge.ingestion.Hl7MessageParser;
import com.healthbridge.healthbridge.ledger.Hl7MessageLedgerRepository;
import com.healthbridge.healthbridge.processing.Hl7RawEventConsumer;
import com.healthbridge.healthbridge.processing.Hl7ToFhirMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

@SpringBootTest(properties = {
    "healthbridge.security.operator-password=test-operator-password",
    "healthbridge.security.ingestion-api-key=test-api-key",
    "spring.kafka.listener.auto-startup=false"
})
@AutoConfigureMockMvc
class bDlqControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DlqService dlqService;

    @Autowired
    private Hl7RawEventConsumer rawEventConsumer;

    @Autowired
    private Hl7MessageLedgerRepository ledgerRepository;

    @MockitoBean
    private KafkaTemplate<String, String> kafkaTemplate;

    @Test
    void unauthenticatedAndNonOperatorRequestsCannotAccessDlq() throws Exception {
        dlqService.quarantine("AUTH-CHECK", "bad payload", "corr-auth", "BAD", "Unmappable");

        mockMvc.perform(get("/api/v1/dlq"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/dlq/AUTH-CHECK/replay"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/dlq").with(user("viewer").roles("USER")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/dlq/AUTH-CHECK/replay")
                        .with(user("viewer").roles("USER")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/messages/AUTH-CHECK"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/messages/AUTH-CHECK")
                        .with(user("viewer").roles("USER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void operatorCanQueryMessageLineageWithoutRawPayload() throws Exception {
        dlqService.quarantine("LINEAGE-CHECK", "SENSITIVE-RAW-SEGMENTS", "corr-lineage", "BAD", "Unmappable");

        String body = mockMvc.perform(get("/api/v1/messages/LINEAGE-CHECK")
                        .with(httpBasic("operator", "test-operator-password")))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertTrue(body.contains("\"messageControlId\":\"LINEAGE-CHECK\""));
        assertTrue(body.contains("\"ledgerStatus\":\"NOT_FOUND\""));
        assertTrue(body.contains("\"status\":\"QUARANTINED\""));
        assertTrue(!body.contains("SENSITIVE-RAW-SEGMENTS"));
    }

    @Test
    void operatorCanListReplayAndSeeConflictWhenReplayingAgain() throws Exception {
        dlqService.quarantine("REPLAY-ONCE", "malformed payload", "corr-replay", "BAD", "Unmappable");

        mockMvc.perform(get("/api/v1/dlq")
                        .param("status", "QUARANTINED")
                        .param("page", "0")
                        .param("size", "20")
                        .with(httpBasic("operator", "test-operator-password")))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"messageControlId\":\"REPLAY-ONCE\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"replayed\":false")));

        mockMvc.perform(post("/api/v1/dlq/REPLAY-ONCE/replay")
                        .with(httpBasic("operator", "test-operator-password")))
                .andExpect(status().isAccepted());
        mockMvc.perform(get("/api/v1/dlq")
                        .param("status", "REPLAYED")
                        .with(httpBasic("operator", "test-operator-password")))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"replayed\":true")));

        String conflict = mockMvc.perform(post("/api/v1/dlq/REPLAY-ONCE/replay")
                        .with(httpBasic("operator", "test-operator-password")))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(conflict.contains("\"status\":409"));
        assertEquals(1, countKafkaReplayInvocations("hl7.raw.v2", "REPLAY-ONCE"));
    }

    @Test
    void validIngestProcessesToNormalizedAndMalformedRawInputCanBeReplayed() throws Exception {
        String validHl7 = readFixture("adt_a01_valid.hl7");
        mockMvc.perform(post("/api/v1/hl7")
                        .contentType("text/plain")
                        .header("X-API-Key", "test-api-key")
                        .content(validHl7))
                .andExpect(status().isAccepted());

        assertEquals(1L, ledgerRepository.countBySendingFacilityAndMessageControlId("TEST", "MSG000001"));
        org.mockito.Mockito.verify(kafkaTemplate)
                .send("hl7.raw.v2", "MSG000001", validHl7);
        rawEventConsumer.consume(new ConsumerRecord<>("hl7.raw.v2", 0, 0L, "MSG000001", validHl7));
        org.mockito.Mockito.verify(kafkaTemplate, org.mockito.Mockito.atLeastOnce())
                .send(org.mockito.ArgumentMatchers.eq("hl7.normalized.fhir"),
                        org.mockito.ArgumentMatchers.eq("MSG000001"),
                        org.mockito.ArgumentMatchers.contains("\"eventType\":\"ADT^A01\""));

        String malformedHl7 = readFixture("malformed_missing_msh.hl7");
        rawEventConsumer.consume(new ConsumerRecord<>("hl7.raw.v2", 0, 1L, "MALFORMED-REPLAY", malformedHl7));
        assertTrue(dlqService.list().stream()
                .anyMatch(entry -> entry.event().messageControlId().equals("MALFORMED-REPLAY")));

        mockMvc.perform(post("/api/v1/dlq/MALFORMED-REPLAY/replay")
                        .with(httpBasic("operator", "test-operator-password")))
                .andExpect(status().isAccepted());
        org.mockito.Mockito.verify(kafkaTemplate)
                .send("hl7.raw.v2", "MALFORMED-REPLAY", malformedHl7);
    }

    private int countKafkaReplayInvocations(String topic, String key) {
        return (int) org.mockito.Mockito.mockingDetails(kafkaTemplate).getInvocations().stream()
                .filter(invocation -> invocation.getMethod().getName().equals("send"))
                .filter(invocation -> invocation.getArguments().length >= 3)
                .filter(invocation -> topic.equals(invocation.getArguments()[0]))
                .filter(invocation -> key.equals(invocation.getArguments()[1]))
                .count();
    }

    private static String readFixture(String name) throws Exception {
        return Files.readString(Path.of("tests", "fixtures", "hl7", name))
                .replace("\r\n", "\r")
                .replace("\n", "\r");
    }
}
