# Numou Leaderboard

Application-neutral leaderboard capability for ranking participants from independently owned domains.

**Status:** M0–M2 domain foundation established; M3 JDBC persistence is present and undergoing hardening. Transactional outbox, ranking engine and API/runtime adapters remain future work.

## Ownership
Leaderboard owns board configuration/lifecycle, opaque participant references within a board, accepted score movements, idempotency semantics and ranking policy metadata. Identity owns canonical identities; source capabilities own facts and eligibility; Finance owns money and payouts; Security owns authorization; Notification owns delivery.

## Principles
- Explicit tenant scope; no implicit global/null scope.
- Opaque participant and source references; no copied consumer entities.
- Append-only score movements; adjustments and reversals compensate rather than mutate.
- Exact decimal values bounded to PostgreSQL NUMERIC(18,6).
- Idempotency scoped by tenant + leaderboard + key. Retry comparison excludes generated IDs and ingestion timestamps.
- Domain has no runtime, persistence, broker or consumer-capability dependency.

## Build
```bash
mvn -B -ntp verify
```

## Modules
| Module | Status | Responsibility |
|---|---|---|
| leaderboard-domain | M0–M2 | Aggregates, value objects and score invariants |
| leaderboard-application | M3 foundation | Durable score-ledger repository port |
| leaderboard-persistence-jdbc | M3 foundation | PostgreSQL JDBC score-ledger adapter and migration |
| leaderboard-api/runtime | Planned | Optional versioned adapters and standalone composition |

## Roadmap
- [x] M0 ownership and architecture contract
- [x] M1 tenant-scoped leaderboard domain and lifecycle
- [x] M2 exact score values, immutable entries, semantic idempotency and reversals
- [ ] M3 hardening — outbox transaction, reversal concurrency, PostgreSQL integration verification
- [ ] M4 deterministic ranking engine and rebuildable snapshots
- [ ] M5 versioned APIs/events and consumer integration
- [ ] M6 competitions, achievements and reward orchestration
- [ ] M7 observability, retention and performance hardening

This repository is the source of truth for Leaderboard. Numou Core is a consumer/shared-platform provider; this project must not depend on Core's private source tree.
See [AGENTS.md](AGENTS.md) and [architecture](docs/architecture/LEADERBOARD-ARCHITECTURE.md).
