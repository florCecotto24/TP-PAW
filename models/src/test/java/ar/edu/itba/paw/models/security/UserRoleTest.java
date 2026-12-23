package ar.edu.itba.paw.models.security;

import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class UserRoleTest {

    @ParameterizedTest
    @CsvSource({"user, USER", "' USER ', USER", "ADMIN, ADMIN", "admin, ADMIN"})
    void testFromPersistenceNameIgnoresCaseAndSpaces(final String stored, final UserRole expected) {
        // 1.Arrange / 2.Act
        final Optional<UserRole> role = UserRole.fromPersistenceName(stored);

        // 3.Assert
        Assertions.assertEquals(Optional.of(expected), role);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "SUPERUSER")
    void testFromPersistenceNameRejectsAnUnknownRole(final String stored) {
        // 1.Arrange / 2.Act
        final Optional<UserRole> role = UserRole.fromPersistenceName(stored);

        // 3.Assert
        Assertions.assertEquals(Optional.empty(), role);
    }

    @ParameterizedTest
    @CsvSource({"USER, ROLE_USER", "ADMIN, ROLE_ADMIN"})
    void testSpringAuthorityNameUsesTheRolePrefix(final UserRole role, final String expected) {
        // 1.Arrange / 2.Act
        final String authority = role.springAuthorityName();

        // 3.Assert
        Assertions.assertEquals(expected, authority);
    }

    @ParameterizedTest
    @CsvSource({"USER, USER", "ADMIN, ADMIN"})
    void testPersistenceNameIsTheOneTheColumnStores(final UserRole role, final String expected) {
        // 1.Arrange / 2.Act
        final String stored = role.persistenceName();

        // 3.Assert
        Assertions.assertEquals(expected, stored);
    }
}
