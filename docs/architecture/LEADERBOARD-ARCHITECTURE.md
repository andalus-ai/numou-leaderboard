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

Versioned snapshots are immutable projections keyed by tenant + leaderboard + monotonically allocated version. A PostgreSQL counter-row upsert serializes version allocation per scope. The adapter then reads all participant totals in one statement-level database snapshot, calculates ranking, and writes snapshot metadata and rows in the same transaction. Readers can retrieve latest or historical versions without joining back to mutable state. The ledger remains the source of truth; a failed rebuild rolls back the reserved version and all snapshot rows.

The adapter stores the exact ledger `source_revision` on every snapshot. Rebuild reserves a snapshot version, ensures the revision row exists, then locks that tenant + leaderboard revision row `FOR UPDATE`. Score appends update the same row in the same transaction as the score and outbox. This serializes a rebuild against appends: if the append wins, the rebuild waits and then reads its committed revision and totals; if the rebuild wins, the append waits until the snapshot commits. Under READ COMMITTED, the aggregate statement after the lock sees the ledger state represented by the locked revision. `isCurrent` compares the persisted source revision with the current scoped revision; historical snapshots remain immutable and become stale rather than being rewritten. A stale snapshot is repaired by a full rebuild.

## Deployment and compatibility
The domain artifact is framework-neutral and may be composed into a standalone service, modular monolith or distributed system. Published Maven artifacts and versioned event schemas—not source-tree imports—form the cross-repository contract.


## Optional Quarkus 4 runtime

The `leaderboard-runtime-quarkus` module is an optional deployment composition, not a new domain boundary. It pins the Quarkus platform BOM and Maven plugin together at 4.0.2, requires Java 21, provides PostgreSQL datasource integration, runs the JDBC adapter's Flyway migrations at startup, and exposes database readiness through SmallRye Health. Only this runtime module imports Quarkus APIs. Domain, application ports and JDBC persistence remain framework-neutral and reusable by non-Quarkus hosts. Production datasource URL and credentials are environment-supplied; local development can use Quarkus Dev Services.
