# ADR 001: Start with a modular monolith and Kafka

- **Status:** Accepted
- **Date:** 2026-12-26

## Context

HealthBridge needs to accept HL7v2 messages, deduplicate intake, normalize clinical events, and quarantine failures for replay. These capabilities are still evolving, and a small team needs fast, reliable changes without introducing distributed deployment and operational overhead.

## Decision

Start with one Spring Boot modular monolith, organized into `ingestion`, `processing`, `ledger`, `replay`, and `shared` packages. Kafka provides durable asynchronous boundaries between raw intake, normalized events, and the dead-letter queue. Keep those boundaries explicit in code while modules are deployed together.

This keeps local development, testing, transactions, and operations straightforward while preserving event-driven contracts that can be split later. Kafka does not require each consumer or producer to be a separate service.

## Consequences

- A single application is simpler to build, deploy, observe, and test.
- Module boundaries and Kafka topics allow scaling or extracting a proven bottleneck without redesigning message contracts.
- The application shares a release lifecycle until independent deployment provides measurable value.
- The in-memory DLQ store is suitable only for the current development stage; production replay requires durable quarantine storage.

## Extraction criteria

Extract an **`hl7-mllp-gateway`** when MLLP connectivity, persistent connections, interface-engine integration, network isolation, or independent scaling creates a clear operational boundary. Keep it responsible for transport and acknowledgment concerns and publish validated messages through the established Kafka contract.

Extract an **AWS Lambda** consumer when a bounded event-driven task benefits from independent scaling, burst handling, or isolated failure/retry behavior, and its execution and observability needs fit Lambda limits. Preserve idempotency, PHI-safe telemetry, and the Kafka event contract.

Do not extract either component solely to create more services. Revisit this decision when operational ownership, scaling data, or deployment cadence demonstrates a concrete benefit.
