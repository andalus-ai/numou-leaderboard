# Leaderboard Architecture and Ownership

Leaderboard provides reusable ranking and score-ledger primitives. It is not a driver leaderboard, employee performance system, loyalty wallet or gamification-only subsystem.

## Ownership
Leaderboard owns board definitions/lifecycle, participant references within a board, accepted score movements, idempotency semantics, ranking configuration/results and rebuildable snapshots. Identity owns canonical people/organizations; source capabilities own facts/eligibility; Finance owns money/payouts; Security owns authorization; Notification owns delivery.

## Invariants
- Every operation is tenant-scoped; no implicit global tenant.
- Participant and source references are opaque.
- Score entries are append-only; corrections append compensating movements.
- A reversal targets an existing non-reversal entry in the same tenant/board/participant, exactly negates its value and can occur once. The database partial unique index is the final concurrency boundary.
- Idempotency scope is tenant + leaderboard + key. Semantic retry ignores generated ID and recorded timestamp; payload mismatch is a conflict.
- ScoreValue is exact decimal NUMERIC(18,6).
- Domain code is infrastructure- and consumer-neutral.

## Persistence and transaction boundary
A newly accepted score entry and its versioned outbox event commit atomically. Duplicate idempotent submissions do not create another event. Database commit does not imply successful publication.

The application relay depends on ScoreOutboxPort and ScoreEventPublisher, not a broker SDK or JDBC adapter. The JDBC implementation leases work with PostgreSQL FOR UPDATE SKIP LOCKED, uses lease tokens to fence stale acknowledgements, retries with bounded exponential backoff, and moves exhausted events to DEAD. Publication is at-least-once: if a broker accepts an event and the process crashes before acknowledgement, the event can be delivered again. Consumers must deduplicate using the stable event ID.

Dead-letter inspection and replay require explicit tenant scope. Replay resets the delivery attempt counter and schedules immediate delivery; it does not mutate the immutable score ledger. Replay should be restricted by the hosting application's authorization policy and audited by its operational boundary.

## Ranking semantics (M4)
Ranking is a pure projection over already-authorized score totals. The caller loads one tenant + leaderboard scope and aggregates exactly one total per participant. The engine orders by configured score direction, then by opaque participant reference (subjectType, subjectId) for deterministic output. Competition, dense and ordinal tie policies are explicit. Results carry both policy rank and unique display position. The engine rejects duplicate participants and returns an immutable list.

A deterministic calculation does not itself guarantee a consistent database read. Persistence adapters must load totals from a consistent transaction/snapshot. Persisted ranking snapshots, versioning and incremental/full-rebuild reconciliation are separate follow-up work.

## Deployment and compatibility
The domain artifact is framework-neutral and may be composed into a standalone service, modular monolith or distributed system. Published Maven artifacts and versioned event schemas—not source-tree imports—form the cross-repository contract.
