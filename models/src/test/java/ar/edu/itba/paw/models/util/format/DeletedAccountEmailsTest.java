package ar.edu.itba.paw.models.util.format;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class DeletedAccountEmailsTest {

    @Test
    void testForUserIdBuildsALowerCaseAddressInTheReservedDomain() {
        // 1.Arrange
        final long userId = 42L;

        // 2.Act
        final String email = DeletedAccountEmails.forUserId(userId);

        // 3.Assert
        Assertions.assertEquals("deleted-42@invalid", email);
        Assertions.assertTrue(DeletedAccountEmails.isReservedDomain(email));
    }

    @Test
    void testIsReservedDomainAcceptsSubdomainsCaseAndTheRootDot() {
        // 1.Arrange
        final String subdomain = "someone@mail.invalid";
        final String upperCase = "  Someone@INVALID ";
        final String rootDot = "someone@invalid.";

        // 2.Act
        final boolean subdomainReserved = DeletedAccountEmails.isReservedDomain(subdomain);
        final boolean upperCaseReserved = DeletedAccountEmails.isReservedDomain(upperCase);
        final boolean rootDotReserved = DeletedAccountEmails.isReservedDomain(rootDot);

        // 3.Assert
        Assertions.assertTrue(subdomainReserved);
        Assertions.assertTrue(upperCaseReserved);
        Assertions.assertTrue(rootDotReserved);
    }

    @Test
    void testIsReservedDomainRejectsOrdinaryAndLookAlikeAddresses() {
        // 1.Arrange
        final String ordinary = "someone@example.com";
        final String lookAlike = "someone@notinvalid";
        final String localPartOnly = "invalid@example.com";

        // 2.Act
        final boolean ordinaryReserved = DeletedAccountEmails.isReservedDomain(ordinary);
        final boolean lookAlikeReserved = DeletedAccountEmails.isReservedDomain(lookAlike);
        final boolean localPartReserved = DeletedAccountEmails.isReservedDomain(localPartOnly);

        // 3.Assert
        Assertions.assertFalse(ordinaryReserved);
        Assertions.assertFalse(lookAlikeReserved);
        Assertions.assertFalse(localPartReserved);
        Assertions.assertFalse(DeletedAccountEmails.isReservedDomain(null));
        Assertions.assertFalse(DeletedAccountEmails.isReservedDomain("no-at-sign"));
    }
}
