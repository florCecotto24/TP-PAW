package ar.edu.itba.paw.webapp.validation.user;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class NotReservedEmailDomainValidatorTest {

    private final NotReservedEmailDomainValidator validator = new NotReservedEmailDomainValidator();

    @Test
    void testRejectsTheAddressOfADeletedAccount() {
        // 1.Arrange — registering it first would make the deletion of user 42 fail on the unique email.
        final String email = "deleted-42@invalid";

        // 2.Act
        final boolean valid = validator.isValid(email, null);

        // 3.Assert
        Assertions.assertFalse(valid);
    }

    @Test
    void testAcceptsAnOrdinaryAddressAndLeavesNullToNotBlank() {
        // 1.Arrange
        final String email = "someone@example.com";

        // 2.Act
        final boolean ordinaryValid = validator.isValid(email, null);
        final boolean nullValid = validator.isValid(null, null);

        // 3.Assert
        Assertions.assertTrue(ordinaryValid);
        Assertions.assertTrue(nullValid);
    }
}
