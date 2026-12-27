# Runbook: `hl7.dlq.v2` surge

## Triage

1. Check the `hl7.dlq.v2` consumer lag and incoming rate, then compare with recent deployments and upstream/interface changes.
2. Use approved dashboards and structured logs to group failures by `errorCode`, `messageType`, status, and `correlationId`. Follow a correlation ID only across authorized telemetry. **Never copy payloads, patient names, MRNs, dates of birth, or SSNs into logs, tickets, chat, or shell history.**
3. Query exact DLQ and ingestion metrics:

   ```sh
   curl --fail-with-body --user "operator:${OPERATOR_PASSWORD}" \
     http://localhost:8080/actuator/metrics/healthbridge.hl7.dlq.total

   curl --fail-with-body --user "operator:${OPERATOR_PASSWORD}" \
     http://localhost:8080/actuator/metrics/healthbridge.hl7.ingested.total

   curl --fail-with-body --user "operator:${OPERATOR_PASSWORD}" \
     http://localhost:8080/actuator/prometheus |
     grep 'healthbridge_hl7_\(dlq_total\|ingested_total\)'
   ```

   `healthbridge.hl7.dlq.total` is labeled by `errorCode`; `healthbridge.hl7.ingested.total` is labeled by `messageType` and `outcome` (`accepted`, `duplicate`, or `rejected`). Use only these labels and approved correlation telemetry to correlate the spike.
3. Determine whether the spike is a transient dependency/consumer issue or a repeatable parsing/mapping failure. Do not start bulk replay while the underlying cause remains active.

## Contain and recover

1. If messages are still failing, pause or rate-limit replay and mitigate the upstream/configuration issue. Preserve the quarantined entries.
2. Confirm the fix in a non-production environment, then inspect the operator-authenticated DLQ listing:

   ```sh
   curl --fail-with-body --user "operator:${OPERATOR_PASSWORD}" \
     http://localhost:8080/api/v1/dlq
   ```

3. Replay one approved entry at a time:

   ```sh
   curl --fail-with-body --user "operator:${OPERATOR_PASSWORD}" \
     --request POST http://localhost:8080/api/v1/dlq/{id}/replay
   ```

   Replace `{id}` with the entry identifier (`messageControlId`). A successful request returns `202 Accepted`; a repeated replay returns `409 Conflict`. Verify downstream processing and normalized-topic health before continuing.
4. Record the incident, correlation IDs, affected counts, mitigation, and replay outcome without recording PHI. Escalate suspected data exposure or unauthorized access through the security incident process.
