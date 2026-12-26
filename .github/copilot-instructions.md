# HealthBridge Development Instructions

## Architecture

Keep the application as a single modular monolith under
`com.healthbridge.healthbridge`. Organize code into these top-level packages:

- `ingestion` — inbound HL7v2 intake
- `processing` — message validation and processing
- `ledger` — persisted message history
- `replay` — message replay capabilities
- `shared` — cross-module types and utilities

Keep module boundaries clear and avoid introducing separate services.

## Development workflow

Follow test-driven development: write or update a failing unit test before
implementing behavior, then make it pass and refactor.

Use constructor injection only. Represent timestamps as `Instant` and use UTC.

## PHI logging

Never log raw HL7 payloads, patient names, MRNs, dates of birth, or SSNs.
Logs may contain only `messageControlId`, `messageType`, `correlationId`, and
`status`; do not include other message or patient data.
