# Leaderboard Architecture and Ownership

Leaderboard provides reusable ranking and score-ledger primitives. It is not a driver leaderboard, employee performance system, loyalty wallet or gamification-only subsystem.

## Ownership
Leaderboard owns board definitions/lifecycle, participant references within a board, accepted score movements, idempotency semantics, ranking configuration/results and rebuildable snapshots.
- Identity owns canonical people and organizations.
- Source capabilities own source facts and eligibility.
- Finance owns money, wallets, payouts and accounting.
- Security owns authentication and authorization.
- Notification owns message delivery.

## Invariants
- Every operation is tenant-scoped; no implicit global tenant.
- Participant and source references are opaque.
- Score entries are append-only; corrections append compensating movements.
- A reversal targets an existing non-reversal entry in the same tenant/board/participant, exactly negates its value and can occur once.
- Idempotency key scope is tenant + leaderboard + key. Semantic retry ignores generated ID and recorded timestamp; payload mismatch is a conflict.
- ScoreValue is exact decimal NUMERIC(18,6).
- Domain code is infrastructure- and consumer-neutral.

## M3 transaction target
A new score entry and versioned outbox event commit in one database transaction. A duplicate delivery creates neither a second entry nor a second outbox event. Database commit does not imply event publication. An outbox relay is a separate milestone.

## Deployment and compatibility
The domain artifact is framework-neutral and may be composed into a standalone service, modular monolith or distributed system. Published Maven artifacts and versioned event schemas—not source-tree imports—form the cross-repository contract.
