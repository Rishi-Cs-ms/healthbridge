package com.healthbridge.healthbridge.ingestion;

import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.model.Message;
import ca.uhn.hl7v2.parser.Parser;
import ca.uhn.hl7v2.parser.ParserConfiguration;
import ca.uhn.hl7v2.util.Terser;
import ca.uhn.hl7v2.util.idgenerator.UUIDGenerator;
import java.io.IOException;
import org.springframework.stereotype.Component;

@Component
public class Hl7MessageParser {

    private final Parser parser;

    public Hl7MessageParser(Parser parser) {
        this.parser = parser;
        ParserConfiguration configuration = parser.getParserConfiguration();
        configuration.setIdGenerator(new UUIDGenerator());
        parser.setParserConfiguration(configuration);
    }

    public ParsedHl7Message parse(String rawHl7) throws HL7Exception {
        Message message = parser.parse(rawHl7);
        Terser terser = new Terser(message);
        String messageType = terser.get("/MSH-9-1") + "^" + terser.get("/MSH-9-2");

        return new ParsedHl7Message(
                message,
                terser.get("/MSH-10"),
                messageType,
                terser.get("/MSH-4-1"));
    }

    String encode(Message message) throws HL7Exception, IOException {
        return parser.encode(message);
    }
}
