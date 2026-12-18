package ar.edu.itba.paw.models.util.format;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class DeletedAccountEmailsTest {

    @Test
    void testForUserIdBuildsALowerCaseAddressInTheReservedDomain() {
        // 1.Arrange
        final long userId = 42L;

        // 2.Act
        final String email = DeletedAccountEmails.forUserId(userId);

        // 3.Assert
        Assertions.assertEquals("deleted-42@invalid", email);
    }

    @ParameterizedTest
    @ValueSource(strings = {"deleted-42@invalid", "someone@mail.invalid", "  Someone@INVALID ", "someone@invalid."})
    void testIsReservedDomainAcceptsTheReservedDomainItsSubdomainsCaseAndTheRootDot(final String email) {
        // 1.Arrange — the address comes from the parameter

        // 2.Act
        final boolean reserved = DeletedAccountEmails.isReservedDomain(email);

        // 3.Assert
        Assertions.assertTrue(reserved);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"someone@example.com", "someone@notinvalid", "invalid@example.com", "no-at-sign"})
    void testIsReservedDomainRejectsOrdinaryLookAlikeAndMalformedAddresses(final String email) {
        // 1.Arrange — the address comes from the parameter

        // 2.Act
        final boolean reserved = DeletedAccountEmails.isReservedDomain(email);

        // 3.Assert
        Assertions.assertFalse(reserved);
    }
}
