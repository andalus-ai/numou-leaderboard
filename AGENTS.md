# Leaderboard Contributor Guidelines

1. Keep the capability application-neutral and own only leaderboard invariants.
2. Inspect this repository's Maven reactor, contracts, tests and migrations. Do not assume Numou Core's internal paths or parent POMs exist here.
3. Read docs/architecture/LEADERBOARD-ARCHITECTURE.md before changing ownership or compatibility contracts.
4. Identity owns canonical subjects; source domains own facts/eligibility; Finance owns money/payouts; Security owns authorization; Notification owns delivery.
5. Store opaque participant/source references, never copied consumer entities.
6. Domain must not depend on HTTP, CDI, Quarkus, Spring, persistence frameworks, brokers, cloud SDKs or consumer capabilities.
7. Every application read/write must enforce authorization and explicit tenant scope. Null tenant is never global.
8. Score entries are append-only. Adjustments/reversals compensate. Idempotency scope is tenant + leaderboard + key.
9. A retry with a new generated ID or recorded timestamp is a duplicate only when its immutable business payload matches. A different payload is a conflict.
10. Reversals must target an existing non-reversal entry in the same tenant/board/participant scope, negate it exactly, and occur at most once.
11. Durable writes and outbox records must commit atomically. In-memory deduplication is not concurrency control.
12. Add domain and architecture tests. Persistence tests must verify real PostgreSQL precision, uniqueness, rollback and isolation.
13. Snapshot rebuilds must lock the tenant + leaderboard ledger revision row before reading totals; persist that source revision and expose freshness by comparing it with the current revision.
14. Never infer ledger order from timestamps or UUIDs. Snapshot freshness uses only the durable ledger revision.
15. Report tests/CI accurately; never claim an unrun build passed.
16. Do not merge PRs or make destructive repository changes without explicit user authorization. Prefer milestone PRs over many tiny PRs.
