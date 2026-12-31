# HealthBridge

HealthBridge is a Java 21 / Spring Boot modular monolith that demonstrates an integration service for receiving HL7 v2 clinical messages, recording message lineage, deduplicating deliveries, and asynchronously converting supported messages into a normalized JSON event. It also provides operator APIs for inspecting quarantined processing failures and requesting replay.

The project is an integration-platform reference and learning project, not a complete hospital information system, an HL7 gateway for every message type, or a production-certified FHIR implementation. The mapper currently supports `ADT^A01` admission messages and `ORU^R01` observation/result messages. Its output is a HealthBridge-specific, FHIR-oriented JSON envelope, not a full FHIR resource.

## Architecture

```mermaid
flowchart TB
    Title["<b>HealthBridge — Real-Time HL7 v2 Ingestion, Deduplication &amp; FHIR Normalization on AWS (EKS + MSK)</b><br/>Synchronous HL7 intake; one active Kafka consumer; Lambda handlers are manually invoked in v1"]:::title

    subgraph Runtime["Runtime path and v1 demo boundary"]
        direction LR

        subgraph Callers["SENDERS AND OPERATORS"]
            direction TB
            Sender["EHR / HL7 Sender"]
            Operator["Operator"]
        end

        subgraph EKS["HealthBridge - Spring Boot Modular Monolith (EKS)"]
            direction TB
            Ingest["SYNC INGESTION<br/>X-API-Key + X-Correlation-Id<br/>HL7 parse and ACK"]
            Dedup["Ledger deduplication<br/>unique sending_facility +<br/>message_control_id<br/>duplicate → 200 OK"]
            Producer["Kafka producer<br/>key = messageControlId"]
            Consumer["ACTIVE — ONLY LIVE CONSUMER IN v1<br/>Raw event consumer<br/>group: healthbridge-processing"]
            Mapper["Map supported HL7<br/>to normalized FHIR-oriented event"]
            Quarantine["Unmappable message<br/>quarantine + publish DLQ event"]
            OperatorApi["RBAC-PROTECTED OPERATOR APIs<br/>GET /api/v1/messages/{id} — lineage<br/>GET /api/v1/dlq — list<br/>POST /api/v1/dlq/{id}/replay — one-time replay<br/>duplicate replay → 409"]

            Ingest --> Dedup --> Producer
            Consumer --> Mapper
            Consumer --> Quarantine
        end

        subgraph MSK["Amazon MSK (Apache Kafka — IAM SASL)"]
            direction TB
            Raw[["hl7.raw.v2"]]
            Normalized[["hl7.normalized.fhir"]]
            DlqTopic[["hl7.dlq.v2"]]
        end

        subgraph AWS["PERSISTENCE AND DOWNSTREAM — v1 DEMO BOUNDARY"]
            direction TB
            PG[("PostgreSQL (RDS)<br/>hl7_message_ledger<br/>hl7_dlq_quarantine<br/>No separate raw-PHI document store;<br/>DLQ retains payload for replay")]
            Archive["audit-archiver Lambda<br/><b>Manual invoke in v1 demo</b><br/>MSK event-source mapping<br/>not wired in Terraform"]
            S3[("KMS-encrypted S3 audit bucket<br/>YYYY/MM/DD/&lt;id&gt;.json")]
            Alert["dlq-alerter Lambda<br/><b>Manual invoke in v1 demo</b><br/>MSK event-source mapping<br/>not wired in Terraform"]
            SNS[("SNS alert topic<br/>PHI-free metadata")]
        end
    end

    Legend["LEGEND<br/>Solid arrows = active runtime path<br/>Dashed arrows = planned v2 MSK triggers (no Lambda auto-consumer yet)<br/>PHI-safe structured JSON logs + Micrometer/Prometheus metrics; no FHIR serving DB/API in v1"]:::legend

    Sender -->|"POST /api/v1/hl7"| Ingest
    Ingest -->|"202 Accepted + AA ACK<br/>or 400 + AE/AR rejection"| Sender
    Operator --> OperatorApi
    Dedup <-->|"read / insert ledger row"| PG
    Producer -->|"messageControlId key"| Raw
    Raw -->|"only automatic v1 consumer"| Consumer
    Mapper --> Normalized
    Quarantine --> PG
    Quarantine --> DlqTopic
    OperatorApi <-->|"lineage and DLQ list"| PG
    OperatorApi -->|"replay to raw topic"| Raw
    Normalized -. "planned v2 MSK trigger" .-> Archive
    DlqTopic -. "planned v2 MSK trigger" .-> Alert
    Archive -->|"manual handler writes audit JSON"| S3
    Alert -->|"manual handler publishes alert"| SNS
    Title ~~~ Runtime
    Runtime ~~~ Legend

    classDef title fill:#102a43,color:#ffffff,stroke:#102a43,stroke-width:2px,font-size:19px,font-weight:bold;
    classDef legend fill:#f1f5f9,color:#111827,stroke:#475569,stroke-width:1px;
    classDef manual fill:#fff7ed,color:#7c2d12,stroke:#c2410c,stroke-width:2px;
    classDef active fill:#ecfdf5,color:#064e3b,stroke:#059669,stroke-width:2px;
    class Archive,Alert manual;
    class Consumer active;
    style EKS fill:#eff6ff,stroke:#1d4ed8,stroke-width:2px;
    style MSK fill:#f8fafc,stroke:#1d4ed8,stroke-width:2px,stroke-dasharray:6 4;
    style AWS fill:#f8fafc,stroke:#64748b,stroke-width:1px;
```

**Reading the diagram:** `Hl7RawEventConsumer` is the only automatic Kafka consumer in v1. The Lambda handlers are manually invoked in the demo; Terraform does not wire MSK event-source mappings. PostgreSQL is not a separate raw-document store, but DLQ records retain raw payloads for replay.

### Message lifecycle

1. A sender posts an HL7 v2 payload to `/api/v1/hl7` with an `X-API-Key`. HealthBridge assigns or accepts an `X-Correlation-Id`, parses the message, and returns an HL7 acknowledgment.
2. The ledger records the sending facility and message control ID. A database uniqueness constraint on `(sending_facility, message_control_id)` supports duplicate suppression. A repeated message receives `200 OK`; a new message receives `202 Accepted`.
3. New messages are published to `hl7.raw.v2`, keyed by message control ID. A background consumer maps supported ADT and ORU fields into a normalized event and publishes it to `hl7.normalized.fhir`.
4. A message that passes initial ingestion but cannot be mapped is quarantined in PostgreSQL and published to `hl7.dlq.v2`. An operator can list quarantine records and request replay to the raw topic.
5. Malformed requests rejected during synchronous HL7 parsing return `400 Bad Request` with an HL7 error acknowledgment and an RFC 7807 problem response. They are rejected before Kafka processing and therefore do not automatically create DLQ records.

`202 Accepted` means that the API accepted the message for asynchronous processing; it does not mean that downstream normalization or archival has completed. The current ingestion path writes the ledger and publishes to Kafka as separate operations; it does not implement a transactional outbox.

### AWS deployment model

The Terraform under `infra/terraform/` is infrastructure scaffolding. On the checked-in `main` branch, it defines a VPC and private subnets, an EKS control plane, ECR, PostgreSQL 16 on RDS, a two-broker MSK cluster with IAM authentication, a KMS key, an encrypted/versioned S3 audit bucket, an SNS topic, and the two Lambda functions with their execution roles and log groups.

The AWS scaffold is not a turnkey production deployment: Terraform does **not** create EKS worker nodes, and the Kubernetes Service is `ClusterIP` (no external ingress is included). The Lambda handlers are packaged and deployed, but Terraform does **not** configure event-source mappings or another trigger from MSK/Kafka to invoke them. Add and verify the required compute capacity, network routing, API exposure, event delivery, secrets, and operational controls before using the scaffold as a live environment. The `Deploy AWS` GitHub Actions workflow is manually triggered and updates an application image, Lambda code, and an existing Kubernetes deployment; it does not run `terraform apply`.

## Modules and supporting services

All application modules live under `com.healthbridge.healthbridge`:

| Module | Responsibility |
| --- | --- |
| `ingestion` | HL7 parsing, synchronous validation, ACK generation, and publication of accepted raw messages. |
| `ledger` | PostgreSQL message history and duplicate detection by sending facility and message control ID. |
| `processing` | Asynchronous raw-message consumption and ADT/ORU normalization. |
| `replay` | Message lineage, DLQ listing/quarantine, and operator-requested replay. |
| `shared` | Security filters, correlation IDs, structured-log metadata, metrics, Kafka topic names, and shared exception handling. |

The main data stores and topics are:

| Resource | Purpose |
| --- | --- |
| `hl7_message_ledger` | Records receipt time and the facility/control-ID deduplication key. |
| `hl7_dlq_quarantine` | Stores quarantine status, error metadata, timestamps, and the raw payload for replay. |
| `hl7.raw.v2` | Raw HL7 messages waiting for processing; keyed by message control ID. |
| `hl7.normalized.fhir` | HealthBridge normalized JSON events for downstream consumers. |
| `hl7.dlq.v2` | Quarantine events for downstream alerting or inspection. |

Flyway creates and versions the PostgreSQL schema. Terraform configures MSK with IAM authentication; the local Compose Kafka broker uses plaintext for development. Configure the application Kafka client to match the broker and verify the AWS authentication profile as part of deployment.

## API overview

| Method and path | Access | Purpose |
| --- | --- | --- |
| `POST /api/v1/hl7` | `X-API-Key` | Ingest HL7 v2 text; returns an ACK and correlation ID. |
| `GET /api/v1/messages/{messageControlId}` | HTTP Basic (`operator`) | View message receipt and DLQ lineage metadata. |
| `GET /api/v1/dlq?status=QUARANTINED&page=0&size=20` | HTTP Basic (`operator`) | List paginated quarantine entries. |
| `POST /api/v1/dlq/{id}/replay` | HTTP Basic (`operator`) | Republish a quarantined message; a repeated replay is rejected with `409 Conflict` while the in-memory replay guard is active. |
| `GET /actuator/health` | Public | Application health. |
| `GET /actuator/metrics/healthbridge.hl7.ingested.total` | HTTP Basic (`operator`) | Ingestion counters by message type and outcome. |
| `GET /actuator/metrics/healthbridge.hl7.dlq.total` | HTTP Basic (`operator`) | Quarantine counters by error code. |
| `GET /actuator/metrics/healthbridge.hl7.processing.duration` | HTTP Basic (`operator`) | Processing duration timer. |
| `GET /actuator/prometheus` | HTTP Basic (`operator`) | Prometheus scrape output. |

The configured operator username is `operator`; provide its password through `healthbridge.security.operator-password`. Configure the ingestion key through `healthbridge.security.ingestion-api-key`. Do not commit real credentials.

**Replay limitation:** the current duplicate-replay guard is held in application memory. Although the DLQ status and replay timestamp are stored in PostgreSQL, the guard is not a durable, cluster-wide exactly-once guarantee across pod restarts or multiple replicas.

## Run locally

### Requirements

- Java 21
- Docker Desktop or another Docker Engine
- A terminal with ports `5432`, `9092`, and `8080` available

The root `docker-compose.yml` starts only PostgreSQL 16 and a single-node Kafka broker for local development. Run the Spring Boot application on the host.

```sh
docker compose up -d postgres kafka
./mvnw test
```

In another terminal, set local-only credentials and start the application:

```sh
export API_KEY='local-api-key'
export OPERATOR_PASSWORD='change-this-local-password'
export SPRING_DATASOURCE_URL='jdbc:postgresql://localhost:5432/healthbridge'
export SPRING_DATASOURCE_USERNAME='healthbridge'
export SPRING_DATASOURCE_PASSWORD='healthbridge'
export SPRING_KAFKA_BOOTSTRAP_SERVERS='localhost:9092'

./mvnw spring-boot:run \
  -Dspring-boot.run.arguments="--healthbridge.security.ingestion-api-key=${API_KEY} --healthbridge.security.operator-password=${OPERATOR_PASSWORD}"
```

Flyway applies the migrations at startup. Check health at `http://localhost:8080/actuator/health`. To stop the local dependencies, run `docker compose down`.

### Try the API

The checked-in HL7 fixtures use synthetic data. Ingest one and repeat the same request to see duplicate suppression:

```sh
curl -i \
  -H "X-API-Key: ${API_KEY}" \
  -H 'X-Correlation-Id: local-demo-001' \
  -H 'Content-Type: text/plain' \
  --data-binary @tests/fixtures/hl7/adt_a01_valid.hl7 \
  http://localhost:8080/api/v1/hl7
```

The first request returns `202 Accepted` with an `MSA|AA` acknowledgment; repeating it returns `200 OK` with an acknowledgment. The fixture's message control ID is `MSG000001`.

```sh
# Inspect lineage
curl --user "operator:${OPERATOR_PASSWORD}" \
  http://localhost:8080/api/v1/messages/MSG000001

# Inspect metrics
curl --user "operator:${OPERATOR_PASSWORD}" \
  http://localhost:8080/actuator/metrics/healthbridge.hl7.ingested.total

# List quarantined records
curl --user "operator:${OPERATOR_PASSWORD}" \
  'http://localhost:8080/api/v1/dlq?status=QUARANTINED&page=0&size=20'

# Submit a malformed fixture; this is rejected synchronously, not added to the DLQ
curl -i \
  -H "X-API-Key: ${API_KEY}" \
  -H 'Content-Type: text/plain' \
  --data-binary @tests/fixtures/hl7/malformed_missing_msh.hl7 \
  http://localhost:8080/api/v1/hl7
```

The automated suite includes unit tests and Testcontainers-based integration coverage. Docker must be running for tests that start PostgreSQL or Kafka containers.

## Security, privacy, and operational notes

- The ingestion API key protects the HL7 endpoint; HTTP Basic authentication protects operator lineage, DLQ, replay, and metrics endpoints.
- Structured application logs are configured to emit only correlation ID, message control ID, message type, and status as message metadata. Never add raw HL7, patient names, MRNs, birth dates, or other patient data to logs.
- Logging controls do not remove sensitive data from the processing path: raw HL7 is sent through Kafka and retained in the DLQ table for replay. The normalized event and S3 audit summary can also contain patient identifiers and clinical data. Restrict access, encryption, and retention accordingly.
- The DLQ alerter Lambda filters alerts to `errorCode`, `correlationId`, `messageControlId`, and `failedAt`; it omits raw HL7 and the error reason.
- Use synthetic data for development and demos. This repository does not by itself establish HIPAA compliance or production readiness.

## Repository map

```text
src/main/java/com/healthbridge/healthbridge/   Spring Boot modules
src/main/resources/db/migration/               Flyway PostgreSQL migrations
src/test/java/                                 Unit and integration tests
tests/fixtures/hl7/                            Synthetic ADT, ORU, and malformed messages
infra/terraform/                               AWS infrastructure scaffolding
k8s/                                           Kubernetes workload templates
lambdas/audit-archiver/                        S3 audit handler and tests
lambdas/dlq-alerter/                           PHI-filtered SNS handler and tests
.github/workflows/                             CI and manual AWS deployment workflows
docs/                                          Architecture decisions and runbooks
```

## AWS deployment notes

Review `infra/terraform/` before provisioning; AWS resources can incur ongoing charges. Supply Terraform variables through a secure workflow rather than committing credentials or state. The deployment workflow requires a GitHub OIDC role (`AWS_ROLE_ARN`) and repository configuration for the AWS region, ECR repository, EKS cluster/deployment, and Lambda function names. Start it manually from the repository's **Actions → Deploy AWS** workflow after the target infrastructure and Kubernetes workload are ready.

## Further reading

- [Architecture decision record](docs/adr/001-modular-monolith-with-kafka.md)
- [DLQ surge runbook](docs/runbooks/dlq-surge.md)
- [Terraform AWS scaffolding](infra/terraform/)
- [Audit archiver Lambda](lambdas/audit-archiver/README.md)
- [DLQ alerter Lambda](lambdas/dlq-alerter/README.md)
