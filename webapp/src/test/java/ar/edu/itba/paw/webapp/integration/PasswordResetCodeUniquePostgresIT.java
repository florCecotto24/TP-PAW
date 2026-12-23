package ar.edu.itba.paw.webapp.integration;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.DockerClientFactory;

/**
 * Named {@code *IT} so Surefire skips it. Run it with:
 * <pre>mvn test -pl webapp -am -Dtest=PasswordResetCodeUniquePostgresIT -Dsurefire.failIfNoSpecifiedTests=false</pre>
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = PostgresCarSearchTestConfig.class)
@Transactional
@EnabledIf("dockerAvailable")
class PasswordResetCodeUniquePostgresIT {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    static boolean dockerAvailable() {
        return DockerClientFactory.instance().isDockerAvailable();
    }

    @Test
    void testMigratedSchemaRejectsASecondResetCodeForTheSameUser() {
        // 1.Arrange
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "reset-unique@test.com", "Test", "User");
        final long userId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "reset-unique@test.com");
        final Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        insertCode(userId, "1".repeat(64), now);

        // 2.Act / 3.Assert
        Assertions.assertThrows(DataIntegrityViolationException.class,
                () -> insertCode(userId, "2".repeat(64), now));
    }

    @Test
    void testMigratedSchemaKeepsTheBaselineUserIdIndex() {
        // 1.Arrange / 2.Act
        final Long indexes = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pg_indexes WHERE tablename = 'password_reset_codes' "
                        + "AND indexname = 'idx_password_reset_codes_user_id'",
                Long.class);

        // 3.Assert
        Assertions.assertEquals(1L, indexes);
    }

    private void insertCode(final long userId, final String code, final Instant createdAt) {
        jdbcTemplate.update(
                "INSERT INTO password_reset_codes (id, user_id, salt, code, expires_at, created_at) "
                        + "VALUES (nextval('password_reset_codes_id_seq'), ?, ?, ?, ?, ?)",
                userId,
                "0".repeat(32),
                code,
                Timestamp.from(createdAt.plus(10, ChronoUnit.MINUTES)),
                Timestamp.from(createdAt));
    }
}
