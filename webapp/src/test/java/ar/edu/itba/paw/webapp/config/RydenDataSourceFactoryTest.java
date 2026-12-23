package ar.edu.itba.paw.webapp.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.zaxxer.hikari.HikariConfig;
import org.postgresql.Driver;

class RydenDataSourceFactoryTest {

    @Test
    void testPoolConfigKeepsDriverUrlAndCredentials() {
        // 1.Arrange
        final String url = "jdbc:postgresql://localhost:5432/paw";

        // 2.Act
        final HikariConfig config = RydenDataSourceFactory.poolConfig(url, "user", "secret");

        // 3.Assert
        assertEquals(Driver.class.getName(), config.getDriverClassName());
        assertEquals(url, config.getJdbcUrl());
        assertEquals("user", config.getUsername());
        assertEquals("secret", config.getPassword());
    }

    @Test
    void testPoolConfigKeepsRowValuesOutOfDatabaseErrors() {
        // 1.Arrange
        final String url = "jdbc:postgresql://localhost:5432/paw";

        // 2.Act
        final HikariConfig config = RydenDataSourceFactory.poolConfig(url, "user", "secret");

        // 3.Assert
        assertEquals("false", config.getDataSourceProperties().getProperty("logServerErrorDetail"));
    }
}
