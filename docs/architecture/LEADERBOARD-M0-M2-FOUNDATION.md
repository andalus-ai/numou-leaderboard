# M0–M2 Standalone Foundation

## M0 — ownership and repository boundary
This repository is the source of truth for Leaderboard. Numou Core is a consumer/shared-platform provider, not the owner of leaderboard internals. No dependency on Core's private reactor or source paths is introduced.

## M1 — domain foundation
Tenant-scoped leaderboard aggregate; opaque participant reference; versioned score-policy reference; explicit ranking direction and tie policy; lifecycle timestamps and transition rules.

## M2 — score ledger semantics
Exact decimal score values; immutable contribution, adjustment and reversal entries; opaque source references; idempotency key; in-memory reference model. Retry semantics compare immutable business payload while excluding generated entry ID and ingestion timestamp. A key reused for a different payload conflicts. Numeric values are bounded to 12 integer and 6 fractional digits, matching NUMERIC(18,6).

## M3 status note
The repository's mainline already contains an application repository port and JDBC persistence implementation. This standalone foundation removes the old Core parent/Foundation dependency and supplies a standalone reactor. Outbox persistence/relay, concurrent reversal verification and full PostgreSQL CI evidence remain open; do not label M3 complete yet.

## Verification
A Java 21 Maven reactor and CI workflow are included. Maven execution is pending CI; no claim of successful compilation or tests is made here.
