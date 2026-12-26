package com.healthbridge.healthbridge.ingestion;

import ca.uhn.hl7v2.parser.Parser;
import ca.uhn.hl7v2.parser.PipeParser;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class HapiConfiguration {

    @Bean
    Parser hl7PipeParser() {
        return new PipeParser();
    }
}
