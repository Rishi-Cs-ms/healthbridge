# HealthBridge

HealthBridge is a Java 21 / Spring Boot modular monolith for HL7v2 ingestion, ledger-backed deduplication, event normalization, and dead-letter replay.

## Architecture

```text
POST /api/v1/hl7
        |
        v
     Ledger
        |
        v
  hl7.raw.v2
        |
        v
 Hl7ToFhirMapper
     /       \
    v         v
hl7.normalized.fhir   hl7.dlq.v2
                         |
                         v
                    Replay API
                         |
                         +----> hl7.raw.v2
```

The application modules live under `com.healthbridge.healthbridge`: `ingestion`, `ledger`, `processing`, `replay`, and `shared`.

## Local setup

Start Kafka and PostgreSQL:

```sh
docker compose up -d
```

Run the test suite:

```sh
./mvnw test
```

Run the application with local PostgreSQL and an operator password:

```sh
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/healthbridge \
SPRING_DATASOURCE_USERNAME=healthbridge \
SPRING_DATASOURCE_PASSWORD=healthbridge \
SPRING_KAFKA_BOOTSTRAP_SERVERS=localhost:9092 \
./mvnw spring-boot:run \
  -Dspring-boot.run.arguments='--healthbridge.security.operator-password=change-me'
```

The operator account name is `operator`. Do not use the example password outside local development.

## 90-second demo

Run the application and set `OPERATOR_PASSWORD` first. The first request returns `202 Accepted` with an `AA` acknowledgment; submitting the identical message again returns `200 OK`. Prepare a quarantined entry for the final command; it lists current entries and replays the specified entry once.

```sh
curl --fail-with-body -i -H 'Content-Type: text/plain' --data-binary @tests/fixtures/hl7/adt_a01_valid.hl7 http://localhost:8080/api/v1/hl7
```

```sh
curl --fail-with-body -i -H 'Content-Type: text/plain' --data-binary @tests/fixtures/hl7/adt_a01_valid.hl7 http://localhost:8080/api/v1/hl7
```

```sh
curl --fail-with-body --user "operator:${OPERATOR_PASSWORD}" http://localhost:8080/api/v1/dlq --next --fail-with-body --user "operator:${OPERATOR_PASSWORD}" --request POST http://localhost:8080/api/v1/dlq/{messageControlId}/replay
```

Replace `{messageControlId}` with an entry ID shown by the list request. Replay returns `202 Accepted`; replaying that entry again returns `409 Conflict`. Never expose raw HL7 or patient identifiers in demo output or logs.

## More

- [Architecture decision record](docs/adr/001-modular-monolith-with-kafka.md)
- [DLQ surge runbook](docs/runbooks/dlq-surge.md)
- [Terraform AWS skeleton](infra/terraform/)
