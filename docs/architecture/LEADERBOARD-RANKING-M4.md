# Deterministic Ranking (M4)

Ranking is a pure projection over score totals loaded by an authorized, tenant-scoped application query. The engine never queries storage and never resolves participant identities.

## Ordering and ties
1. Primary order is score according to the board RankingDirection.
2. Equal scores are ordered by opaque (subjectType, subjectId), making output reproducible regardless of database row order.
3. COMPETITION uses 1, 1, 3; DENSE uses 1, 1, 2; ORDINAL assigns unique ranks after deterministic tie-break.
4. Every result carries a unique position (1..N), independent of rank semantics.
5. Duplicate participant inputs are rejected. Callers aggregate score entries to one total per participant before invoking the engine.

## Consistency contract
The engine accepts an immutable input list and returns an immutable ordered result. It does not claim that input is a point-in-time database snapshot: persistence adapters must load totals under a consistent transaction/snapshot and enforce tenant + leaderboard scope. Persisted snapshots, versioning and incremental reconciliation are subsequent M4 work.
