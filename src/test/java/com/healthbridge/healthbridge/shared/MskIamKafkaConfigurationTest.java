package com.healthbridge.healthbridge.shared;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;
import java.util.stream.Collectors;
import org.apache.kafka.clients.admin.NewTopic;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
    "spring.profiles.active=aws",
    "spring.kafka.listener.auto-startup=false",
    "spring.kafka.admin.auto-create=false"
})
class MskIamKafkaConfigurationTest {

    @Autowired
    private KafkaProperties kafkaProperties;

    @Autowired
    private ApplicationContext applicationContext;

    @Test
    void configuresKafkaClientsForMskIamAuthentication() {
        assertEquals("SASL_SSL", kafkaProperties.getProperties().get("security.protocol"));
        assertEquals("AWS_MSK_IAM", kafkaProperties.getProperties().get("sasl.mechanism"));
        assertEquals(
                "software.amazon.msk.auth.iam.IAMLoginModule required;",
                kafkaProperties.getProperties().get("sasl.jaas.config"));
        assertEquals(
                "software.amazon.msk.auth.iam.IAMClientCallbackHandler",
                kafkaProperties.getProperties().get("sasl.client.callback.handler.class"));
    }

    @Test
    void declaresAllApplicationTopicsWithReplicationForTheTwoBrokerCluster() {
        var topics = applicationContext.getBeansOfType(NewTopic.class).values();

        assertEquals(
                Set.of("hl7.raw.v2", "hl7.normalized.fhir", "hl7.dlq.v2"),
                topics.stream().map(NewTopic::name).collect(Collectors.toSet()));
        topics.forEach(topic -> assertEquals(2, topic.replicationFactor()));
    }
}
