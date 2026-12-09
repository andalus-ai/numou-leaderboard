# M0–M2 Standalone Foundation

## M0 — ownership and repository boundary
This repository is the source of truth for Leaderboard. Numou Core is a consumer/shared-platform provider, not the owner of leaderboard internals. No dependency on Core's private reactor or source paths is introduced.

## M1 — domain foundation
Tenant-scoped leaderboard aggregate; opaque participant reference; versioned score-policy reference; explicit ranking direction and tie policy; lifecycle timestamps and transition rules.

## M2 — score ledger semantics
Exact decimal score values; immutable contribution, adjustment and reversal entries; opaque source references; idempotency key; in-memory reference model.

Retry semantics compare immutable business payload while excluding generated entry ID and ingestion timestamp. A key reused for a different payload conflicts. Numeric values are bounded to 12 integer and 6 fractional digits, matching NUMERIC(18,6), including scientific-notation BigDecimal inputs.

The in-memory ledger is a reference model only, not durable concurrency control.

## Verification
A standalone Maven reactor and CI workflow are included. Maven execution is pending independent CI; this change does not claim compilation or tests passed.

## M3 acceptance
Add application ports, PostgreSQL adapter and migration; enforce unique (tenant, leaderboard, idempotency key) and one-reversal-per-entry constraints; append-only database protections; atomically insert score and versioned outbox row; Testcontainers coverage for concurrent retries, key collision, rollback, tenant isolation, precision and reversals.
