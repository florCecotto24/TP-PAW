package ar.edu.itba.paw.webapp.integration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StreamUtils;
import org.testcontainers.DockerClientFactory;

/**
 * Named {@code *IT} so Surefire skips it. Run it with:
 * <pre>mvn test -pl webapp -am -Dtest=OneToOneFileUniquePostgresIT -Dsurefire.failIfNoSpecifiedTests=false</pre>
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = PostgresCarSearchTestConfig.class)
@Transactional
@EnabledIf("dockerAvailable")
class OneToOneFileUniquePostgresIT {

    private static final String MIGRATION = "db/migration/V60__one_to_one_file_fks_unique.sql";

    private static final List<String> EXPECTED_CONSTRAINTS = List.of(
            "cars_insurance_file_id_unique",
            "reservation_messages_attachment_file_id_unique",
            "reservations_payment_receipt_file_id_unique",
            "reservations_payment_refund_receipt_file_id_unique",
            "users_identity_file_id_unique",
            "users_license_file_id_unique",
            "users_profile_picture_id_unique");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    static boolean dockerAvailable() {
        return DockerClientFactory.instance().isDockerAvailable();
    }

    @Test
    void testMigratedSchemaHasOneUniqueConstraintPerOneToOneFile() {
        // 1.Arrange / 2.Act
        final List<String> constraints = findOneToOneFileConstraints();

        // 3.Assert
        Assertions.assertEquals(EXPECTED_CONSTRAINTS, constraints);
    }

    @Test
    void testMigrationRenamesAConstraintCreatedByHibernateInsteadOfAddingAnother() throws IOException {
        // 1.Arrange
        jdbcTemplate.execute("ALTER TABLE users DROP CONSTRAINT users_license_file_id_unique");
        jdbcTemplate.execute("ALTER TABLE users ADD CONSTRAINT uk_generated_by_hibernate UNIQUE (license_file_id)");
        final String migration = StreamUtils.copyToString(
                new ClassPathResource(MIGRATION).getInputStream(), StandardCharsets.UTF_8);

        // 2.Act
        jdbcTemplate.execute(migration);

        // 3.Assert
        Assertions.assertEquals(EXPECTED_CONSTRAINTS, findOneToOneFileConstraints());
    }

    @Test
    void testMigratedSchemaRejectsASecondUserWithTheSameProfilePicture() {
        // 1.Arrange
        final Long imageId = jdbcTemplate.queryForObject(
                "INSERT INTO images (image_name, content_type, byte_array) VALUES (?, ?, ?) RETURNING id",
                Long.class, "avatar.png", "image/png", new byte[] {1});
        insertUserWithPicture("first-picture@test.com", imageId);

        // 2.Act / 3.Assert
        Assertions.assertThrows(DataIntegrityViolationException.class,
                () -> insertUserWithPicture("second-picture@test.com", imageId));
    }

    private List<String> findOneToOneFileConstraints() {
        return jdbcTemplate.queryForList(
                "SELECT c.conname::text FROM pg_constraint c "
                        + "JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1] "
                        + "WHERE c.contype = 'u' AND array_length(c.conkey, 1) = 1 "
                        + "AND c.conrelid IN ('users'::regclass, 'cars'::regclass, 'reservations'::regclass, "
                        + "'reservation_messages'::regclass) "
                        + "AND a.attname IN ('profile_picture_id', 'license_file_id', 'identity_file_id', "
                        + "'insurance_file_id', 'payment_receipt_file_id', 'payment_refund_receipt_file_id', "
                        + "'attachment_file_id') "
                        + "ORDER BY c.conname::text COLLATE \"C\"",
                String.class);
    }

    private void insertUserWithPicture(final String email, final long imageId) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since, profile_picture_id) "
                        + "VALUES (?, ?, ?, CURRENT_DATE, ?)",
                email, "Test", "User", imageId);
    }
}
