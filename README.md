# HealthBridge

HealthBridge is a Java 21 / Spring Boot modular monolith for HL7v2 ingestion, ledger-backed deduplication, event normalization, and dead-letter replay.

## Architecture

```text
                    AWS / VPC
┌─────────────────────────────────────────────────────────────────────┐
│  ┌──────────────────────────── EKS ──────────────────────────────┐  │
│  │ HealthBridge modular monolith                                  │  │
│  │ POST /api/v1/hl7 → Ledger → hl7.raw.v2 → Hl7ToFhirMapper       │  │
│  │                                           ├─→ hl7.normalized.fhir│  │
│  │                                           └─→ hl7.dlq.v2        │  │
│  │ GET /api/v1/messages/{id} · operator DLQ Replay API             │  │
│  └──────────────────────────┬─────────────────┬───────────────────┘  │
│                     RDS PostgreSQL       Amazon MSK                  │
│                                              │                       │
│                    ┌─────────────────────────┴───────────────┐       │
│                    │                                         │       │
│             Audit archiver Lambda                    DLQ alerter Lambda
│                    │                                         │       │
│               S3 audit bucket                            SNS topic   │
└─────────────────────────────────────────────────────────────────────┘
```

The application modules live under `com.healthbridge.healthbridge`: `ingestion`, `ledger`, `processing`, `replay`, and `shared`. Kafka remains the asynchronous boundary; the Lambdas are isolated side-jobs for normalized-event archiving and PHI-free DLQ alerts.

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
  -Dspring-boot.run.arguments='--healthbridge.security.operator-password=change-me --healthbridge.security.ingestion-api-key=local-api-key'
```

The operator account name is `operator`. In production, set these credentials through a secret manager, not command history or checked-in configuration.

## 90-second demo

Run the application and set `API_KEY` and `OPERATOR_PASSWORD`. The fixture uses synthetic data; this script changes only its control ID to `MSG-1001`. It creates a synthetic malformed raw Kafka record so the replay section has a quarantined item.

```sh
export API_KEY='local-api-key'
export OPERATOR_PASSWORD='change-me'
sed 's/MSG000001/MSG-1001/g' tests/fixtures/hl7/adt_a01_valid.hl7 > /tmp/healthbridge-adt-a01.hl7
curl --fail-with-body -i -H "X-API-Key: ${API_KEY}" -H 'Content-Type: text/plain' --data-binary @/tmp/healthbridge-adt-a01.hl7 http://localhost:8080/api/v1/hl7
curl --fail-with-body -i -H "X-API-Key: ${API_KEY}" -H 'Content-Type: text/plain' --data-binary @/tmp/healthbridge-adt-a01.hl7 http://localhost:8080/api/v1/hl7
curl --fail-with-body --user "operator:${OPERATOR_PASSWORD}" http://localhost:8080/api/v1/messages/MSG-1001
curl --fail-with-body --user "operator:${OPERATOR_PASSWORD}" http://localhost:8080/actuator/metrics/healthbridge.hl7.ingested.total
printf '%s\n' 'DEMO-DLQ-1:PID|1||' | docker compose exec -T kafka /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server localhost:9092 --topic hl7.raw.v2 --property parse.key=true --property key.separator=:
sleep 2
DLQ_JSON=$(curl --fail-with-body --user "operator:${OPERATOR_PASSWORD}" 'http://localhost:8080/api/v1/dlq?status=QUARANTINED&page=0&size=20')
DLQ_MESSAGE_CONTROL_ID=$(printf '%s' "$DLQ_JSON" | python3 -c 'import json,sys; print(next(item["event"]["messageControlId"] for item in json.load(sys.stdin)["content"] if item["event"]["messageControlId"] == "DEMO-DLQ-1"))')
curl --fail-with-body -i --user "operator:${OPERATOR_PASSWORD}" --request POST "http://localhost:8080/api/v1/dlq/${DLQ_MESSAGE_CONTROL_ID}/replay"
curl -i --user "operator:${OPERATOR_PASSWORD}" --request POST "http://localhost:8080/api/v1/dlq/${DLQ_MESSAGE_CONTROL_ID}/replay"
```

The two ingestion calls return `202 Accepted` with `MSA|AA`, then `200 OK` with `MSA|AA`. The lineage and metrics requests return `200 OK`; the DLQ listing returns `200 OK`, the first replay returns `202 Accepted`, and the repeated replay returns `409 Conflict`. Never expose raw HL7 or patient identifiers in demo output or logs.

## Hybrid AWS deployment

The Terraform under `infra/terraform/` describes a VPC, EKS control-plane stub, ECR, PostgreSQL RDS, MSK, encrypted S3 audit bucket, SNS alert topic, and the two least-privilege Lambda functions. It is infrastructure code only: review and provision it through your approved AWS process; the EKS stub intentionally does not create worker capacity. Set `eks_public_access_cidrs` to a trusted deployment-network allowlist. The deployment workflow is manual (`workflow_dispatch`) and requires a GitHub OIDC role configured as repository variable or secret `AWS_ROLE_ARN`; configure `AWS_REGION`, `ECR_REPOSITORY`, `EKS_CLUSTER_NAME`, `EKS_NAMESPACE`, `EKS_DEPLOYMENT`, `EKS_CONTAINER`, and the Lambda function-name repository variables to match provisioned resources.

## More

- [Architecture decision record](docs/adr/001-modular-monolith-with-kafka.md)
- [DLQ surge runbook](docs/runbooks/dlq-surge.md)
- [Terraform AWS skeleton](infra/terraform/)
