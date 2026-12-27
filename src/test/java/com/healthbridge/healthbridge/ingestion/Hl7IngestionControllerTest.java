package com.healthbridge.healthbridge.ingestion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ca.uhn.hl7v2.parser.PipeParser;
import ca.uhn.hl7v2.util.Terser;
import com.healthbridge.healthbridge.ledger.MessageLedgerResult;
import com.healthbridge.healthbridge.ledger.MessageLedgerService;
import com.healthbridge.healthbridge.shared.CorrelationIdFilter;
import com.healthbridge.healthbridge.shared.GlobalExceptionHandler;
import com.healthbridge.healthbridge.shared.IngestionApiKeyFilter;
import com.healthbridge.healthbridge.shared.HealthBridgeMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class Hl7IngestionControllerTest {

    private final MessageLedgerService ledgerService = mock(MessageLedgerService.class);
    private final KafkaTemplate<String, String> kafkaTemplate = mock(KafkaTemplate.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        Hl7MessageParser messageParser = new Hl7MessageParser(new PipeParser());
        Hl7AcknowledgementBuilder acknowledgementBuilder =
                new Hl7AcknowledgementBuilder(messageParser);
        Hl7KafkaProducer kafkaProducer = new Hl7KafkaProducer(kafkaTemplate);
        Hl7IngestionController controller =
                new Hl7IngestionController(
                        messageParser,
                        acknowledgementBuilder,
                        ledgerService,
                        kafkaProducer,
                        new HealthBridgeMetrics(new SimpleMeterRegistry()));
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .addFilters(new CorrelationIdFilter())
                .addFilters(new IngestionApiKeyFilter("test-api-key"))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void validMessageIsRecordedPublishedAndAcknowledged() throws Exception {
        when(ledgerService.record("TEST", "MSG000001")).thenReturn(MessageLedgerResult.NEW);
        String rawHl7 = readFixture("adt_a01_valid.hl7");

        String acknowledgement = mockMvc.perform(post("/api/v1/hl7")
                        .contentType("text/plain")
                        .header("X-API-Key", "test-api-key")
                        .content(rawHl7))
                .andExpect(status().isAccepted())
                .andExpect(content().contentTypeCompatibleWith("application/hl7-v2"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertEquals("AA", new Terser(new PipeParser().parse(acknowledgement)).get("/MSA-1"));
        verify(ledgerService).record("TEST", "MSG000001");
        verify(kafkaTemplate).send(eq("hl7.raw.v2"), eq("MSG000001"), eq(rawHl7));
    }

    @Test
    void duplicateMessageReturnsOkWithoutPublishingAgain() throws Exception {
        when(ledgerService.record("TEST", "MSG000001")).thenReturn(MessageLedgerResult.DUPLICATE);

        mockMvc.perform(post("/api/v1/hl7")
                        .contentType("text/plain")
                        .header("X-API-Key", "test-api-key")
                        .content(readFixture("adt_a01_valid.hl7")))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/hl7-v2"));

        verify(ledgerService).record("TEST", "MSG000001");
        verifyNoInteractions(kafkaTemplate);
    }

    @Test
    void malformedMessageReturnsProblemDetailAndErrorAckWithoutRecordingOrPublishing() throws Exception {
        String response = mockMvc.perform(post("/api/v1/hl7")
                        .contentType("text/plain")
                        .header("X-API-Key", "test-api-key")
                        .content(readFixture("malformed_missing_msh.hl7")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(response.contains("\"status\":400"));
        assertTrue(response.contains("\"acknowledgement\""));
        assertTrue(response.contains("MSA|AE"));
        verifyNoInteractions(ledgerService, kafkaTemplate);
    }

    @Test
    void missingOrInvalidApiKeyReturnsUnauthorizedProblemDetail() throws Exception {
        mockMvc.perform(post("/api/v1/hl7")
                        .contentType("text/plain")
                        .content(readFixture("adt_a01_valid.hl7")))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        mockMvc.perform(post("/api/v1/hl7")
                        .header("X-API-Key", "wrong-key")
                        .contentType("text/plain")
                        .content(readFixture("adt_a01_valid.hl7")))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    private static String readFixture(String name) throws Exception {
        return Files.readString(Path.of("tests", "fixtures", "hl7", name))
                .replace("\r\n", "\r")
                .replace("\n", "\r");
    }
}
