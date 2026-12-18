package ar.edu.itba.paw.models.domain.user;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Locale;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class UserAnonymizeTest {

    private static User userWithPersonalData() {
        return User.builder()
                .id(42L)
                .email("ada@example.com")
                .forename("Ada")
                .surname("Lovelace")
                .passwordHash("OLD_HASH")
                .passwordVersion(3)
                .phoneNumber("1155554444")
                .birthDate(LocalDate.of(1990, 5, 1))
                .about("About me")
                .cbu("0000003100010000000001")
                .latestLocale(Locale.ENGLISH)
                .build();
    }

    @Test
    void testAnonymizeDropsThePersonalDataAndMovesTheCredentialsEpoch() {
        // 1.Arrange
        final User user = userWithPersonalData();
        final OffsetDateTime deletedAt = OffsetDateTime.parse("2026-12-18T12:00:00Z");

        // 2.Act
        user.anonymize(deletedAt, "UNUSABLE_HASH");

        // 3.Assert
        Assertions.assertTrue(user.isDeleted());
        Assertions.assertEquals(deletedAt, user.getDeletedAt().orElseThrow());
        Assertions.assertEquals("deleted-42@invalid", user.getEmail());
        Assertions.assertEquals(User.DELETED_FORENAME, user.getForename());
        Assertions.assertEquals(User.DELETED_SURNAME, user.getSurname());
        Assertions.assertEquals("UNUSABLE_HASH", user.getPasswordHash().orElseThrow());
        Assertions.assertEquals(4, user.getPasswordVersion());
        Assertions.assertTrue(user.getPhoneNumber().isEmpty());
        Assertions.assertTrue(user.getBirthDate().isEmpty());
        Assertions.assertTrue(user.getAbout().isEmpty());
        Assertions.assertTrue(user.getCbu().isEmpty());
        Assertions.assertTrue(user.getLatestLocale().isEmpty());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void testAnonymizeRejectsAMissingOrBlankHash(final String unusableHash) {
        // 1.Arrange — without a hash the account would be treated as a legacy one and get a password by mail.
        final User user = userWithPersonalData();
        final OffsetDateTime deletedAt = OffsetDateTime.now();

        // 2.Act / 3.Assert
        Assertions.assertThrows(IllegalArgumentException.class, () -> user.anonymize(deletedAt, unusableHash));
        Assertions.assertFalse(user.isDeleted());
    }
}
