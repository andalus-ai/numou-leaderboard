# Leaderboard Architecture and Ownership

Leaderboard provides reusable ranking and score-ledger primitives. It is not a driver leaderboard, employee performance system, loyalty wallet or gamification-only subsystem.

## Ownership
Leaderboard owns board definitions/lifecycle, participant references within a board, accepted score movements, idempotency semantics, ranking configuration/results and rebuildable snapshots. Identity owns canonical people/organizations; source capabilities own facts/eligibility; Finance owns money and payouts; Security owns authorization; Notification owns delivery.

## Invariants
- Every operation is tenant-scoped; no implicit global tenant.
- Participant and source references are opaque.
- Score entries are append-only; corrections append compensating movements.
- A reversal targets an existing non-reversal entry in the same tenant/board/participant, exactly negates its value and can occur once.
- Idempotency scope is tenant + leaderboard + key. Semantic retry ignores generated ID and recorded timestamp; payload mismatch is a conflict.
- ScoreValue is exact decimal NUMERIC(18,6).
- Domain code is infrastructure- and consumer-neutral.

## Persistence and transaction boundary
The JDBC adapter is responsible for durable idempotency and append-only storage. The M3 outbox requirement remains open: a score entry and its versioned outbox event must commit atomically; duplicate deliveries must not create duplicate events. Database commit does not imply successful publication.

## Deployment and compatibility
The domain artifact is framework-neutral and may be composed into a standalone service, modular monolith or distributed system. Published Maven artifacts and versioned event schemas—not source-tree imports—form the cross-repository contract.
