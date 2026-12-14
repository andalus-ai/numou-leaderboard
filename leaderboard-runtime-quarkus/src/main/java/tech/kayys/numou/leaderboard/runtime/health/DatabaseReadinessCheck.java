package tech.kayys.numou.leaderboard.runtime.health;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.health.HealthCheck;
import org.eclipse.microprofile.health.HealthCheckResponse;
import org.eclipse.microprofile.health.Readiness;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

/** Readiness reflects database reachability; liveness is left to the runtime. */
@Readiness
@ApplicationScoped
public class DatabaseReadinessCheck implements HealthCheck {

    @Inject
    DataSource dataSource;

    @Override
    public HealthCheckResponse call() {
        try (Connection connection = dataSource.getConnection()) {
            if (connection.isValid(2)) {
                return HealthCheckResponse.named("leaderboard-database").up().build();
            }
            return HealthCheckResponse.named("leaderboard-database").down().build();
        } catch (SQLException exception) {
            return HealthCheckResponse.named("leaderboard-database")
                    .down()
                    .withData("reason", "database connection unavailable")
                    .build();
        }
    }
}