package ar.edu.itba.paw.webapp.config;

import javax.sql.DataSource;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.postgresql.Driver;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * PostgreSQL: applies {@code classpath:db/ryden_baseline.sql} only when Flyway has no applied
 * history (fresh databases), then runs Flyway on {@code classpath:db/migration} (V2 onward).
 * {@code baselineOnMigrate} at version 1 tags schemas that already have baseline tables so only
 * incremental migrations run.
 */
public final class RydenDataSourceFactory {

    static final int MAX_POOL_SIZE = 8;
    static final int MIN_IDLE = 2;
    static final long CONNECTION_TIMEOUT_MS = 10_000L;
    static final long IDLE_TIMEOUT_MS = 300_000L;
    static final long MAX_LIFETIME_MS = 1_500_000L;

    private RydenDataSourceFactory() {}

    static HikariConfig poolConfig(final String url, final String username, final String password) {
        final HikariConfig config = new HikariConfig();
        config.setDriverClassName(Driver.class.getName());
        config.setJdbcUrl(url);
        config.setUsername(username);
        config.setPassword(password);
        // PostgreSQL quotes the values of the row in the error detail: personal data that must not reach the logs.
        config.addDataSourceProperty("logServerErrorDetail", "false");
        config.setPoolName("ryden-pool");
        config.setMaximumPoolSize(MAX_POOL_SIZE);
        config.setMinimumIdle(MIN_IDLE);
        config.setConnectionTimeout(CONNECTION_TIMEOUT_MS);
        config.setIdleTimeout(IDLE_TIMEOUT_MS);
        config.setMaxLifetime(MAX_LIFETIME_MS);
        return config;
    }

    public static DataSource createWithSchemaAndMigrations(
            final String url, final String username, final String password) {
        final HikariDataSource dataSource = new HikariDataSource(poolConfig(url, username, password));

        try {
            final Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .locations("classpath:db/migration")
                    .baselineOnMigrate(true)
                    .baselineVersion("1")
                    .failOnMissingLocations(true)
                    .load();
            if (flyway.info().applied().length == 0) {
                applyBaselineScript(dataSource);
            }
            flyway.migrate();
        } catch (final RuntimeException e) {
            dataSource.close();
            throw e;
        }
        return dataSource;
    }

    private static void applyBaselineScript(final DataSource dataSource) {
        final ResourceDatabasePopulator populator = new ResourceDatabasePopulator();
        populator.addScript(new ClassPathResource("db/ryden_baseline.sql"));
        populator.setSqlScriptEncoding("UTF-8");
        populator.execute(dataSource);
    }
}
