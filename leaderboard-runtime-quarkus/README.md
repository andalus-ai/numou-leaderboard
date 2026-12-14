# Quarkus runtime

This is an optional service composition for the Leaderboard capability. It is the only module that depends on Quarkus.

## Runtime baseline

- Quarkus platform: 4.0.2
- Java: 21 (minimum required by Quarkus 4)
- PostgreSQL JDBC via Quarkus Agroal
- Flyway migrations from the JDBC adapter module
- SmallRye Health readiness endpoint

## Run locally

```bash
mvn -pl leaderboard-runtime-quarkus -am quarkus:dev
```

Quarkus Dev Services provisions PostgreSQL when Docker is available.

## Production configuration

Provide `LEADERBOARD_JDBC_URL`, `LEADERBOARD_DB_USERNAME`, and `LEADERBOARD_DB_PASSWORD` through the deployment secret/configuration system. Do not commit credentials. Readiness is exposed at `/q/health/ready`.

## Boundary

The domain, application and JDBC adapter remain independent of Quarkus. This module composes them for a Quarkus deployment; consumers may still host the capability in another runtime or a modular monolith.
