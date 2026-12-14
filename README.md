# Numou Leaderboard

Application-neutral leaderboard capability for ranking participants from independently owned domains.

**Status:** M0–M2 domain foundation, M3 PostgreSQL ledger/outbox and relay reliability hardening are merged. M4 deterministic ranking and versioned PostgreSQL snapshots are implemented.

## Ownership
Leaderboard owns board configuration/lifecycle, opaque participant/source references, accepted score movements, idempotency semantics and ranking policy metadata. Identity owns canonical identities; source capabilities own facts and eligibility; Finance owns money and payouts; Security owns authorization; Notification owns delivery.

## Principles
- Explicit tenant scope; no implicit global scope.
- Opaque participant/source references; no copied consumer entities.
- Append-only score movements; adjustments and reversals compensate rather than mutate.
- Exact decimal values bounded to PostgreSQL NUMERIC(18,6).
- Idempotency scoped by tenant + leaderboard + key. Retry comparison excludes generated IDs and ingestion timestamps.
- Domain is independent of runtime, persistence, broker and consumer-capability dependencies.
- Score ledger and outbox event commit in one database transaction.
- Outbox publication is at-least-once; consumers deduplicate by stable event ID.
- Claims use PostgreSQL SKIP LOCKED, expiring leases and fencing tokens.
- Bounded exponential retry, tenant-scoped dead-letter inspection and explicit manual replay.
- Application relay depends on ports, not a broker or JDBC implementation.
- Ranking is deterministic: explicit score direction, tie policy and stable participant-reference ordering.
- Ranking snapshots are immutable, versioned projections scoped by tenant + leaderboard; the ledger remains authoritative.

## Build
mvn -B -ntp verify

## Modules
| Module | Responsibility |
|---|---|
| leaderboard-domain | Aggregates, value objects, score invariants and pure ranking rules |
| leaderboard-application | Use cases and outbound ports |
| leaderboard-persistence-jdbc | PostgreSQL JDBC ledger, outbox, dead-letter and ranking snapshot adapters |

## Roadmap
- [x] M0 ownership and architecture contract
- [x] M1 tenant-scoped leaderboard domain and lifecycle
- [x] M2 exact score values, immutable entries, semantic idempotency and reversals
- [x] M3 transactional outbox and lease-based relay foundation
- [x] M3 reliability hardening: relay orchestration, dead-letter operations and concurrent reversal protection
- [x] M4 deterministic ranking engine and tie semantics
- [x] M4 tenant-scoped versioned snapshots and immutable historical reads
- [ ] M4 incremental update/full-rebuild reconciliation and snapshot staleness policy
- [ ] M5 versioned APIs/events and consumer integration
- [ ] M6 competitions, achievements and reward orchestration
- [ ] M7 observability, retention and performance hardening

This repository is the source of truth for Leaderboard. Numou Core is a consumer/shared-platform provider; this project must not depend on Core's private source tree. See AGENTS.md and docs/architecture/LEADERBOARD-ARCHITECTURE.md.


## Runtime

An optional Quarkus 4 service composition is available in `leaderboard-runtime-quarkus` (Quarkus 4.0.2, Java 21). It supplies PostgreSQL datasource integration, Flyway startup migrations and readiness health. The core domain, application and JDBC modules remain framework-neutral. See [runtime README](leaderboard-runtime-quarkus/README.md).
